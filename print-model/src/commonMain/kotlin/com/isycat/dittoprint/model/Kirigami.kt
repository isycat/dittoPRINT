package com.isycat.dittoprint.model

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** A board or paper a pattern is cut from. */
@Serializable
data class Board(val name: String, val thickness: Length, /** Grams per square metre. */ val weight: Double, /** Its own colour, where nothing is printed. */ val rgb: Int = 0xF4F1EA) {
    companion object {
        val PAPER = Board("Paper, 120 g/m²", 0.15.mm, 120.0)
        val CARD = Board("Card, 300 g/m²", 0.5.mm, 300.0)
        val GREY = Board("Grey board, 1 mm", 1.mm, 650.0, 0x9C9A94)
        val E_FLUTE = Board("E flute", 1.6.mm, 400.0, 0xD4B07A)
        val B_FLUTE = Board("B flute", 3.mm, 500.0, 0xD4B07A)
        val all = listOf(PAPER, CARD, GREY, E_FLUTE, B_FLUTE)
    }
}

/** Cards a box is made to hold: its inside size follows from them. */
@Serializable
data class CardFit(val card: Size = Size(63.mm, 88.mm), val cards: Int = 60, val cardThickness: Length = 0.3.mm, val clearance: Length = 1.mm) {
    val width: Length get() = card.width + clearance * 2.0
    val height: Length get() = card.height + clearance * 2.0
    val depth: Length get() = cardThickness * cards.toDouble() + clearance * 2.0
}

@Serializable
enum class PresetGroupKind(val label: String, val chip: String) {
    CARDS("Boxes for cards and games", "Cards and games"), CARTONS("Cartons", "Cartons"), SHIPPING("Shipping boxes", "Shipping boxes"), PAPER("Folded paper", "Folded paper"),
}

/** A pattern dittoPRINT draws from a few sizes. */
@Serializable
enum class KirigamiPreset(
    val label: String,
    val group: PresetGroupKind,
    val about: String,
    /** Its code in the standard it follows, where it has one. */
    val code: String = "",
    val board: Board = Board.CARD,
    val width: Double = 65.0,
    val height: Double = 90.0,
    val depth: Double = 20.0,
    /** Whether it has a depth at all: a folded sheet has none. */
    val deep: Boolean = true,
    val glued: Boolean = true,
    val fromCards: Boolean = false,
    /** Whether it stands on the panel the others fold round, as a tray does on its base. */
    val lies: Boolean = false,
    /** Whether new documents can be made of it. One that is not offered is kept for the documents that have it. */
    val offered: Boolean = true,
) {
    TUCK_BOX("Card tuck box", PresetGroupKind.CARDS, "Glued", fromCards = true),
    DECK_BOX("Deck box", PresetGroupKind.CARDS, "Lid and base, glued", board = Board.GREY, width = 67.0, height = 92.0, depth = 45.0, lies = true),
    TOKEN_TRAY("Token tray", PresetGroupKind.CARDS, "Glued corners", width = 120.0, height = 80.0, depth = 25.0, lies = true),
    CARD_DIVIDERS("Card dividers", PresetGroupKind.CARDS, "Not glued", width = 66.0, height = 91.0, deep = false, glued = false),
    STRAIGHT_TUCK("Straight tuck end", PresetGroupKind.CARTONS, "ECMA A20.20.01.01", "ECMA A20.20.01.01", width = 60.0, height = 120.0, depth = 40.0),
    REVERSE_TUCK("Reverse tuck end", PresetGroupKind.CARTONS, "ECMA A20.20.03.01", "ECMA A20.20.03.01", width = 60.0, height = 120.0, depth = 40.0),
    SNAP_LOCK("Snap lock bottom", PresetGroupKind.CARTONS, "ECMA A55.20.01.03", "ECMA A55.20.01.03", width = 60.0, height = 120.0, depth = 40.0),
    CRASH_LOCK("Crash lock bottom", PresetGroupKind.CARTONS, "ECMA A60.20.00.03", "ECMA A60.20.00.03", width = 60.0, height = 120.0, depth = 40.0),
    SLEEVE("Sleeve", PresetGroupKind.CARTONS, "ECMA A01.01.00.00", "ECMA A01.01.00.00", width = 100.0, height = 60.0, depth = 30.0),
    HANGING_TAB("Hanging tab", PresetGroupKind.CARTONS, "ECMA A20.21.03.03", "ECMA A20.21.03.03", width = 60.0, height = 120.0, depth = 30.0),
    MAILER("Mailer", PresetGroupKind.SHIPPING, "FEFCO 0427", "FEFCO 0427", Board.E_FLUTE, 200.0, 52.0, 148.0, glued = false, lies = true),
    SLOTTED_BOX("Slotted box", PresetGroupKind.SHIPPING, "FEFCO 0201", "FEFCO 0201", Board.B_FLUTE, 300.0, 200.0, 200.0),
    FULL_OVERLAP("Full overlap box", PresetGroupKind.SHIPPING, "FEFCO 0203", "FEFCO 0203", Board.B_FLUTE, 300.0, 200.0, 150.0),
    LID_AND_BASE("Lid and base", PresetGroupKind.SHIPPING, "FEFCO 0301", "FEFCO 0301", Board.E_FLUTE, 250.0, 60.0, 180.0, glued = false, lies = true),
    ENVELOPE("Envelope", PresetGroupKind.PAPER, "C6 to C4", board = Board.PAPER, width = 162.0, height = 114.0, deep = false),
    HALF_FOLD("Half fold", PresetGroupKind.PAPER, "4 pages", board = Board.PAPER, width = 148.0, height = 210.0, deep = false, glued = false),
    LETTER_FOLD("Letter fold", PresetGroupKind.PAPER, "6 pages", board = Board.PAPER, width = 99.0, height = 210.0, deep = false, glued = false),
    Z_FOLD("Z-fold", PresetGroupKind.PAPER, "6 pages", board = Board.PAPER, width = 99.0, height = 210.0, deep = false, glued = false),
    TENT_CARD("Tent card", PresetGroupKind.PAPER, "Glued or tabbed", width = 100.0, height = 60.0, depth = 50.0, lies = true, offered = false),
    DOCUMENT_WALLET("Document wallet", PresetGroupKind.PAPER, "For A4 sheets", width = 220.0, height = 310.0, deep = false),
    ;

    companion object {
        /** The presets to choose from. */
        val offered: List<KirigamiPreset> = entries.filter { it.offered }
    }
}

