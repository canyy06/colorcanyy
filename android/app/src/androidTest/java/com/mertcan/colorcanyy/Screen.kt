package com.mertcan.colorcanyy

import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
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

        /** What TalkBack says a double tap does. */
        val clickLabel get() = info.actionList.firstOrNull { it.id == AccessibilityNodeInfo.ACTION_CLICK }?.label?.toString()

        /** The row or button a text belongs to. */
        fun control(): Node = generateSequence(info) { it.parent }.firstOrNull { it.isClickable || it.isCheckable || it.className == "android.widget.Button" }?.let(::Node) ?: this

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
