package com.isycat.dittoprint.model

/** Grids that were presets once: documents saved with them have them written out. */
internal val STICKERS = GridLayout("Stickers", Size(50.mm, 50.mm), Size(54.mm, 54.mm), fillMargin = 2.mm, printBacks = false, cutLines = CutLines.ELLIPSE, noun = "Sticker")
internal val NAME_BADGES = GridLayout("Name badges", Size(90.mm, 54.mm), Size(94.mm, 55.mm), fillGaps = false, printBacks = false, cutLines = CutLines.SQUARE, noun = "Badge")
