package com.mertcan.colorcanyy

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.LocaleManager
import android.app.UiAutomation
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.LocaleList
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue

/** Which language Android has this app speak, a setting since Android 13. */
object Language {
    private val manager by lazy { InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(LocaleManager::class.java) }

    /** Before a test changed it. Most tests look for English words: on a phone in another language it has to be English already. */
    private val before by lazy { manager.applicationLocales }

    /** Null for what it was. */
    fun set(tag: String?) {
        if (Build.VERSION.SDK_INT >= 33) manager.applicationLocales = before.let { if (tag == null) it else LocaleList.forLanguageTags(tag) }
    }
}

/** One of Android's own settings, read before a test changes it: the phone gets back what it had, which can be no value at all. */
class Setting(private val table: String, private val name: String) {
    private val before = run("get $table $name")

    fun set(value: String) {
        run("put $table $name $value")
    }

    fun restore() {
        run(if (before == "null") "delete $table $name" else "put $table $name $before")
    }

    private fun run(command: String): String {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("settings $command")
        return ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }.decodeToString().trim()
    }
}

/** What a screen reader finds on the screen, and the presses it can make. */
object Screen {
    class Node(private val info: AccessibilityNodeInfo) {
        val texts = listOfNotNull(info.text?.toString(), info.contentDescription?.toString(), info.stateDescriptionOrNull())
        val state get() = info.refresh().let { info.stateDescriptionOrNull() }
        /** Asked again: Android's copy of the node can be from before it could be pressed. */
        val enabled get() = info.refresh() && info.isEnabled
        @Suppress("DEPRECATION") // the new one needs Android 16
        val checked get() = info.isChecked

        /** Announced by itself whenever it changes. */
        val live get() = info.liveRegion != 0
        val progress: Float? get() = info.rangeInfo?.current

        /** False for one that has left the screen since. */
        val there get() = info.refresh()

        /** Asked again, as Android's copy of the node can be from before a scroll. */
        val bounds get() = Rect().also {
            info.refresh()
            info.getBoundsInScreen(it)
        }

        fun setProgress(value: Float) = info.performAction(
            AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id,
            Bundle().apply { putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, value) },
        )

        fun perform(action: AccessibilityNodeInfo.AccessibilityAction) = action in info.actionList && info.performAction(action.id)

        /** Runs one of the actions TalkBack offers in its menu. Android's copy of the node can be without them for a moment. */
        fun act(name: String) = info.performAction(
            awaitThat("the action $name") {
                info.refresh()
                info.actionList.firstOrNull { it.label?.toString() == name }
            }.id,
        )