/** What a kirigami document is made from: the preset and the sizes the person sets. Its panels and lines follow. */
@Serializable
data class Kirigami(
    val preset: KirigamiPreset = KirigamiPreset.TUCK_BOX,
    /** The room inside: across, up and through. For folded paper, the size of one panel. */
    val width: Length = preset.width.mm,
    val height: Length = preset.height.mm,
    val depth: Length = preset.depth.mm,
    /** The cards the inside size is taken from, where it is. */
    val cards: CardFit? = if (preset.fromCards) CardFit() else null,
    val board: Board = preset.board,
    val glueFlap: Length = 13.mm,
    val tuckFlap: Length = 15.mm,
    val thumbCut: Boolean = true,
    /** Whether the person sets the outside size. The inside, which is kept, follows from it and the board. */
    val sizeOutside: Boolean = false,
    val registerMarks: Boolean = true,
    /** The colour each panel is printed in, by panel id. */
    val fills: Map<String, Ink> = emptyMap(),
    /** The angle a fold is made to where it is not the preset's own, by the fold's name. */
    val angles: Map<String, Double> = emptyMap(),
    /** Which way a fold is made where it is not the preset's own, by the fold's name. */
    val ways: Map<String, FoldWay> = emptyMap(),
    /** Whether a panel takes glue where that is not the preset's own, by panel id. */
    val glue: Map<String, Boolean> = emptyMap(),
) {
    val thickness: Length get() = board.thickness

    /** The sizes with those of the cards applied, where the size comes from cards. */
    fun sized(): Kirigami = cards?.let { copy(width = it.width, height = it.height, depth = it.depth) } ?: this

    /** With a size set by hand. A size taken from cards is one no longer; the sizes not set stay as the cards made them. */
    fun sizedByHand(width: Length? = null, height: Length? = null, depth: Length? = null): Kirigami {
        val from = if (cards != null) sized().copy(cards = null, sizeOutside = false) else this
        return from.copy(width = width ?: from.width, height = height ?: from.height, depth = depth ?: from.depth)
    }

    val outside: Triple<Length, Length, Length> get() = Triple(width + thickness * 2.0, height + thickness * 2.0, depth + thickness * 2.0)

    /** The room inside, in cubic centimetres. */
    val volume: Double get() = width.mm * height.mm * depth.mm / 1000

    /** The pattern, its top left corner at the page's. */
    fun pattern(): FoldPattern {
        val drawn = Patterns(this).make()
        val made = if (angles.isEmpty() && ways.isEmpty() && glue.isEmpty()) drawn else FoldPattern(
            drawn.panels.map { panel ->
                val angled = angles[panel.step]?.takeIf { panel.parent != null }?.let { panel.copy(angle = it) } ?: panel
                val turned = ways[panel.step]?.takeIf { panel.parent != null }?.let { angled.copy(way = it) } ?: angled
                glue[panel.id]?.let { turned.copy(glue = it) } ?: turned
            },
            drawn.holes,
        )
        val bounds = made.bounds
        return made.movedBy(-bounds.x, -bounds.y)
    }

    /** The weight of the cut pattern in grams. */
    fun weight(pattern: FoldPattern = pattern()): Double = pattern.panels.sumOf { it.area } / 1_000_000 * board.weight
}

