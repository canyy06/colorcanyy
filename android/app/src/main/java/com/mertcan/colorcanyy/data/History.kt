package com.mertcan.colorcanyy.data

import com.mertcan.colorcanyy.engine.EditorInterface
import org.json.JSONObject

/** The steps of a photo, oldest first, and which of them it is at: the later ones can be returned to until the next edit. */
data class History(val labels: List<String>, val current: Int?) {
    val canUndo get() = current != null && current > 0
    val canRedo get() = current != null && current < labels.lastIndex
}

/** Labels the engine gives itself. */
const val IMPORT_LABEL = "Import"
const val PASTE_LABEL = "Paste Settings"
const val RESET_ALL_LABEL = "Reset"
const val PICK_NEUTRAL_LABEL = "White Balance"
const val TREATMENT_LABEL = "Treatment"

private const val RESET_PREFIX = "reset "

/**
 * The label of an edit of [controls]. The engine's own ones are English names, which several adjustments share: with the ids
 * the app can name a step in the user's language.
 */
fun editLabel(controls: Set<String>, reset: Boolean = false) = (if (reset) RESET_PREFIX else "") + controls.joinToString(" ")

/** What [editLabel] was made of: the adjustments, and whether they were reset. */
fun readEditLabel(label: String): Pair<Set<String>, Boolean> = label.removePrefix(RESET_PREFIX).split(' ').toSet() to label.startsWith(RESET_PREFIX)

fun EditorInterface.history(photoId: ULong): History {
    val answer = JSONObject(execute(photoId, "history.list", "{}"))
    val labels = answer.getJSONArray("history")
    return History((0 until labels.length()).map(labels::getString), if (answer.isNull("cursor")) null else answer.getInt("cursor"))
}

/** One step back or forward in this photo's own history; nothing where there is none. The engine's edit.undo is for all photos at once. */
fun EditorInterface.undo(photoId: ULong) {
    execute(photoId, "history.previous", "{}")
}

fun EditorInterface.redo(photoId: ULong) {
    execute(photoId, "history.next", "{}")
}

/** Later steps stay until the next edit. */
fun EditorInterface.restoreStep(photoId: ULong, index: Int) {
    execute(photoId, "history.restore", JSONObject().put("index", index).toString())
}
