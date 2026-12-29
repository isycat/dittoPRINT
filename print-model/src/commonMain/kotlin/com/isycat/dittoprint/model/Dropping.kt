package com.isycat.dittoprint.model

/** The space between two pictures that are placed on a page together. */
val PLACED_GAP = 5.mm

/** The size a picture of so many pixels is placed at: 300 dots per inch, no larger than [room]. */
fun placedSize(pixelWidth: Int, pixelHeight: Int, room: Size): Size {
    val width = pixelWidth / 300.0 * 25.4
    val height = pixelHeight / 300.0 * 25.4
    val by = minOf(1.0, room.width.mm / width, room.height.mm / height)
    return Size(Length(width * by), Length(height * by))
}

/**
 * The frames of pictures of [sizes] placed together: the middle of the first is [at], the others stand to its right, and
 * a row that would pass [right] goes on under it, where the first one begins.
 */
fun placedFrames(sizes: List<Size>, at: Point, right: Length): List<Rect> {
    if (sizes.isEmpty()) return emptyList()
    val left = at.x - sizes[0].width / 2.0
    var x = left
    var y = at.y - sizes[0].height / 2.0
    var high = Length.ZERO
    return sizes.mapIndexed { index, size ->
        if (index > 0 && x > left && x + size.width > right) {
            x = left
            y += high + PLACED_GAP
            high = Length.ZERO
        }
        Rect(x, y, size.width, size.height).also {
            x = it.right + PLACED_GAP
            if (size.height > high) high = size.height
        }
    }
}

/** Every file the document takes pictures from, as it names them. */
fun PrintDocument.pictureSources(): Set<String> = buildSet {
    for (page in pages + parents) for (thing in page.objects) if (thing is Picture && thing.source.isNotEmpty() && Merge.fields(thing.source).isEmpty()) add(thing.source)
    for (item in items) {
        item.images.mapTo(this) { it.source }
        item.back?.takeIf { it.isNotEmpty() }?.let(::add)
    }
    grid?.back?.takeIf { it.isNotEmpty() }?.let(::add)
}
