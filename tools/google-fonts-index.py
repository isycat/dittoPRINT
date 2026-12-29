#!/usr/bin/env python3
"""Writes print-fonts/google-fonts.txt: every Google Fonts family with the address of a static TrueType file for each
of its styles.

usage: google-fonts-index.py <checkout of github.com/google/fonts> <output file>

The families and their styles are read from each family's METADATA.pb. The addresses are what the css2 service gives
a client that reads no variable fonts, which is one file per weight and slant. A line of the output is

    name <tab> category <tab> directory/version <tab> style=file style=file ...

where a style is its weight, with an i for italic, and a file's address is
https://fonts.gstatic.com/s/<directory/version>/<file>.ttf.
"""
import concurrent.futures
import pathlib
import re
import sys
import urllib.parse
import urllib.request

CSS = "https://fonts.googleapis.com/css2?family="
FILES = "https://fonts.gstatic.com/s/"


def family(path):
    text = path.read_text(encoding="utf-8")
    name = re.search(r'^name: "(.*)"', text, re.M).group(1)
    category = (re.search(r'^category: "(.*)"', text, re.M) or re.search(r"^category: (\w+)", text, re.M)).group(1)
    styles = set(re.findall(r'style: "(\w+)"\s+weight: (\d+)', text))
    axis = re.search(r'axes \{\s+tag: "wght"\s+min_value: ([\d.]+)\s+max_value: ([\d.]+)', text)
    weights = sorted({int(weight) for _, weight in styles})
    if axis:
        low, high = float(axis.group(1)), float(axis.group(2))
        weights = [weight for weight in range(100, 1000, 100) if low <= weight <= high]
    italic = any(style == "italic" for style, _ in styles)
    upright = any(style == "normal" for style, _ in styles)
    return name, category.replace("_", " ").capitalize(), weights, upright, italic


def addresses(entry):
    name, category, weights, upright, italic = entry
    slants = ([0] if upright else []) + ([1] if italic else [])
    spec = ";".join(f"{slant},{weight}" for slant in slants for weight in weights)
    url = CSS + urllib.parse.quote(name) + ":ital,wght@" + spec
    for attempt in range(3):
        try:
            css = urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "curl/8"}), timeout=30).read().decode()
            break
        except Exception as problem:
            css = None
            last = problem
    if css is None:
        return name, None, str(last)
    found = re.findall(r"font-style: (\w+);\s*font-weight: (\d+);(?:\s*font-stretch: [^;]+;)?\s*src: url\(([^)]+)\) format\('truetype'\)", css)
    if not found:
        return name, None, "no TrueType files"
    directory = None
    styles = []
    for style, weight, address in found:
        if not address.startswith(FILES) or not address.endswith(".ttf"):
            return name, None, "an address of another form: " + address
        folder, _, file = address[len(FILES):-4].rpartition("/")
        if directory not in (None, folder):
            return name, None, "files in more than one directory"
        directory = folder
        styles.append(f"{weight}{'i' if style == 'italic' else ''}={file}")
    return name, f"{name}\t{category}\t{directory}\t{' '.join(styles)}", None


def main():
    checkout, output = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2])
    entries = []
    for path in sorted(checkout.glob("*/*/METADATA.pb")):
        try:
            entries.append(family(path))
        except Exception as problem:
            print(f"skipped {path}: {problem}", file=sys.stderr)
    with concurrent.futures.ThreadPoolExecutor(12) as pool:
        results = list(pool.map(addresses, entries))
    lines = sorted((line for _, line, _ in results if line), key=str.casefold)
    for name, line, problem in results:
        if line is None:
            print(f"left out {name}: {problem}", file=sys.stderr)
    output.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"{len(lines)} families")


main()
