package com.isycat.dittoprint.editor

import com.isycat.compose.ditto.Diagram
import com.isycat.dittoprint.model.KirigamiPreset

/** The drawings on the preset tiles, as the designs have them, in a box 96 by 72. */
internal object PresetDrawings {
    val page = Diagram {
        line("M31 6H65a3 3 0 0 1 3 3V63a3 3 0 0 1 -3 3H31a3 3 0 0 1 -3 -3V9a3 3 0 0 1 3 -3Z")
        part("M36 12H60a2 2 0 0 1 2 2V26a2 2 0 0 1 -2 2H36a2 2 0 0 1 -2 -2V14a2 2 0 0 1 2 -2Z")
        line("M34 38H62M34 46H62M34 54H52")
    }

    val booklet = Diagram {
        line("M48 16V62M48 16C40 10 26 10 14 13V59C26 56 40 56 48 62C56 56 70 56 82 59V13C70 10 56 10 48 16Z")
        part("M58 22H72a2 2 0 0 1 2 2V34a2 2 0 0 1 -2 2H58a2 2 0 0 1 -2 -2V24a2 2 0 0 1 2 -2Z")
        line("M22 24H38M22 32H38M22 40H34")
    }

    val leaflet = Diagram {
        line("M14 18L36 10V56L14 64ZM36 10L60 18V64L36 56")
        part("M60 18L82 10V56L60 64Z")
    }

    val custom = Diagram {
        part("M29 10H59a3 3 0 0 1 3 3V55a3 3 0 0 1 -3 3H29a3 3 0 0 1 -3 -3V13a3 3 0 0 1 3 -3Z", folds = true)
        line("M26 66H62M26 63V69M62 63V69M72 10V58M69 10H75M69 58H75")
    }

    val poster = Diagram {
        line("M27 4H69a3 3 0 0 1 3 3V65a3 3 0 0 1 -3 3H27a3 3 0 0 1 -3 -3V7a3 3 0 0 1 3 -3Z")
        line("M40 4V68M56 4V68M24 25H72M24 47H72", folds = true)
        part("M40 25H56V47H40Z")
    }

    val photos = Diagram {
        part("M26 6H44a2 2 0 0 1 2 2V21a2 2 0 0 1 -2 2H26a2 2 0 0 1 -2 -2V8a2 2 0 0 1 2 -2Z")
        line("M52 6H70a2 2 0 0 1 2 2V21a2 2 0 0 1 -2 2H52a2 2 0 0 1 -2 -2V8a2 2 0 0 1 2 -2ZM26 27H44a2 2 0 0 1 2 2V42a2 2 0 0 1 -2 2H26a2 2 0 0 1 -2 -2V29a2 2 0 0 1 2 -2ZM52 27H70a2 2 0 0 1 2 2V42a2 2 0 0 1 -2 2H52a2 2 0 0 1 -2 -2V29a2 2 0 0 1 2 -2ZM26 48H44a2 2 0 0 1 2 2V63a2 2 0 0 1 -2 2H26a2 2 0 0 1 -2 -2V50a2 2 0 0 1 2 -2ZM52 48H70a2 2 0 0 1 2 2V63a2 2 0 0 1 -2 2H52a2 2 0 0 1 -2 -2V50a2 2 0 0 1 2 -2Z")
    }

