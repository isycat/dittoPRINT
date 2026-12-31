package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.platform.FrameRecomposer
import androidx.compose.ui.platform.PlatformContext
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.scene.CanvasLayersComposeScene
import androidx.compose.ui.scene.ComposeScenePointer
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import com.isycat.compose.ditto.DittoTheme
import com.isycat.compose.ditto.Scheme
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.jetbrains.skia.Surface
import kotlin.coroutines.CoroutineContext

/** One screen of the editor, pressed and dragged with a pointer as a person does, and read by what it says of its parts. */
@OptIn(InternalComposeUiApi::class)
internal class Driven(private val width: Int = 1400, private val height: Int = 900, content: @Composable (CoroutineScope) -> Unit) {
    private val owners = linkedSetOf<SemanticsOwner>()
    private val surface = Surface.makeRasterN32Premul(width, height)
    private var time = 1000L

    private val later = Later()
    private val clock = FrameRecomposer(later) {}

    /** What the screen starts runs between frames, as on a program's own thread. */
    val scope = CoroutineScope(later + SupervisorJob())
    private val scene = CanvasLayersComposeScene(
        clock, density = Density(1f), size = IntSize(width, height),
        platformContext = object : PlatformContext by PlatformContext.Empty() {
            override val semanticsOwnerListener = object : PlatformContext.SemanticsOwnerListener {
                override fun onSemanticsOwnerAppended(semanticsOwner: SemanticsOwner) { owners += semanticsOwner }
                override fun onSemanticsOwnerRemoved(semanticsOwner: SemanticsOwner) { owners -= semanticsOwner }
                override fun onSemanticsChange(semanticsOwner: SemanticsOwner) {}
                override fun onLayoutChange(semanticsOwner: SemanticsOwner, semanticsNodeId: Int) {}
            }
        },
    )

    init {
        scene.setContent { DittoTheme(Scheme.Dark, touch = false) {
            // The host's window has the keyboard whenever nothing in it does.
            val window = remember { FocusRequester() }
            var within by remember { mutableStateOf(false) }
            Box(Modifier.fillMaxSize().onFocusChanged { within = it.hasFocus }.focusRequester(window).focusTarget()) { content(scope) }
            LaunchedEffect(within) { if (!within) window.requestFocus() }
        } }
        frames(20)
    }

    fun frames(count: Int = 4) = repeat(count) {
        later.run()
        time += 16
        clock.performFrame(time * 1_000_000)
        scene.measureAndLayout()
    }

    fun png(): ByteArray {
        frames(1)
        scene.draw(surface.canvas.asComposeCanvas())
        return org.jetbrains.skia.Image.makeFromBitmap(org.jetbrains.skia.Bitmap().also { it.allocN32Pixels(width, height); surface.readPixels(it, 0, 0) }).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes
    }

    fun close() {
        scope.cancel()
        scene.close()
        clock.close()
    }