/** Draws the pattern of each preset. Sizes are in millimetres, x to the right and y down. */
private class Patterns(private val k: Kirigami) {
    private companion object {
        /** How far the tab a box hangs by stands over the box. */
        const val HANGER = 30.0

        /** How far a divider's tab stands over the cards. */
        const val TAB = 10.0
    }

    private val t = k.thickness.mm
    // A panel is as wide as the room inside and the board it wraps round.
    private val w = k.width.mm + t
    private val h = k.height.mm + t
    private val d = k.depth.mm + t
    private val panels = mutableListOf<FoldPanel>()
    private val holes = mutableListOf<List<Point>>()

    private fun p(x: Double, y: Double) = Point(Length(x), Length(y))

    private fun add(id: String, name: String, corners: List<Point>, parent: String? = null, hinge: Pair<Point, Point>? = null, angle: Double = 90.0, way: FoldWay = FoldWay.AWAY, row: String = name, step: String = name, glue: Boolean = false, tucks: Boolean = false) {
        panels += FoldPanel(id, name, corners, parent, hinge, angle, way, row, step, glue, tucks)
    }

    private fun box(x: Double, y: Double, width: Double, height: Double) = listOf(p(x, y), p(x + width, y), p(x + width, y + height), p(x, y + height))

    /** A quarter turn of radius [r] about ([cx], [cy]) from the angle [from] degrees, clockwise on the page. */
    private fun arc(cx: Double, cy: Double, r: Double, from: Double, sweep: Double = 90.0, pieces: Int = 8): List<Point> = (0..pieces).map { piece ->
        val angle = (from + sweep * piece / pieces) * PI / 180
        p(cx + cos(angle) * r, cy + sin(angle) * r)
    }

    /**
     * A flap on the edge from ([ax], [ay]) to ([bx], [by]), standing [out] from it to the left of that way on the page
     * (to the right where [out] is negative). Its far end is [taper] narrower on each side, with corners of radius [round].
     */
    private fun flap(ax: Double, ay: Double, bx: Double, by: Double, out: Double, taper: Double = 0.0, round: Double = 0.0, taperStart: Double = taper, taperEnd: Double = taper): Pair<List<Point>, Pair<Point, Point>> {
        val long = kotlin.math.hypot(bx - ax, by - ay)
        val ux = if (long > 0) (bx - ax) / long else 1.0
        val uy = if (long > 0) (by - ay) / long else 0.0
        // Left of the way from a to b, with y down.
        val nx = uy
        val ny = -ux
        fun at(along: Double, off: Double) = p(ax + ux * along + nx * off, ay + uy * along + ny * off)
        val sign = if (out < 0) -1.0 else 1.0
        // On an edge shorter than its tapers the far end comes to a point.
        val least = minOf(1.0, long / (taperStart + taperEnd))
        val start = if (least < 1) taperStart * least else taperStart
        val end = if (least < 1) taperEnd * least else taperEnd
        val r = round.coerceIn(0.0, minOf(abs(out), (long - start - end) / 2).coerceAtLeast(0.0))
        val far = mutableListOf<Point>()
        if (r <= 0.0) {
            far += at(long - end, out)
            far += at(start, out)
        } else {
            val pieces = 8
            for (piece in 0..pieces) {
                val angle = PI / 2 * piece / pieces
                far += at(long - end - r + cos(angle) * r, out - sign * r + sign * sin(angle) * r)
            }
            for (piece in 0..pieces) {
                val angle = PI / 2 * piece / pieces
                far += at(start + r - sin(angle) * r, out - sign * r + sign * cos(angle) * r)
            }
        }
        return (listOf(at(0.0, 0.0), at(long, 0.0)) + far) to (at(0.0, 0.0) to at(long, 0.0))
    }

    private fun addFlap(id: String, name: String, parent: String, made: Pair<List<Point>, Pair<Point, Point>>, angle: Double = 90.0, way: FoldWay = FoldWay.AWAY, row: String = name, step: String = name, glue: Boolean = false, tucks: Boolean = false) =
        add(id, name, made.first, parent, made.second, angle, way, row, step, glue, tucks)