    val labels = Diagram {
        part("M20 8H33a2 2 0 0 1 2 2V14a2 2 0 0 1 -2 2H20a2 2 0 0 1 -2 -2V10a2 2 0 0 1 2 -2Z")
        line("M41 8H54a2 2 0 0 1 2 2V14a2 2 0 0 1 -2 2H41a2 2 0 0 1 -2 -2V10a2 2 0 0 1 2 -2ZM62 8H75a2 2 0 0 1 2 2V14a2 2 0 0 1 -2 2H62a2 2 0 0 1 -2 -2V10a2 2 0 0 1 2 -2ZM20 20H33a2 2 0 0 1 2 2V26a2 2 0 0 1 -2 2H20a2 2 0 0 1 -2 -2V22a2 2 0 0 1 2 -2ZM41 20H54a2 2 0 0 1 2 2V26a2 2 0 0 1 -2 2H41a2 2 0 0 1 -2 -2V22a2 2 0 0 1 2 -2ZM62 20H75a2 2 0 0 1 2 2V26a2 2 0 0 1 -2 2H62a2 2 0 0 1 -2 -2V22a2 2 0 0 1 2 -2ZM20 32H33a2 2 0 0 1 2 2V38a2 2 0 0 1 -2 2H20a2 2 0 0 1 -2 -2V34a2 2 0 0 1 2 -2ZM41 32H54a2 2 0 0 1 2 2V38a2 2 0 0 1 -2 2H41a2 2 0 0 1 -2 -2V34a2 2 0 0 1 2 -2ZM62 32H75a2 2 0 0 1 2 2V38a2 2 0 0 1 -2 2H62a2 2 0 0 1 -2 -2V34a2 2 0 0 1 2 -2ZM20 44H33a2 2 0 0 1 2 2V50a2 2 0 0 1 -2 2H20a2 2 0 0 1 -2 -2V46a2 2 0 0 1 2 -2ZM41 44H54a2 2 0 0 1 2 2V50a2 2 0 0 1 -2 2H41a2 2 0 0 1 -2 -2V46a2 2 0 0 1 2 -2ZM62 44H75a2 2 0 0 1 2 2V50a2 2 0 0 1 -2 2H62a2 2 0 0 1 -2 -2V46a2 2 0 0 1 2 -2ZM20 56H33a2 2 0 0 1 2 2V62a2 2 0 0 1 -2 2H20a2 2 0 0 1 -2 -2V58a2 2 0 0 1 2 -2ZM41 56H54a2 2 0 0 1 2 2V62a2 2 0 0 1 -2 2H41a2 2 0 0 1 -2 -2V58a2 2 0 0 1 2 -2ZM62 56H75a2 2 0 0 1 2 2V62a2 2 0 0 1 -2 2H62a2 2 0 0 1 -2 -2V58a2 2 0 0 1 2 -2Z")
    }

    val stickers = Diagram {
        part("M32 10a12 12 0 1 0 0 24a12 12 0 1 0 0 -24Z")
        line("M62 10H70a8 8 0 0 1 8 8V26a8 8 0 0 1 -8 8H62a8 8 0 0 1 -8 -8V18a8 8 0 0 1 8 -8ZM32 44L36 54L46 54L38 60L41 69L32 63L23 69L26 60L18 54L28 54ZM66 42a12 12 0 1 0 0 24a12 12 0 1 0 0 -24Z")
    }

    val cards = Diagram {
        line("M25 4H34a3 3 0 0 1 3 3V20a3 3 0 0 1 -3 3H25a3 3 0 0 1 -3 -3V7a3 3 0 0 1 3 -3ZM43 4H52a3 3 0 0 1 3 3V20a3 3 0 0 1 -3 3H43a3 3 0 0 1 -3 -3V7a3 3 0 0 1 3 -3ZM61 4H70a3 3 0 0 1 3 3V20a3 3 0 0 1 -3 3H61a3 3 0 0 1 -3 -3V7a3 3 0 0 1 3 -3ZM25 26H34a3 3 0 0 1 3 3V42a3 3 0 0 1 -3 3H25a3 3 0 0 1 -3 -3V29a3 3 0 0 1 3 -3Z")
        part("M43 26H52a3 3 0 0 1 3 3V42a3 3 0 0 1 -3 3H43a3 3 0 0 1 -3 -3V29a3 3 0 0 1 3 -3Z")
        line("M61 26H70a3 3 0 0 1 3 3V42a3 3 0 0 1 -3 3H61a3 3 0 0 1 -3 -3V29a3 3 0 0 1 3 -3ZM25 48H34a3 3 0 0 1 3 3V64a3 3 0 0 1 -3 3H25a3 3 0 0 1 -3 -3V51a3 3 0 0 1 3 -3ZM43 48H52a3 3 0 0 1 3 3V64a3 3 0 0 1 -3 3H43a3 3 0 0 1 -3 -3V51a3 3 0 0 1 3 -3ZM61 48H70a3 3 0 0 1 3 3V64a3 3 0 0 1 -3 3H61a3 3 0 0 1 -3 -3V51a3 3 0 0 1 3 -3Z")
    }

    val card = Diagram {
        line("M35 6H61a5 5 0 0 1 5 5V61a5 5 0 0 1 -5 5H35a5 5 0 0 1 -5 -5V11a5 5 0 0 1 5 -5ZM36 44H60M36 52H60M36 58H50")
        part("M38 12H58a2 2 0 0 1 2 2V34a2 2 0 0 1 -2 2H38a2 2 0 0 1 -2 -2V14a2 2 0 0 1 2 -2Z")
    }

