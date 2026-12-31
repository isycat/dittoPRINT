// Writes dittoPRINT's icon into icons/: the SVG masters, the PNG sizes and dittoprint.ico.
//     node tools/program-icons.mjs
// Needs Playwright with its Chromium, which draws the SVGs.
//
// The glyph is cardSTUDIO's icon (StudioIcon.kt in isycat/card-studio), path for path. The tile is the one dittoCAD, ditto3D and
// dittoCODE share, measured from their 1024 px artwork. The gradient
// runs from the top right corner of the glyph to its bottom left.
import { mkdirSync, writeFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import { fileURLToPath } from 'node:url'

const { chromium } = createRequire(import.meta.url)('playwright')
const out = fileURLToPath(new URL('../icons/', import.meta.url))

const GRADIENT = [[0, '#E0D2FF'], [0.25, '#C3ACFE'], [0.55, '#A685FC'], [1, '#855AF7']]

// The glyph in StudioIcon's own coordinates, and the box its ink fills there.
const GLYPH = `<path d="M26.5 26.75H68.5a5 5 0 0 1 5 5V96.75a5 5 0 0 1 -5 5H26.5a5 5 0 0 1 -5 -5V31.75a5 5 0 0 1 5 -5Z" stroke-width="7"/>
<path d="M40.6 14.25H89.3a5.35 5.35 0 0 1 5.35 5.35V84.05a5.35 5.35 0 0 1 -5.35 5.35H82.4" stroke-width="7"/>
<path d="M47.4 50.25L64.95 59.3L47.4 68.35L29.9 59.3Z" fill="url(#g)" stroke="none"/>
<path d="M29.8 69.95L47.4 79L65 69.95M29.8 80.55L47.4 89.6L65 80.55" stroke-width="5" stroke-linecap="round"/>`
const INK = { x: 18, y: 10.75, width: 80.15, height: 94.5 }

// How much of the square the glyph's height fills, as in the other icons.
const TILE_GLYPH = 0.717
const MARK_GLYPH = 0.9375

// At 16 and 20 px, all lines on whole pixels, so the cards and the layers stay apart. Drawn in 16 units.
const SMALL_TILE = { from: [13, 2], to: [3, 14], glyph: `<path d="M4.5 4.5H9.5a1 1 0 0 1 1 1V12.5a1 1 0 0 1 -1 1H4.5a1 1 0 0 1 -1 -1V5.5a1 1 0 0 1 1 -1Z"/>
<path d="M6 2.5H11.5a1 1 0 0 1 1 1V11"/>
<path d="M5 6h4v1h-1v1h-2v-1h-1ZM5 8h1v1h2v-1h1v1h-1v1h-2v-1h-1ZM5 10h1v1h2v-1h1v1h-1v1h-2v-1h-1Z" fill="url(#g)" stroke="none"/>` }
const SMALL_MARK = { from: [14, 1], to: [2, 15], glyph: `<path d="M3.5 4.5H9.5a1 1 0 0 1 1 1V13.5a1 1 0 0 1 -1 1H3.5a1 1 0 0 1 -1 -1V5.5a1 1 0 0 1 1 -1Z"/>
<path d="M5 1.5H12.5a1 1 0 0 1 1 1V12"/>
<path d="M5 6h3v1h1v1h-1v1h-3v-1h-1v-1h1ZM4 9h1v1h3v-1h1v1h-1v1h-3v-1h-1ZM4 11h1v1h3v-1h1v1h-1v1h-3v-1h-1Z" fill="url(#g)" stroke="none"/>` }

const gradient = (from, to) => `<defs><linearGradient id="g" gradientUnits="userSpaceOnUse" x1="${from[0]}" y1="${from[1]}" x2="${to[0]}" y2="${to[1]}">` +
    GRADIENT.map(([at, colour]) => `<stop offset="${at}" stop-color="${colour}"/>`).join('') + '</linearGradient></defs>'

// The tile in a square of [side]: background, border, corner radius.
const tile = side => `<rect x="${side * 0.016}" y="${side * 0.016}" width="${side * 0.968}" height="${side * 0.968}" rx="${side * 0.22}" ` +
    `fill="#1D1C28" stroke="#363545" stroke-width="${side * 0.032}"/>\n`

const svg = (side, body) => `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${side} ${side}">\n${body}\n</svg>\n`

function full(share, ground) {
    const scale = 1024 * share / INK.height
    const x = 512 - scale * (INK.x + INK.width / 2)
    const y = 512 - scale * (INK.y + INK.height / 2)
    return svg(1024, `${gradient([INK.x + INK.width, INK.y], [INK.x, INK.y + INK.height])}\n${ground}<g transform="translate(${x.toFixed(3)} ${y.toFixed(3)}) scale(${scale.toFixed(5)})" ` +
        `fill="none" stroke="url(#g)" stroke-linejoin="round">\n${GLYPH}\n</g>`)
}

// The small glyph on whole pixels in the middle of a square of [side].
const small = (side, look, ground) => svg(side, `${gradient(look.from, look.to)}\n${ground}<g transform="translate(${(side - 16) / 2} ${(side - 16) / 2})" fill="none" stroke="url(#g)" stroke-width="1" stroke-linejoin="round">\n${look.glyph}\n</g>`)

// Each version: the drawing at any size, and its own drawings for the smallest sizes.
const versions = {
    'dittoprint': { full: full(TILE_GLYPH, tile(1024)), own: { 16: small(16, SMALL_TILE, tile(16)), 20: small(20, SMALL_MARK, tile(20)) } },
    'dittoprint-mark': { full: full(MARK_GLYPH, ''), own: { 16: small(16, SMALL_MARK, '') } },
}
const SIZES = [16, 20, 24, 32, 40, 48, 64, 128, 180, 192, 256, 512, 1024]
const ICO_SIZES = [16, 20, 24, 32, 40, 48, 64, 128, 256]

/** An .ico of PNG pictures, which Windows reads since Vista. */
function ico(pictures) {
    const head = Buffer.alloc(6 + 16 * pictures.length)
    head.writeUInt16LE(1, 2)
    head.writeUInt16LE(pictures.length, 4)
    let at = head.length
    pictures.forEach(({ size, png }, i) => {
        const entry = 6 + 16 * i
        head.writeUInt8(size % 256, entry)
        head.writeUInt8(size % 256, entry + 1)
        head.writeUInt16LE(1, entry + 4)
        head.writeUInt16LE(32, entry + 6)
        head.writeUInt32LE(png.length, entry + 8)
        head.writeUInt32LE(at, entry + 12)
        at += png.length
    })
    return Buffer.concat([head, ...pictures.map(it => it.png)])
}

mkdirSync(`${out}png`, { recursive: true })
const browser = await chromium.launch()
const page = await browser.newPage()
for (const [name, looks] of Object.entries(versions)) {
    writeFileSync(`${out}${name}.svg`, looks.full)
    for (const [size, drawing] of Object.entries(looks.own)) writeFileSync(`${out}${name}-${size}.svg`, drawing)
    const pictures = []
    for (const size of SIZES) {
        await page.setViewportSize({ width: size, height: size })
        await page.setContent(`<style>body{margin:0}svg{display:block;width:${size}px;height:${size}px}</style>${looks.own[size] ?? looks.full}`)
        const png = await page.screenshot({ omitBackground: true })
        writeFileSync(`${out}png/${name}-${size}.png`, png)
        pictures.push({ size, png })
    }
    writeFileSync(`${out}${name}.ico`, ico(pictures.filter(it => ICO_SIZES.includes(it.size))))
}
await browser.close()