    fun make(): FoldPattern {
        when (k.preset) {
            KirigamiPreset.STRAIGHT_TUCK -> tuck(baseOnBack = false)
            KirigamiPreset.TUCK_BOX, KirigamiPreset.REVERSE_TUCK -> tuck(baseOnBack = true)
            KirigamiPreset.SNAP_LOCK -> {
                walls(thumbCut = k.thumbCut)
                snapBase()
                lid()
            }
            KirigamiPreset.CRASH_LOCK -> {
                walls(thumbCut = k.thumbCut)
                crashBase()
                lid()
            }
            KirigamiPreset.HANGING_TAB -> {
                walls(thumbCut = false, hanger = true)
                tuckBase(baseOnBack = false)
                lid()
            }
            KirigamiPreset.CARD_DIVIDERS -> dividers()
            KirigamiPreset.DOCUMENT_WALLET -> wallet()
            KirigamiPreset.SLEEVE -> sleeve()
            KirigamiPreset.TOKEN_TRAY -> tray("", 0.0, 0.0, w, h, d, glue = true)
            KirigamiPreset.DECK_BOX -> lidAndBase(w, h, d, glue = true, lid = minOf(d, 20.0))
            // A shipping box is as high as its height says, and its base is its width by its depth.
            KirigamiPreset.LID_AND_BASE -> lidAndBase(w, d, h, glue = false, lid = h)
            KirigamiPreset.MAILER -> mailer()
            KirigamiPreset.SLOTTED_BOX -> slotted(d / 2)
            KirigamiPreset.FULL_OVERLAP -> slotted(d)
            KirigamiPreset.ENVELOPE -> envelope()
            KirigamiPreset.HALF_FOLD -> leaves(2, listOf(FoldWay.AWAY))
            KirigamiPreset.LETTER_FOLD -> leaves(3, listOf(FoldWay.AWAY, FoldWay.AWAY))
            KirigamiPreset.Z_FOLD -> leaves(3, listOf(FoldWay.AWAY, FoldWay.TOWARDS))
            KirigamiPreset.TENT_CARD -> tent()
        }
        return FoldPattern(panels, holes)
    }

    /**
     * A tuck end carton: glue flap, back, left side, front and right side in a row, with the lid on the front. A straight
     * tuck has the base on the front too; a reverse tuck has it on the back.
     */
    private fun tuck(baseOnBack: Boolean) {
        walls(thumbCut = k.thumbCut)
        // The base folds first, so the box stands before it is closed.
        tuckBase(baseOnBack)
        lid()
    }

    /**
     * The walls of a carton: glue flap, back, left side, front and right side in a row. With [hanger] the back goes on
     * upwards into a tab with a hole, which the box hangs by.
     */
    private fun walls(thumbCut: Boolean, hanger: Boolean = false) {
        val glue = k.glueFlap.mm
        add("front", "Front", box(0.0, 0.0, w, h))
        add("left", "Left side", box(-d, 0.0, d, h), "front", p(0.0, 0.0) to p(0.0, h))
        add("right", "Right side", box(w, 0.0, d, h), "front", p(w, 0.0) to p(w, h))
        val back = when {
            hanger -> {
                val up = HANGER
                val r = minOf(6.0, w / 4)
                val hole = minOf(4.0, w / 6)
                holes += arc(-d - w / 2, -up / 2, hole, 0.0, 360.0, 24).dropLast(1)
                listOf(p(-d - w, 0.0)) + arc(-d - w + r, -up + r, r, 180.0, 90.0) + arc(-d - r, -up + r, r, 270.0, 90.0) + listOf(p(-d, 0.0), p(-d, h), p(-d - w, h))
            }
            thumbCut -> {
                val r = minOf(8.0, w / 4)
                listOf(p(-d - w, 0.0)) + arc(-d - w / 2, 0.0, r, 180.0, -180.0, 12) + listOf(p(-d, 0.0), p(-d, h), p(-d - w, h))
            }
            else -> box(-d - w, 0.0, w, h)
        }
        add("back", "Back", back, "left", p(-d, 0.0) to p(-d, h))
        addFlap("glue", "Glue flap", "back", flap(-d - w, 0.0, -d - w, h, -glue, taper = minOf(3.0, glue / 2)), glue = true, tucks = true)
    }

    private val dust get() = minOf(d * 0.9, w / 2)
    private val slant get() = minOf(2.0, dust / 4)