    private fun send(type: PointerEventType, at: Offset, button: PointerButton? = null, down: Boolean = false, fine: Boolean = false) {
        scene.sendPointerEvent(
            type, at, timeMillis = time, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = down), button = button,
            keyboardModifiers = PointerKeyboardModifiers(isShiftPressed = fine),
        )
        frames(1)
    }

    fun point(at: Offset) = send(PointerEventType.Move, at)

    /** Turns the wheel by [notches], down and to the right positive. */
    fun wheel(at: Offset, notches: Offset, ctrl: Boolean = false, shift: Boolean = false) {
        point(at)
        scene.sendPointerEvent(
            PointerEventType.Scroll, at, scrollDelta = notches, timeMillis = time, type = PointerType.Mouse,
            keyboardModifiers = PointerKeyboardModifiers(isCtrlPressed = ctrl, isShiftPressed = shift),
        )
        frames(1)
    }

    /** Drags from [from] by [by] in steps; [before] runs while the button is still down. */
    fun drag(from: Offset, by: Offset, fine: Boolean = false, before: () -> Unit = {}) {
        // Long enough after what came before not to be a double press with it.
        time += 1000
        point(from)
        send(PointerEventType.Press, from, PointerButton.Primary, true)
        for (step in 1..8) send(PointerEventType.Move, from + by * (step / 8f), down = true, fine = fine)
        before()
        send(PointerEventType.Release, from + by, PointerButton.Primary)
        frames()
    }

    /** Presses at [from] and keeps the button down: [carry] moves on from there and [letGo] ends it. */
    fun hold(from: Offset) {
        time += 1000
        point(from)
        send(PointerEventType.Press, from, PointerButton.Primary, true)
    }

    fun carry(from: Offset, to: Offset) {
        for (step in 1..8) send(PointerEventType.Move, from + (to - from) * (step / 8f), down = true)
        frames()
    }

    fun letGo(at: Offset) {
        send(PointerEventType.Release, at, PointerButton.Primary)
        frames()
    }

    private var down = emptyList<Offset>()

    /** The fingers are now at the places [now], in the order they came down: one more than before presses, one fewer lets go. */
    fun fingers(now: List<Offset>) {
        val type = if (now.size > down.size) PointerEventType.Press else if (now.size < down.size) PointerEventType.Release else PointerEventType.Move
        val all = now + down.drop(now.size)
        scene.sendPointerEvent(type, all.mapIndexed { index, at -> ComposeScenePointer(PointerId(index + 1L), at, index < now.size, PointerType.Touch) }, timeMillis = time)
        down = now
        frames(1)
    }

    /** Two fingers beside [at], [from] pixels from it, go to [to] pixels from it. */
    fun pinch(at: Offset, from: Float, to: Float) {
        time += 1000
        fun away(by: Float) = listOf(at - Offset(by, 0f), at + Offset(by, 0f))
        fingers(away(from).take(1))
        fingers(away(from))
        for (step in 1..8) fingers(away(from + (to - from) * step / 8))
        fingers(away(to).take(1))
        fingers(emptyList())
        frames()
    }

    /** Goes on for [milliseconds] of the clock on the wall, which is what waiting code goes by. */
    suspend fun rest(milliseconds: Int) = repeat(milliseconds / 10) {
        frames(1)
        kotlinx.coroutines.delay(10)
    }

    fun click(at: Offset, twice: Boolean = false) {
        drag(at, Offset.Zero)
        if (twice) {
            send(PointerEventType.Press, at, PointerButton.Primary, true)
            send(PointerEventType.Release, at, PointerButton.Primary)
            frames()
        }
    }

    fun key(key: Key) {
        for (type in listOf(KeyEventType.KeyDown, KeyEventType.KeyUp)) scene.sendKeyEvent(KeyEvent(key, type))
        frames()
    }

    /** Presses the field at [at], writes [text] in it and keeps it. False where the field takes no typing. */
    fun type(at: Offset, text: String): Boolean {
        click(at)
        val field = nodes.firstOrNull { it.config.getOrNull(SemanticsActions.SetText) != null && at in it.boundsInRoot } ?: return false
        field.config[SemanticsActions.SetText].action?.invoke(AnnotatedString(text))
        frames()
        key(Key.Enter)
        return true
    }

    val nodes: List<SemanticsNode> get() = owners.toList().flatMap { all(it.unmergedRootSemanticsNode) }

    private fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)

    /** The number fields that show, by their names, with the number and the text of each. */
    val numbers: List<Shown> get() = nodes.mapNotNull { node ->
        val name = node.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() ?: return@mapNotNull null
        val text = (node.config.getOrNull(SemanticsProperties.EditableText)?.text ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }).orEmpty()
        val number = NUMBER.find(text)?.value?.replace('−', '-')?.toDoubleOrNull()
        if (number == null || node.config.getOrNull(SemanticsProperties.Focused) == null) null else Shown(name, number, text, node.boundsInRoot, node)
    }

    class Shown(val name: String, val number: Double, val text: String, val box: Rect, val node: SemanticsNode)

    private class Later : CoroutineDispatcher() {
        private val waiting = ArrayDeque<Runnable>()

        override fun dispatch(context: CoroutineContext, block: Runnable) { waiting += block }

        fun run() { while (waiting.isNotEmpty()) waiting.removeFirst().run() }
    }

    private companion object {
        init {
            registerSkikoComposeImplementation()
        }

        val NUMBER = Regex("""^[−-]?\d+(\.\d+)?""")
    }
}