    val tarot = Diagram {
        part("M31 4H43a3 3 0 0 1 3 3V31a3 3 0 0 1 -3 3H31a3 3 0 0 1 -3 -3V7a3 3 0 0 1 3 -3Z")
        line("M53 4H65a3 3 0 0 1 3 3V31a3 3 0 0 1 -3 3H53a3 3 0 0 1 -3 -3V7a3 3 0 0 1 3 -3ZM31 38H43a3 3 0 0 1 3 3V65a3 3 0 0 1 -3 3H31a3 3 0 0 1 -3 -3V41a3 3 0 0 1 3 -3ZM53 38H65a3 3 0 0 1 3 3V65a3 3 0 0 1 -3 3H53a3 3 0 0 1 -3 -3V41a3 3 0 0 1 3 -3Z")
    }

    val business = Diagram {
        line("M16 20H54a4 4 0 0 1 4 4V46a4 4 0 0 1 -4 4H16a4 4 0 0 1 -4 -4V24a4 4 0 0 1 4 -4Z")
        part("M40 28H78a4 4 0 0 1 4 4V54a4 4 0 0 1 -4 4H40a4 4 0 0 1 -4 -4V32a4 4 0 0 1 4 -4Z")
        line("M44 38H62M44 46H56")
    }

    val fromTable = Diagram {
        line("M11 14H49a3 3 0 0 1 3 3V55a3 3 0 0 1 -3 3H11a3 3 0 0 1 -3 -3V17a3 3 0 0 1 3 -3ZM8 25H52M8 36H52M8 47H52M23 14V58")
        accent("M58 36H64M62 33L65 36L62 39")
        part("M73 20H85a3 3 0 0 1 3 3V49a3 3 0 0 1 -3 3H73a3 3 0 0 1 -3 -3V23a3 3 0 0 1 3 -3Z")
    }

    val blankSheet = Diagram {
        line("M30 8H66V20H84V52H66V64H30V52H12V20H30Z")
        part("M30 20H66V52H30Z", folds = true)
    }

    /** Not on the designs: name badges, drawn as its neighbours are. */
    val badges = Diagram {
        line("M13 16H41a3 3 0 0 1 3 3V31a3 3 0 0 1 -3 3H13a3 3 0 0 1 -3 -3V19a3 3 0 0 1 3 -3Z")
        part("M55 16H83a3 3 0 0 1 3 3V31a3 3 0 0 1 -3 3H55a3 3 0 0 1 -3 -3V19a3 3 0 0 1 3 -3Z")
        line("M13 40H41a3 3 0 0 1 3 3V55a3 3 0 0 1 -3 3H13a3 3 0 0 1 -3 -3V43a3 3 0 0 1 3 -3ZM55 40H83a3 3 0 0 1 3 3V55a3 3 0 0 1 -3 3H55a3 3 0 0 1 -3 -3V43a3 3 0 0 1 3 -3Z")
        line("M58 22H72M58 28H66")
    }

    private val tuckBox = Diagram {
        line("M30 24L52 30V68L30 60ZM52 30L68 24V60L52 68M30 24L46 18L68 24L52 30Z")
        part("M52 30L68 24L72 8L56 12Z")
    }

    private val deckBox = Diagram {
        line("M28 34L50 40V68L28 61ZM50 40L68 34V61L50 68")
        part("M28 26L50 32V18L28 12ZM50 32L68 26V12L50 18ZM28 12L46 6L68 12L50 18Z")
    }

    private val tokenTray = Diagram {
        line("M16 34L46 46V60L16 47ZM46 46L80 34V47L46 60M16 34L50 23L80 34")
        part("M26 35L50 27L70 34L46 42Z")
    }

    private val cardDividers = Diagram {
        line("M23 24H57a3 3 0 0 1 3 3V65a3 3 0 0 1 -3 3H23a3 3 0 0 1 -3 -3V27a3 3 0 0 1 3 -3ZM20 24V18H34V24M28 20V10H42L42 16H68V60H60M44 16V6H58V16")
    }

    private val straightTuck = Diagram {
        line("M34 22L50 27V68L34 62ZM50 27L64 22V62L50 68M34 22L48 17L64 22L50 27")
        part("M34 22L48 17L46 5L32 9Z")
    }

    private val reverseTuck = Diagram {
        line("M34 18L50 23V60L34 54ZM50 23L64 18V54L50 60")
        part("M50 23L64 18L68 5L54 9Z")
        part("M34 54L50 60L46 70L30 64Z")
    }