    /** A base that tucks in, with a dust flap on each side: on the back for a reverse tuck, else on the front. */
    private fun tuckBase(baseOnBack: Boolean) {
        val tuck = k.tuckFlap.mm.coerceAtMost(d)
        val baseOn = if (baseOnBack) "back" else "front"
        val baseX = if (baseOnBack) -d - w else 0.0
        addFlap("dust-left-base", "Base dust flap", "left", flap(-d, h, 0.0, h, -dust, taper = slant), row = "Dust flaps", step = "Base dust flaps")
        addFlap("dust-right-base", "Base dust flap", "right", flap(w, h, w + d, h, -dust, taper = slant), row = "Dust flaps", step = "Base dust flaps")
        addFlap("base", "Base", baseOn, flap(baseX, h, baseX + w, h, -d))
        addFlap("base-tuck", "Base tuck flap", "base", flap(baseX, h + d, baseX + w, h + d, -tuck, taper = 1.0, round = minOf(6.0, tuck / 2)), row = "Base", step = "Base tuck flap", tucks = true)
    }

    /** The lid on the front, with its tuck flap and a dust flap on each side. */
    private fun lid() {
        val tuck = k.tuckFlap.mm.coerceAtMost(d)
        addFlap("dust-left-lid", "Lid dust flap", "left", flap(-d, 0.0, 0.0, 0.0, dust, taper = slant), row = "Dust flaps", step = "Lid dust flaps")
        addFlap("dust-right-lid", "Lid dust flap", "right", flap(w, 0.0, w + d, 0.0, dust, taper = slant), row = "Dust flaps", step = "Lid dust flaps")
        addFlap("lid", "Lid", "front", flap(0.0, 0.0, w, 0.0, d))
        addFlap("lid-tuck", "Lid tuck flap", "lid", flap(0.0, -d, w, -d, tuck, taper = 1.0, round = minOf(6.0, tuck / 2)), row = "Lid", step = "Lid tuck flap", tucks = true)
    }

    /**
     * A base that locks without glue: the side flaps fold in, the back flap over them, and the front flap's tongue goes
     * in behind the back flap.
     */
    private fun snapBase() {
        val side = minOf(d / 2, w / 2 - 1)
        val reach = d * 0.6
        val tongue = d * 0.3
        addFlap("base-left", "Base side flap", "left", flap(-d, h, 0.0, h, -side, taperStart = 1.0, taperEnd = side * 0.6), row = "Base flaps", step = "Base side flaps")
        addFlap("base-right", "Base side flap", "right", flap(w, h, w + d, h, -side, taperStart = side * 0.6, taperEnd = 1.0), row = "Base flaps", step = "Base side flaps")
        addFlap("base-back", "Base back flap", "back", flap(-d - w, h, -d, h, -reach, taper = minOf(d * 0.25, w / 6)), row = "Base flaps")
        val third = w / 3
        val locking = listOf(
            p(0.0, h), p(w, h), p(w - 2, h + reach), p(w - third, h + reach), p(w - third - 2, h + reach + tongue),
            p(third + 2, h + reach + tongue), p(third, h + reach), p(2.0, h + reach),
        )
        add("base-front", "Base locking flap", locking, "front", p(0.0, h) to p(w, h), row = "Base flaps")
    }

    /**
     * A base that is glued flat and opens as the carton is set up: the front and back flaps each have a corner that folds
     * back along a slanted line and is glued to the side flap beside it.
     */
    private fun crashBase() {
        val reach = minOf(d * 0.55, w / 2)
        val side = minOf(d / 2, w / 2 - 1)
        addFlap("base-left", "Base side flap", "left", flap(-d, h, 0.0, h, -side, taperStart = 1.0, taperEnd = side * 0.8), row = "Base flaps", step = "Base side flaps")
        addFlap("base-right", "Base side flap", "right", flap(w, h, w + d, h, -side, taperStart = 1.0, taperEnd = side * 0.8), row = "Base flaps", step = "Base side flaps")
        for ((id, name, x) in listOf(Triple("front", "front", 0.0), Triple("back", "back", -d - w))) {
            add("base-$id", "Base $name flap", listOf(p(x, h), p(x + w, h), p(x + w, h + reach), p(x + reach, h + reach)), id, p(x, h) to p(x + w, h), row = "Base flaps", step = "Base main flaps")
            add(
                "base-$id-corner", "Base glue corner", listOf(p(x, h), p(x + reach, h + reach), p(x, h + reach)), "base-$id", p(x, h) to p(x + reach, h + reach),
                angle = 180.0, way = FoldWay.TOWARDS, row = "Base glue corners", step = "Base glue corners", glue = true,
            )
        }
    }

    /** Three dividers side by side, their tabs at the left, in the middle and at the right. Nothing folds. */
    private fun dividers() {
        val tab = TAB
        val wide = w / 3
        for (index in 0 until 3) {
            val x = index * (w + 5.0)
            val from = x + index * wide
            val to = from + wide
            val corners = listOf(p(x, tab), p(from, tab), p(from + 2, 0.0), p(to - 2, 0.0), p(to, tab), p(x + w, tab), p(x + w, tab + h), p(x, tab + h))
            add("divider-${index + 1}", "Divider ${index + 1}", corners.filterIndexed { at, point -> at == 0 || point != corners[at - 1] }, row = "Dividers")
        }
    }

