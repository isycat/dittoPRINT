#!/usr/bin/env python3
"""Writes print-fonts/font-names.bin: a small font for each family of print-fonts/google-fonts.txt, which has the letters
of the family's own name and no others. The font list shows each name with it and fetches nothing.

usage: font-names.py <checkout of github.com/google/fonts> <google-fonts.txt> <output file>
needs: pip install fonttools uharfbuzz

The letters are the regular style's, or those of the weight nearest to it. The licences allow this: each small font has a
name of its own and carries the copyright and the licence of the font it is made from. All have the same line height, so
the rows of the list do too. A family is left out where its letters can't be read or it lacks some of them; the list shows
its name in the interface's font.

The file is a line of text for each font, `name <tab> length`, then an empty line, then the fonts in the same order, each
compressed with zlib.
"""
import concurrent.futures
import io
import pathlib
import re
import sys
import time
import urllib.parse
import urllib.request
import zlib

from fontTools import subset
from fontTools.pens.boundsPen import BoundsPen
from fontTools.ttLib import TTFont
from fontTools.ttLib.scaleUpem import scale_upem

CSS = "https://fonts.googleapis.com/css2?family="
LICENCES = {
    "OFL": ("This Font Software is licensed under the SIL Open Font License, Version 1.1.", "https://openfontlicense.org"),
    "APACHE2": ("Licensed under the Apache License, Version 2.0", "https://www.apache.org/licenses/LICENSE-2.0"),
    "UFL": ("Licensed under the Ubuntu Font Licence 1.0", "https://ubuntu.com/legal/font-licence"),
}

# Families that draw something other than letters: bars, blocks, icons, nothing.
UNREADABLE = re.compile(r"^(Adobe Blank|Flow (Block|Circular|Rounded)|Libre Barcode .*|jsMath cm(ex|sy)10|Linefont|Wavefont|Material (Icons|Symbols).*|Noto (Color )?Emoji|Redacted.*|Yarndings .*)$")

# The line of every font, in parts of its em.
ASCENT, DESCENT = 0.95, 0.25

# Units to an em: enough for the size of a list's rows, and a smaller file than the fonts' own 1000 to 4096.
EM = 512


def answer(address):
    for attempt in range(4):
        try:
            return urllib.request.urlopen(urllib.request.Request(address, headers={"User-Agent": "curl/8"}), timeout=60).read()
        except Exception as problem:
            last = problem
            time.sleep(1 + attempt * 2)
    raise last


def small(name, style, number, about):
    italic = style.endswith("i")
    spec = f":ital,wght@{int(italic)},{style.rstrip('i')}"
    css = answer(CSS + urllib.parse.quote(name) + spec + "&text=" + urllib.parse.quote(name)).decode()
    found = re.search(r"url\(([^)]+)\) format\('truetype'\)", css)
    if not found:
        raise ValueError("no TrueType file")
    font = TTFont(io.BytesIO(answer(found.group(1))))
    letters = font.getBestCmap()
    lacking = [letter for letter in name if ord(letter) not in letters]
    if lacking:
        raise ValueError(f"has no {''.join(lacking)}")
    glyphs = font.getGlyphSet()
    for letter in set(name) - {" "}:
        pen = BoundsPen(glyphs)
        glyphs[letters[ord(letter)]].draw(pen)
        if pen.bounds is None:
            raise ValueError(f"draws nothing for {letter}")

    options = subset.Options(hinting=False, notdef_outline=False, name_IDs=[], layout_features=["kern", "liga", "calt", "clig", "ccmp", "locl", "mark", "mkmk", "curs", "rlig"])
    options.drop_tables += ["DSIG", "GDEF", "STAT", "meta", "vhea", "vmtx", "VORG", "BASE", "gasp", "MATH", "LTSH", "VDMX", "hdmx", "kern"] if "GPOS" in font else ["DSIG", "STAT", "meta", "gasp"]
    cut = subset.Subsetter(options)
    cut.populate(text=name)
    cut.subset(font)

    scale_upem(font, EM)
    # A few fonts have a space so wide that the next word is out of sight.
    if " " in name and font["hmtx"][letters[32]][0] > EM:
        font["hmtx"][letters[32]] = (EM // 4, 0)
    line, metrics = font["hhea"], font["OS/2"]
    line.ascent = metrics.sTypoAscender = metrics.usWinAscent = round(ASCENT * EM)
    line.descent = metrics.sTypoDescender = -round(DESCENT * EM)
    metrics.usWinDescent = round(DESCENT * EM)
    line.lineGap = metrics.sTypoLineGap = 0

    own = f"Name preview {number}"
    copyright, licence = about
    names = font["name"]
    names.names = []
    for key, text in {0: copyright, 1: own, 2: "Regular", 4: own, 6: own.replace(" ", ""), 13: licence[0], 14: licence[1]}.items():
        names.setName(text, key, 3, 1, 0x409)
    font["post"].formatType = 3.0
    out = io.BytesIO()
    font.save(out)
    return zlib.compress(out.getvalue(), 9)


def main():
    checkout, index, output = map(pathlib.Path, sys.argv[1:4])
    about = {}
    for path in checkout.glob("*/*/METADATA.pb"):
        text = path.read_text(encoding="utf-8")
        copyright = re.search(r'copyright: "((?:[^"\\]|\\.)*)"', text)
        about[re.search(r'^name: "(.*)"', text, re.M).group(1)] = (copyright.group(1) if copyright else "", LICENCES[re.search(r'^license: "(.*)"', text, re.M).group(1)])
    made, left = {}, []

    def make(at, line):
        name, _, _, styles = line.split("\t")
        if UNREADABLE.match(name):
            return left.append(f"{name}: no letters to read")
        keys = [style.split("=")[0] for style in styles.split(" ")]
        style = min(keys, key=lambda key: (key.endswith("i"), abs(int(key.rstrip("i")) - 400)))
        try:
            made[name] = small(name, style, at, about[name])
        except Exception as problem:
            left.append(f"{name}: {problem!r}")

    lines = index.read_text(encoding="utf-8").splitlines()
    with concurrent.futures.ThreadPoolExecutor(12) as pool:
        list(pool.map(make, range(len(lines)), lines))
    names = sorted(made, key=str.casefold)
    head = "".join(f"{name}\t{len(made[name])}\n" for name in names) + "\n"
    output.write_bytes(head.encode() + b"".join(made[name] for name in names))
    for each in sorted(left):
        print("left out", each, file=sys.stderr)
    print(f"{len(names)} families, {output.stat().st_size} bytes")


main()
