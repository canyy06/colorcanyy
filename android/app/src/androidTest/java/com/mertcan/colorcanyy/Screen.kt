package com.mertcan.colorcanyy

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry

/** What a screen reader finds on the screen, and the presses it can make. */
object Screen {
    class Node(private val info: AccessibilityNodeInfo) {
        val texts = listOfNotNull(info.text?.toString(), info.contentDescription?.toString(), info.stateDescriptionOrNull())
        val enabled get() = info.isEnabled
        val checked get() = info.isChecked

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
        visit(InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow)
        return found
    }

    fun find(text: String): Node? = nodes().firstOrNull { node -> node.texts.any { it == text } }

    fun await(text: String): Node = awaitThat("\"$text\"") { find(text) }

    fun awaitGone(text: String) {
        awaitThat("no \"$text\"") { if (find(text) == null) true else null }
    }

    fun <T : Any> awaitThat(what: String, look: () -> T?): T {
        val end = SystemClock.uptimeMillis() + 8000
        while (true) {
            look()?.let { return it }
            check(SystemClock.uptimeMillis() < end) { "waited for $what, the screen has ${nodes().flatMap { it.texts }}" }
            SystemClock.sleep(50)
        }
    }
}