        fun type(text: String) = info.performAction(
            AccessibilityNodeInfo.ACTION_SET_TEXT,
            Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) },
        )

        val editable get() = info.isEditable
        val checkable get() = info.isCheckable
        val scrollable get() = info.isScrollable
        val selected get() = info.isSelected
        /** Asked again: Android's copy of the node can be from before the focus came. */
        val focused get() = info.refresh() && info.isFocused

        /** What TalkBack says a double tap does. */
        val clickLabel get() = info.actionList.firstOrNull { it.id == AccessibilityNodeInfo.ACTION_CLICK }?.label?.toString()

        /** The row or button a text belongs to. */
        fun control(): Node = generateSequence(info) { it.parent }.firstOrNull { it.isClickable || it.isCheckable || it.isSelected || it.className == "android.widget.Button" }?.let(::Node) ?: this

        /** Scrolls as little as shows all of it. */
        fun show() = info.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)

        fun click() = control().info.performAction(AccessibilityNodeInfo.ACTION_CLICK)

        /** Before Android 11 it is where only screen readers that know of it look, as TalkBack does. */
        private fun AccessibilityNodeInfo.stateDescriptionOrNull() = AccessibilityNodeInfoCompat.wrap(this).stateDescription?.toString()
    }

    fun nodes(): List<Node> {
        val found = mutableListOf<Node>()
        fun visit(info: AccessibilityNodeInfo?) {
            if (info == null) return
            found += Node(info)
            repeat(info.childCount) { visit(info.getChild(it)) }
        }
        visit(root())
        return found
    }

    /** Android 9 can lose track of the active window when a dialog closes: then the app's topmost one. */
    private fun root() = InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow ?: topWindow()?.root

    private fun topWindow() = window(AccessibilityWindowInfo.TYPE_APPLICATION)

    private fun window(type: Int): AccessibilityWindowInfo? {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.serviceInfo = automation.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        return automation.windows.firstOrNull { it.type == type }
    }

    /** Holds the phone on its side for [block], with the keyboard on the screen even where a real one is connected, as on an emulator. */
    fun turned(block: () -> Unit) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val keyboard = Setting("secure", "show_ime_with_hard_keyboard")
        keyboard.set("1")
        automation.setRotation(UiAutomation.ROTATION_FREEZE_90)
        try {
            block()
        } finally {
            automation.setRotation(UiAutomation.ROTATION_UNFREEZE)
            keyboard.restore()
        }
    }

    /** Goes to the first field to type in; its line of text must be above the keyboard then. */
    fun assertSeenWhileTyped() {
        // not by a tap: only its edge may have been scrolled to
        awaitThat("a field to type in") { nodes().firstOrNull { it.editable && it.perform(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK) } }
        // the first time an emulator needs long for it
        awaitThat("the keyboard", 20_000) { window(AccessibilityWindowInfo.TYPE_INPUT_METHOD) }
        awaitStill()
        val keyboard = Rect().also { checkNotNull(window(AccessibilityWindowInfo.TYPE_INPUT_METHOD)).getBoundsInScreen(it) }
        val line = 24 * InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
        val field = nodes().firstOrNull { it.editable }?.bounds
        assertTrue("$field is not above the keyboard at $keyboard", field != null && field.height() >= line && field.bottom <= keyboard.top)
    }

    /** A finger on the screen; the touches go the way real ones do. */
    class Finger(private var x: Float, private var y: Float) {
        private val downTime = SystemClock.uptimeMillis()

        init {
            send(MotionEvent.ACTION_DOWN)
        }

        fun move(dx: Float, dy: Float = 0f, steps: Int = 10) = repeat(steps) {
            x += dx / steps
            y += dy / steps
            SystemClock.sleep(8)
            send(MotionEvent.ACTION_MOVE)
        }

        fun lift() = send(MotionEvent.ACTION_UP)

        /** For a finger whose window is gone: the touch may arrive nowhere. */
        fun letGo() {
            try {
                lift()
            } catch (_: IllegalStateException) {
            }
        }

        private fun send(action: Int) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            check(InstrumentationRegistry.getInstrumentation().uiAutomation.injectInputEvent(event, true)) { "the touch did not arrive" }
            event.recycle()
        }
    }

    /** Two fingers that are down at the same time, each at x to y. */
    /** The first one moves by [nudge] before the second one comes, as it does when they do not land together. */
    class TwoFingers(first: Pair<Float, Float>, second: Pair<Float, Float>, nudge: Float = 0f) {
        private val downTime = SystemClock.uptimeMillis()
        private val x = floatArrayOf(first.first, second.first)
        private val y = floatArrayOf(first.second, second.second)

        init {
            send(MotionEvent.ACTION_DOWN, 0)
            if (nudge != 0f) repeat(10) {
                y[0] += nudge / 10
                SystemClock.sleep(8)
                send(MotionEvent.ACTION_MOVE, 0)
            }
            send(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 0, 1)
        }

        fun move(first: Float, second: Float) = repeat(10) {
            x[0] += first / 10
            x[1] += second / 10
            SystemClock.sleep(8)
            send(MotionEvent.ACTION_MOVE, 0, 1)
        }

        fun liftFirst() = send(MotionEvent.ACTION_POINTER_UP, 0, 1)

        fun moveSecond(dx: Float) {
            x[1] += dx
            send(MotionEvent.ACTION_MOVE, 1)
        }

        fun liftSecond() = send(MotionEvent.ACTION_UP, 1)

        private fun send(action: Int, vararg fingers: Int) {
            val properties = Array(fingers.size) { MotionEvent.PointerProperties().apply { id = fingers[it]; toolType = MotionEvent.TOOL_TYPE_FINGER } }
            val places = Array(fingers.size) {
                MotionEvent.PointerCoords().apply { x = this@TwoFingers.x[fingers[it]]; y = this@TwoFingers.y[fingers[it]]; pressure = 1f; size = 1f }
            }
            val event = MotionEvent.obtain(
                downTime, SystemClock.uptimeMillis(), action, fingers.size, properties, places, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
            )
            check(InstrumentationRegistry.getInstrumentation().uiAutomation.injectInputEvent(event, true)) { "the touch did not arrive" }
            event.recycle()
        }
    }

    /**
     * Two quick taps on it while the app is busy: it gets both before it can draw what the first one did. Not a double tap for the
     * app, only an impatient finger.
     */
    fun tapTwice(node: Node) {
        val at = awaitThat("where to tap") { node.bounds.takeIf { it.width() > 0 && it.height() > 0 } }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val busy = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post { busy.await(2, TimeUnit.SECONDS) }
        repeat(2) {
            val downTime = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, at.exactCenterX(), at.exactCenterY(), 0)
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                // nobody waits for the app here: it is busy
                check(instrumentation.uiAutomation.injectInputEvent(event, false)) { "the touch did not arrive" }
                event.recycle()
                SystemClock.sleep(40)
            }
        }
        busy.countDown()
        instrumentation.waitForIdleSync()
    }

    fun tap(x: Int, y: Int) = Finger(x.toFloat(), y.toFloat()).lift()

    /** A row, by a page. */
    fun scrollOn() = nodes().any { it.perform(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT) }.also { awaitStill() }

    /** A row, to its beginning. */
    fun scrollBack() = nodes().any { it.perform(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT) }

    /** Moves the list that scrolls up and down by a page; false at its end. */
    fun scroll(forward: Boolean): Boolean {
        val action = if (forward) AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN else AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP
        return nodes().any { it.perform(action) }
    }

    /** What scrolled by itself can still be missing from Android's copy of the screen. */
    fun lookAgain() {
        if (android.os.Build.VERSION.SDK_INT >= 34) InstrumentationRegistry.getInstrumentation().uiAutomation.clearCache()
    }

    fun find(text: String): Node? = nodes().firstOrNull { node -> node.texts.any { it == text } }

    /** What is only just opening can miss a touch or a press, and the picture shown while the app starts can take it. */
    fun awaitStill() = awaitThat("a still screen") {
        fun places() = nodes().map { it.bounds }
        val before = places()
        SystemClock.sleep(100)
        // Android 9 can have an empty list of windows for a while: then what it finds on the screen is all there is to go by
        true.takeIf { topWindow()?.isFocused != false && before.isNotEmpty() && places() == before }
    }

    fun back(): Boolean {
        awaitStill()
        return InstrumentationRegistry.getInstrumentation().uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
    }

    fun await(text: String): Node = awaitThat("\"$text\"") { find(text) }

    /** Again when what was found is gone before the click gets there, as it can be while the screen changes. */
    fun click(text: String) = awaitThat("\"$text\" to click") { find(text)?.click()?.takeIf { it } ?: null.also { lookAgain() } }

    fun awaitGone(text: String, timeout: Long = 8000) {
        awaitThat("no \"$text\"", timeout) { if (find(text) == null) true else null }
    }

    fun <T : Any> awaitThat(what: String, timeout: Long = 8000, look: () -> T?): T {
        val end = SystemClock.uptimeMillis() + timeout
        var again = end - timeout / 2
        while (true) {
            look()?.let { return it }
            check(SystemClock.uptimeMillis() < end) { "waited for $what, the screen has ${nodes().flatMap { it.texts }}" }
            // Android can go on showing a menu that is closed
            if (SystemClock.uptimeMillis() > again) lookAgain().also { again = end }
            SystemClock.sleep(50)
        }
    }
}