    /** A wallet for sheets: back and front, and a pocket that folds up inside the back and is glued to it by its tab. */
    private fun wallet() {
        val pocket = h * 0.3
        val tab = k.glueFlap.mm
        add("back", "Back", box(0.0, 0.0, w, h))
        add("pocket", "Pocket", box(0.0, h, w, pocket), "back", p(0.0, h) to p(w, h), angle = 180.0)
        addFlap("pocket-tab", "Pocket tab", "pocket", flap(w, h, w, h + pocket, tab, taper = minOf(3.0, tab / 2)), angle = 180.0, glue = true, tucks = true)
        add("front", "Front", box(-w, 0.0, w, h), "back", p(0.0, 0.0) to p(0.0, h), angle = 180.0)
    }

    private fun sleeve() {
        val glue = k.glueFlap.mm
        add("front", "Front", box(0.0, 0.0, w, h))
        add("left", "Left side", box(-d, 0.0, d, h), "front", p(0.0, 0.0) to p(0.0, h))
        add("right", "Right side", box(w, 0.0, d, h), "front", p(w, 0.0) to p(w, h))
        add("back", "Back", box(-d - w, 0.0, w, h), "left", p(-d, 0.0) to p(-d, h))
        addFlap("glue", "Glue flap", "back", flap(-d - w, 0.0, -d - w, h, -glue, taper = minOf(3.0, glue / 2)), glue = true, tucks = true)
    }

    /** An open tray at ([x], [y]): a base of [across] by [down] with four walls of [wall], and corner tabs on the long walls. */
    private fun tray(prefix: String, x: Double, y: Double, across: Double, down: Double, wall: Double, glue: Boolean) {
        fun id(name: String) = if (prefix.isEmpty()) name else "$prefix-$name"
        val title = if (prefix.isEmpty()) "" else "${prefix.replaceFirstChar { it.uppercase() }} "
        fun named(name: String) = if (title.isEmpty()) name else title + name.replaceFirstChar { it.lowercase() }
        val tab = minOf(wall * 0.9, down / 2 - 1)
        add(id("base"), if (prefix.isEmpty()) "Base" else prefix.replaceFirstChar { it.uppercase() }, box(x, y, across, down))
        add(id("back"), named("Back wall"), box(x, y - wall, across, wall), id("base"), p(x, y) to p(x + across, y))
        add(id("front"), named("Front wall"), box(x, y + down, across, wall), id("base"), p(x, y + down) to p(x + across, y + down))
        // The tabs fold before the side walls, which close over them.
        val slant = minOf(2.0, wall / 4)
        addFlap(id("tab-back-left"), named("Corner tab"), id("back"), flap(x, y, x, y - wall, tab, taperStart = 0.5, taperEnd = slant), row = named("Corner tabs"), step = named("Corner tabs"), glue = glue, tucks = true)
        addFlap(id("tab-back-right"), named("Corner tab"), id("back"), flap(x + across, y, x + across, y - wall, -tab, taperStart = 0.5, taperEnd = slant), row = named("Corner tabs"), step = named("Corner tabs"), glue = glue, tucks = true)
        addFlap(id("tab-front-left"), named("Corner tab"), id("front"), flap(x, y + down, x, y + down + wall, -tab, taperStart = 0.5, taperEnd = slant), row = named("Corner tabs"), step = named("Corner tabs"), glue = glue, tucks = true)
        addFlap(id("tab-front-right"), named("Corner tab"), id("front"), flap(x + across, y + down, x + across, y + down + wall, tab, taperStart = 0.5, taperEnd = slant), row = named("Corner tabs"), step = named("Corner tabs"), glue = glue, tucks = true)
        add(id("left"), named("Left wall"), box(x - wall, y, wall, down), id("base"), p(x, y) to p(x, y + down))
        add(id("right"), named("Right wall"), box(x + across, y, wall, down), id("base"), p(x + across, y) to p(x + across, y + down))
    }

    /** Two trays side by side: the base, and a lid that goes over it. */
    private fun lidAndBase(across: Double, down: Double, wall: Double, glue: Boolean, lid: Double) {
        tray("base", 0.0, 0.0, across, down, wall, glue)
        val over = t * 2 + 1
        tray("lid", across + wall + lid + 10.0 + over, 0.0, across + over, down + over, lid, glue)
    }

