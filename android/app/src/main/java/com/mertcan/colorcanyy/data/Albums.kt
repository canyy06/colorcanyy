package com.mertcan.colorcanyy.data

import com.mertcan.colorcanyy.engine.AlbumInfo
import com.mertcan.colorcanyy.engine.EditorInterface
import java.text.Collator
import java.util.Locale
import org.json.JSONObject

/** Returns its id. The [name] is one that [typedName] gives, here and below. */
fun EditorInterface.createAlbum(name: String): ULong =
    JSONObject(execute(null, "album.create", JSONObject().put("name", name).toString())).getLong("id").toULong()

/** Returns how many were not in the album yet. */
fun EditorInterface.addToAlbum(album: ULong, photoIds: List<ULong>): Int =
    JSONObject(execute(null, "album.addPhotos", JSONObject().put("id", album.toLong()).put("ids", photoIds.json()).toString())).getInt("added")

/** The photos stay in the library, with their edits. */
fun EditorInterface.removeFromAlbum(album: ULong, photoIds: List<ULong>) {
    execute(null, "album.removePhotos", JSONObject().put("id", album.toLong()).put("ids", photoIds.json()).toString())
}

fun EditorInterface.renameAlbum(album: ULong, name: String) {
    execute(null, "album.rename", JSONObject().put("id", album.toLong()).put("name", name).toString())
}

/** Its photos stay in the library. */
fun EditorInterface.deleteAlbum(album: ULong) {
    execute(null, "album.delete", JSONObject().put("id", album.toLong()).toString())
}

/** By name, as [locale] orders letters: the engine puts Ç after Z. Albums of the same name are in the order they were made. */
fun List<AlbumInfo>.sortedFor(locale: Locale): List<AlbumInfo> =
    sortedWith(compareBy<AlbumInfo, String>(Collator.getInstance(locale)) { it.name }.thenBy { it.id })