    private val snapLock = Diagram {
        line("M26 14L70 14V44H26ZM26 44L34 62H46L48 54L50 62H62L70 44")
        accent("M34 62L30 44M62 62L66 44", folds = true)
    }

    private val crashLock = Diagram {
        line("M26 14L70 14V44H26ZM26 44L48 64L70 44")
        part("M37 54L48 44L59 54")
    }

    private val sleeve = Diagram {
        line("M22 22L48 30V62L22 54ZM48 30L76 22V54L48 62M22 22L50 14L76 22")
        part("M30 22L50 17L68 22L48 27Z")
    }

    private val hangingTab = Diagram {
        line("M35 26H61a3 3 0 0 1 3 3V65a3 3 0 0 1 -3 3H35a3 3 0 0 1 -3 -3V29a3 3 0 0 1 3 -3Z")
        part("M32 26V8H64V26")
        accent("M42 17H54")
    }

    private val mailer = Diagram {
        line("M18 42L46 52V66L18 56ZM46 52L78 42V55L46 66M18 42L48 33L78 42")
        part("M48 33L78 42L82 14L54 6Z")
    }

    private val slottedBox = Diagram {
        line("M24 32L48 40V66L24 57ZM48 40L72 32V57L48 66M24 32L48 25L72 32")
        part("M24 32L48 40L38 48L12 40Z")
        line("M72 32L48 40L60 48L84 39ZM24 32L34 18L58 12L48 25")
    }

    private val fullOverlap = Diagram {
        line("M22 30L48 38V66L22 57ZM48 38L74 30V57L48 66")
        part("M22 30L50 21L74 30L48 38Z")
    }

    private val lidAndBase = Diagram {
        line("M24 40L48 48V67L24 59ZM48 48L72 40V59L48 67")
        part("M20 24L48 33V45L20 36ZM48 33L76 24V36L48 45M20 24L48 15L76 24")
    }

    private val envelope = Diagram {
        line("M17 16H79a3 3 0 0 1 3 3V57a3 3 0 0 1 -3 3H17a3 3 0 0 1 -3 -3V19a3 3 0 0 1 3 -3Z")
        part("M14 18L48 42L82 18")
    }

    private val halfFold = Diagram {
        line("M48 12V60M48 12L22 18V66L48 60")
        part("M48 12L74 18V66L48 60Z")
    }

    private val letterFold = Diagram {
        line("M14 18L36 10V56L14 64ZM36 10L60 18V64L36 56")
        part("M60 18L82 10V56L60 64Z")
    }

    private val zFold = Diagram {
        line("M14 14L36 22V66L14 58ZM36 22L58 14V58L36 66")
        part("M58 14L80 22V66L58 58Z")
    }

    private val tentCard = Diagram {
        line("M20 60L34 18H76L62 60ZM76 18L86 54L62 60")
        accent("M34 48H56M38 38H60")
    }

    private val documentWallet = Diagram {
        line("M16 14L48 20L80 14V56L48 62L16 56ZM48 20V62")
        part("M16 40L48 46L80 40V56L48 62L16 56Z")
    }

    fun of(preset: KirigamiPreset): Diagram = when (preset) {
        KirigamiPreset.TUCK_BOX -> tuckBox
        KirigamiPreset.DECK_BOX -> deckBox
        KirigamiPreset.TOKEN_TRAY -> tokenTray
        KirigamiPreset.CARD_DIVIDERS -> cardDividers
        KirigamiPreset.STRAIGHT_TUCK -> straightTuck
        KirigamiPreset.REVERSE_TUCK -> reverseTuck
        KirigamiPreset.SNAP_LOCK -> snapLock
        KirigamiPreset.CRASH_LOCK -> crashLock
        KirigamiPreset.SLEEVE -> sleeve
        KirigamiPreset.HANGING_TAB -> hangingTab
        KirigamiPreset.MAILER -> mailer
        KirigamiPreset.SLOTTED_BOX -> slottedBox
        KirigamiPreset.FULL_OVERLAP -> fullOverlap
        KirigamiPreset.LID_AND_BASE -> lidAndBase
        KirigamiPreset.ENVELOPE -> envelope
        KirigamiPreset.HALF_FOLD -> halfFold
        KirigamiPreset.LETTER_FOLD -> letterFold
        KirigamiPreset.Z_FOLD -> zFold
        KirigamiPreset.TENT_CARD -> tentCard
        KirigamiPreset.DOCUMENT_WALLET -> documentWallet
    }
}