    /**
     * A mailer in one piece: lid front, lid, back wall, base, front wall and its roll down the middle; side walls with
     * liners that fold over, on the base; flaps on the lid and tabs on the front and back walls.
     */
    private fun mailer() {
        // Here the height of the box is the wall, and the depth is front to back.
        val wall = h
        val deep = d
        val tab = minOf(wall * 0.9, deep / 3)
        add("base", "Base", box(0.0, 0.0, w, deep))
        add("back", "Back wall", box(0.0, -wall, w, wall), "base", p(0.0, 0.0) to p(w, 0.0))
        add("front", "Front wall", box(0.0, deep, w, wall), "base", p(0.0, deep) to p(w, deep))
        addFlap("tab-back-left", "Back tab", "back", flap(0.0, 0.0, 0.0, -wall, tab, taperStart = 0.5, taperEnd = 2.0), row = "Wall tabs", step = "Wall tabs", tucks = true)
        addFlap("tab-back-right", "Back tab", "back", flap(w, 0.0, w, -wall, -tab, taperStart = 0.5, taperEnd = 2.0), row = "Wall tabs", step = "Wall tabs", tucks = true)
        addFlap("tab-front-left", "Front tab", "front", flap(0.0, deep, 0.0, deep + wall, -tab, taperStart = 0.5, taperEnd = 2.0), row = "Wall tabs", step = "Wall tabs", tucks = true)
        addFlap("tab-front-right", "Front tab", "front", flap(w, deep, w, deep + wall, tab, taperStart = 0.5, taperEnd = 2.0), row = "Wall tabs", step = "Wall tabs", tucks = true)
        add("left", "Left wall", box(-wall, 0.0, wall, deep), "base", p(0.0, 0.0) to p(0.0, deep))
        addFlap("left-liner", "Left liner", "left", flap(-wall, 0.0, -wall, deep, -(wall - t), taper = t + 0.5), angle = 180.0)
        add("right", "Right wall", box(w, 0.0, wall, deep), "base", p(w, 0.0) to p(w, deep))
        addFlap("right-liner", "Right liner", "right", flap(w + wall, 0.0, w + wall, deep, wall - t, taper = t + 0.5), angle = 180.0)
        addFlap("front-roll", "Front roll", "front", flap(0.0, deep + wall, w, deep + wall, -(wall - t), taper = t + 0.5), angle = 180.0)
        add("lid", "Lid", box(0.0, -wall - deep, w, deep), "back", p(0.0, -wall) to p(w, -wall))
        addFlap("lid-flap-left", "Lid flap", "lid", flap(0.0, -wall, 0.0, -wall - deep, wall - t, taperStart = t + 1, taperEnd = minOf(wall, deep / 6)), row = "Lid flaps", step = "Lid flaps", tucks = true)
        addFlap("lid-flap-right", "Lid flap", "lid", flap(w, -wall, w, -wall - deep, -(wall - t), taperStart = t + 1, taperEnd = minOf(wall, deep / 6)), row = "Lid flaps", step = "Lid flaps", tucks = true)
        addFlap("lid-front", "Lid front", "lid", flap(0.0, -wall - deep, w, -wall - deep, wall - t, taper = t + 0.5), tucks = true)
    }

    /** A slotted box: four walls in a row with a glue flap, and a flap of [reach] at the top and bottom of each wall. */
    private fun slotted(reach: Double) {
        val glue = maxOf(k.glueFlap.mm, 25.0)
        val slot = maxOf(t, 1.0)
        val walls = listOf(Triple("front", "Front", w), Triple("right", "Right side", d), Triple("back", "Back", w), Triple("left", "Left side", d))
        var x = 0.0
        var before: String? = null
        val starts = mutableListOf<Double>()
        for ((id, name, wide) in walls) {
            starts += x
            add(id, name, box(x, 0.0, wide, h), before, before?.let { p(x, 0.0) to p(x, h) })
            before = id
            x += wide
        }
        addFlap("glue", "Glue flap", "front", flap(0.0, 0.0, 0.0, h, -glue, taper = minOf(8.0, glue / 3)), glue = true, tucks = true)
        // The flaps of the sides go in first, then those of the front and back close over them.
        for (top in listOf(false, true)) for (inner in listOf(true, false)) walls.forEachIndexed { index, (id, name, wide) ->
            if ((index % 2 == 1) != inner) return@forEachIndexed
            val left = starts[index] + slot / 2
            val right = starts[index] + wide - slot / 2
            val side = if (top) "Top" else "Bottom"
            val made = if (top) flap(left, 0.0, right, 0.0, reach) else flap(left, h, right, h, -reach)
            addFlap("$id-${side.lowercase()}", "$side flap, ${name.lowercase()}", id, made, row = "$side flaps", step = if (inner) "$side inner flaps" else "$side outer flaps")
        }
    }

