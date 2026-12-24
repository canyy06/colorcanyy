package com.mertcan.colorcanyy

import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.platform.app.InstrumentationRegistry

/** What a screen reader finds on the screen, and the presses it can make. */
object Screen {
    class Node(private val info: AccessibilityNodeInfo) {
        val texts = listOfNotNull(info.text?.toString(), info.contentDescription?.toString(), info.stateDescriptionOrNull())
        val enabled get() = info.isEnabled
        val checked get() = info.isChecked

        /** Announced by itself whenever it changes. */
        val live get() = info.liveRegion != 0
        val progress: Float? get() = info.rangeInfo?.current

        val bounds get() = Rect().also(info::getBoundsInScreen)

        fun setProgress(value: Float) = info.performAction(
            AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id,
            Bundle().apply { putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, value) },
        )

        /** Runs one of the actions TalkBack offers in its menu. */
        fun act(name: String) = info.performAction(checkNotNull(info.actionList.firstOrNull { it.label?.toString() == name }) { "no action $name" }.id)

        fun type(text: String) = info.performAction(
            AccessibilityNodeInfo.ACTION_SET_TEXT,
            Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) },
        )

        val editable get() = info.isEditable
        val selected get() = info.isSelected
        /** Asked again: Android's copy of the node can be from before the focus came. */
        val focused get() = info.refresh() && info.isFocused

        /** What TalkBack says a double tap does. */
        val clickLabel get() = info.actionList.firstOrNull { it.id == AccessibilityNodeInfo.ACTION_CLICK }?.label?.toString()

        /** The row or button a text belongs to. */
        fun control(): Node = generateSequence(info) { it.parent }.firstOrNull { it.isClickable || it.isCheckable || it.isSelected || it.className == "android.widget.Button" }?.let(::Node) ?: this

        fun click() = control().info.performAction(AccessibilityNodeInfo.ACTION_CLICK)

        private fun AccessibilityNodeInfo.stateDescriptionOrNull() =
            if (android.os.Build.VERSION.SDK_INT >= 30) stateDescription?.toString() else null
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
    private fun root(): AccessibilityNodeInfo? {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.rootInActiveWindow?.let { return it }
        automation.serviceInfo = automation.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        return automation.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }?.root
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

    fun tap(x: Int, y: Int) = Finger(x.toFloat(), y.toFloat()).lift()

    fun find(text: String): Node? = nodes().firstOrNull { node -> node.texts.any { it == text } }

    fun await(text: String): Node = awaitThat("\"$text\"") { find(text) }

    fun awaitGone(text: String, timeout: Long = 8000) {
        awaitThat("no \"$text\"", timeout) { if (find(text) == null) true else null }
    }

    fun <T : Any> awaitThat(what: String, timeout: Long = 8000, look: () -> T?): T {
        val end = SystemClock.uptimeMillis() + timeout
        while (true) {
            look()?.let { return it }
            check(SystemClock.uptimeMillis() < end) { "waited for $what, the screen has ${nodes().flatMap { it.texts }}" }
            SystemClock.sleep(50)
        }
    }
}
