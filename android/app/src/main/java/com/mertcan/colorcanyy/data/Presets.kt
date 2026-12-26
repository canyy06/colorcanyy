package com.mertcan.colorcanyy.data

import com.mertcan.colorcanyy.engine.EditorInterface
import com.mertcan.colorcanyy.engine.PresetInfo
import org.json.JSONArray
import org.json.JSONObject

/** How much of the applied preset the photo has, in percent; not an adjustment of the engine. The range is that of its applyPreset. */
const val PRESET_AMOUNT = "preset.amount"
val PresetAmountSpec = ControlSpec(PRESET_AMOUNT, min = 0.0, max = 200.0, default = 100.0, step = 1.0, decimals = 0)

/** The engine's names for the groups of the app's own presets, in the order they are shown in. */
val BuiltInGroups = listOf("B&W", "Color", "Digital", "Film", "Food", "Landscape", "Portrait", "Seasons", "Style", "Urban", "Vintage")

/** Where the engine puts what the user saves without a group, and what comes from a file that names none. */
const val USER_GROUP = "User Presets"
const val IMPORTED_GROUP = "Imported Presets"

/** The favorites of all groups: no group of the engine has an empty name. */
const val FAVORITES_GROUP = ""

/** The presets as they are shown: the favorites and the user's own first, also while there are none, and the groups from files last. */
fun List<PresetInfo>.inGroups(): Map<String, List<PresetInfo>> {
    val groups = groupBy { it.group }
    val first = listOf(USER_GROUP) + BuiltInGroups.filter { it in groups }
    return mapOf(FAVORITES_GROUP to filter { it.favorite }) + (first + (groups.keys - first.toSet())).associateWith { groups[it].orEmpty() }
}

/** Parts of a look that the app has no tool for: another preset can have brought them, and the new one is to look the same. */
private val PartsWithoutTool = listOf("profile", "channelMixer", "calibration")

/** Keeps the [parts] of the photo's settings as a preset and returns its id. The [name] and the [group] are ones that [typedName] gives. */
fun EditorInterface.createPreset(photoId: ULong, name: String, group: String, parts: List<String>): String {
    val settings = JSONObject().put("name", name).put("group", group).put("groups", JSONArray(parts + PartsWithoutTool))
    return JSONObject(execute(photoId, "preset.create", settings.toString())).getString("id")
}

fun EditorInterface.renamePreset(id: String, name: String) {
    execute(null, "preset.rename", JSONObject().put("id", id).put("name", name).toString())
}

/** Photos that have it stay as they are. */
fun EditorInterface.deletePreset(id: String) {
    execute(null, "preset.delete", JSONObject().put("id", id).toString())
}

fun EditorInterface.setPresetFavorite(id: String, favorite: Boolean) {
    execute(null, "preset.favorite", JSONObject().put("id", id).put("favorite", favorite).toString())
}

private val PresetLabel = Regex("""Preset: (.*) (\d+)%""", RegexOption.DOT_MATCHES_ALL)

/** The name and the amount in the label of a step that applied a preset. */
fun readPresetLabel(label: String): Pair<String, Int>? =
    PresetLabel.matchEntire(label)?.destructured?.let { (name, amount) -> amount.toIntOrNull()?.let { name to it } }