    /** An envelope: the front in the middle, with side flaps, a bottom flap that glues to them and a top flap that closes it. */
    private fun envelope() {
        val side = minOf(20.0, w / 6)
        val bottom = h * 0.62
        val top = h * 0.45
        add("front", "Front", box(0.0, 0.0, w, h))
        addFlap("side-left", "Side flap", "front", flap(0.0, 0.0, 0.0, h, -side, taper = minOf(8.0, side / 2), round = 3.0), angle = 180.0, row = "Side flaps", step = "Side flaps", glue = true)
        addFlap("side-right", "Side flap", "front", flap(w, 0.0, w, h, side, taper = minOf(8.0, side / 2), round = 3.0), angle = 180.0, row = "Side flaps", step = "Side flaps", glue = true)
        addFlap("bottom", "Bottom flap", "front", flap(0.0, h, w, h, -bottom, taper = minOf(side, w / 8), round = 6.0), angle = 180.0)
        addFlap("top", "Top flap", "front", flap(0.0, 0.0, w, 0.0, top, taper = minOf(side * 2, w / 4), round = 10.0), angle = 180.0)
    }

    /** A sheet folded into [count] panels side by side, each fold of [ways] in turn. */
    private fun leaves(count: Int, ways: List<FoldWay>) {
        val names = if (count == 2) listOf("Front", "Back") else listOf("Left panel", "Middle panel", "Right panel")
        // The middle panel stays; a letter fold's inner panel is a little narrower so it lies inside.
        val root = if (count == 2) 0 else 1
        add("panel-$root", names[root], box(root * w, 0.0, w, h))
        if (count == 2) {
            add("panel-1", names[1], box(w, 0.0, w, h), "panel-0", p(w, 0.0) to p(w, h), angle = 180.0, way = ways[0])
            return
        }
        val inner = if (ways[0] == ways[1]) 2.0 else 0.0
        add("panel-2", names[2], box(2 * w, 0.0, w - inner, h), "panel-1", p(2 * w, 0.0) to p(2 * w, h), angle = 180.0, way = ways[1])
        add("panel-0", names[0], box(0.0, 0.0, w, h), "panel-1", p(w, 0.0) to p(w, h), angle = 180.0, way = ways[0])
    }

    /** A tent card: a base, two faces that lean on each other over it, and a tab that holds the second face to the base. */
    private fun tent() {
        val base = d
        val tab = k.glueFlap.mm
        // The faces and the base make a triangle: the angle between a face and the base.
        val lean = kotlin.math.acos((base / 2 / h).coerceIn(0.0, 1.0)) * 180 / PI
        add("base", "Base", box(0.0, 2 * h, w, base))
        add("front", "Front", box(0.0, h, w, h), "base", p(0.0, 2 * h) to p(w, 2 * h), angle = 180 - lean)
        add("back", "Back", box(0.0, 0.0, w, h), "front", p(0.0, h) to p(w, h), angle = 2 * lean)
        addFlap("tab", "Tab", "base", flap(0.0, 2 * h + base, w, 2 * h + base, -tab, taper = 3.0), angle = 180 - lean, glue = true, tucks = true)
    }
}

/** The objects of [page] that lie on [panel]: those whose middle is in it. */
fun Page.artworkOn(panel: FoldPanel): List<PrintObject> = objects.filter { panel.holds(it.frame.centre) }

/** The document with the artwork on [panel] turned by [degrees] clockwise about the panel's middle. */
fun PrintDocument.withArtworkTurned(pageId: String, panel: FoldPanel, degrees: Double = 90.0): PrintDocument {
    val page = page(pageId) ?: return this
    val on = page.artworkOn(panel).map { it.id }.toSet()
    val about = panel.bounds.centre
    return withPage(page.copy(objects = page.objects.map { if (it.id in on) Frames.turned(it, about, degrees) else it }))
}

/** The register marks of a kirigami sheet: a ring and a cross inside each corner of the page, so they print on the sheet's own paper. */
object SheetMarks {
    /** From the page's edges to a mark's middle. */
    val INSET = 12.mm
    val RING = 2.5.mm

    /** Half the length of the cross. */
    val REACH = 4.mm

    /** The middles of the marks of [document], none where it has none. */
    fun of(document: PrintDocument): List<Point> {
        if (document.kirigami?.registerMarks != true) return emptyList()
        val sheet = document.pages.first().size
        return listOf(INSET, sheet.height - INSET).flatMap { y -> listOf(Point(INSET, y), Point(sheet.width - INSET, y)) }
    }
}
