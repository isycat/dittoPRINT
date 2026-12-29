package com.isycat.dittoprint.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EditingTest {
    private val frame = Rect(10.mm, 20.mm, 40.mm, 20.mm)

    private fun assertNear(expected: Point, actual: Point) {
        assertEquals(expected.x.mm, actual.x.mm, 1e-9)
        assertEquals(expected.y.mm, actual.y.mm, 1e-9)
    }

    @Test
    fun aQuarterTurnPutsTheTopLeftGripAtTheTopRight() {
        assertNear(Point(40.mm, 10.mm), Frames.place(frame, 90.0, Grip.TOP_LEFT))
        assertEquals(Rect(20.mm, 10.mm, 20.mm, 40.mm).centre, Frames.bounds(frame, 90.0).centre)
        assertEquals(20.0, Frames.bounds(frame, 90.0).width.mm, 1e-9)
    }

    @Test
    fun hitFollowsTheRotationAndTheShape() {
        val box = Shape("s", "Box", "color", frame, rotation = 90.0)
        assertTrue(Frames.hit(box, Point(30.mm, 12.mm), 1.mm))
        assertFalse(Frames.hit(box, Point(12.mm, 30.mm), 1.mm))
        val ellipse = Shape("e", "Ellipse", "color", frame, kind = ShapeKind.ELLIPSE)
        assertFalse(Frames.hit(ellipse, Point(11.mm, 21.mm), 1.mm))
        assertTrue(Frames.hit(ellipse, Point(30.mm, 30.mm), 1.mm))
        val line = PathLine("l", "Line", "cut", Rect(0.mm, 0.mm, 100.mm, 0.mm), points = listOf(UnitPoint(0.0, 0.0), UnitPoint(1.0, 0.0)))
        assertTrue(Frames.hit(line, Point(50.mm, 0.8.mm), 1.mm))
        assertFalse(Frames.hit(line, Point(50.mm, 3.mm), 1.mm))
    }

    @Test
    fun sizingKeepsTheOppositeSide() {
        assertEquals(Rect(10.mm, 20.mm, 50.mm, 30.mm), Frames.resized(frame, 0.0, Grip.BOTTOM_RIGHT, Point(60.mm, 50.mm)))
        assertEquals(Rect(5.mm, 20.mm, 45.mm, 20.mm), Frames.resized(frame, 0.0, Grip.LEFT, Point(5.mm, 99.mm)))
        assertEquals(Rect(10.mm, 20.mm, 80.mm, 40.mm), Frames.resized(frame, 0.0, Grip.BOTTOM_RIGHT, Point(90.mm, 30.mm), keepShape = true))
        // A side cannot be dragged through the one opposite.
        assertEquals(0.5, Frames.resized(frame, 0.0, Grip.RIGHT, Point(0.mm, 0.mm)).width.mm, 1e-9)
    }

    @Test
    fun sizingATurnedFrameKeepsTheOppositeCornerOnThePage() {
        val held = Frames.place(frame, 30.0, Grip.TOP_LEFT)
        val sized = Frames.resized(frame, 30.0, Grip.BOTTOM_RIGHT, Point(70.mm, 70.mm))
        assertNear(held, Frames.place(sized, 30.0, Grip.TOP_LEFT))
        assertNear(Point(70.mm, 70.mm), Frames.place(sized, 30.0, Grip.BOTTOM_RIGHT))
    }

    @Test
    fun aMoveSnapsToMarginsAndObjects() {
        val other = Shape("o", "Other", "color", Rect(100.mm, 100.mm, 20.mm, 20.mm))
        val page = Page("page-1", objects = listOf(other, Shape("m", "Moved", "color", frame)))
        val lines = SnapLines.of(page, setOf("m"))
        // 4.2 right brings the left edge to 14.2, within reach of the 15 mm margin.
        val toMargin = lines.move(frame, 4.2.mm, 0.mm, 1.mm)
        assertEquals(5.0, toMargin.dx.mm, 1e-9)
        assertEquals(15.0, toMargin.upright!!.mm, 1e-9)
        // The right edge comes onto the other object's left edge.
        val toObject = lines.move(frame, 50.6.mm, 0.mm, 1.mm)
        assertEquals(50.0, toObject.dx.mm, 1e-9)
        assertEquals(null, lines.move(frame, 22.mm, 0.mm, 1.mm).upright)
        val off = SnapLines.of(page.copy(guides = Guides(snapToGuides = false, snapToObjects = false)), setOf("m"))
        assertEquals(4.2, off.move(frame, 4.2.mm, 0.mm, 1.mm).dx.mm, 1e-9)
    }

    @Test
    fun anglesCountClockwiseFromUp() {
        assertEquals(0.0, Frames.angle(Point(0.mm, 0.mm), Point(0.mm, (-5).mm)), 1e-9)
        assertEquals(90.0, Frames.angle(Point(0.mm, 0.mm), Point(5.mm, 0.mm)), 1e-9)
    }

    @Test
    fun aLayerGoesWithWhatIsOnIt() {
        val blank = PrintDocument.blankPage()
        val color = blank.layerFor(LayerRole.COLOR)!!
        val white = blank.layerFor(LayerRole.WHITE)!!
        val frame = Rect(1.mm, 1.mm, 5.mm, 5.mm)
        val page = blank.pages.first()
        val document = blank.withPage(page.copy(objects = listOf(Shape("a", "A", white.id, frame), Shape("b", "B", color.id, frame), Shape("c", "C", color.id, frame)), groups = listOf(setOf("a", "b", "c"))))
        assertEquals(null, document.keepsLayer(white.id))
        val without = document.removingLayer(white.id)
        assertEquals(listOf("b", "c"), without.pages.first().objects.map { it.id })
        assertEquals(listOf(setOf("b", "c")), without.pages.first().groups)
        assertTrue(without.keepsLayer(color.id) != null, "the last layer to draw on can be deleted")
        val box = PrintDocument.kirigami(Kirigami(KirigamiPreset.TUCK_BOX))
        for (layer in box.layers.filter { it.role.line }) assertTrue(box.keepsLayer(layer.id) != null, "${layer.name} can be deleted from under the pattern")
        val sheet = PrintDocument.sheet().let { it.copy(items = listOf(GridItem("i", "Ember", images = listOf(LayerImage(it.layerFor(LayerRole.COLOR)!!.id, "e.png", 1, 1))))) }
        assertTrue(sheet.keepsLayer(sheet.layerFor(LayerRole.COLOR)!!.id) != null)
    }
}
