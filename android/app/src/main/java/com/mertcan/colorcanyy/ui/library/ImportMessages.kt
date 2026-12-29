package com.mertcan.colorcanyy.ui.library

import android.content.res.Resources
import androidx.annotation.StringRes
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.FailureReason
import com.mertcan.colorcanyy.data.ImportSummary

/** What became of the picked photos: one sentence, and another when some of them came without a part of their edits. */
fun ImportSummary.sentence(resources: Resources): String {
    fun count(id: Int, n: Int) = resources.getQuantityString(id, n, n)

    if (added == 0 && failures.isEmpty()) return count(if (inAlbum) R.plurals.import_all_already_in_album else R.plurals.import_all_already_there, alreadyThere)
    val parts = listOfNotNull(
        if (added > 0) count(R.plurals.import_added, added) else resources.getString(R.string.import_none_added),
        if (alreadyThere > 0) count(if (inAlbum) R.plurals.import_already_in_album else R.plurals.import_already_there, alreadyThere) else null,
        if (failures.isNotEmpty()) count(R.plurals.import_failed, failures.size) else null,
    )
    return listOfNotNull(
        resources.getString(R.string.import_sentence, parts.joinToString(resources.getString(R.string.import_part_separator))),
        if (withoutMarks.isNotEmpty()) count(R.plurals.import_without_marks, withoutMarks.size) else null,
    ).joinToString(" ")
}

/** Each photo that is to be named, and what is to be told about it. With only one added there is no question which it was. */
fun ImportSummary.details(resources: Resources) = failures.map { it.fileName to resources.getString(it.reason.message) } +
    if (added > 1 || failures.isNotEmpty()) withoutMarks.map { it to resources.getString(R.string.import_without_marks_detail) } else emptyList()

/** Nothing is wrong with the photo: adding it again may work. */
val FailureReason.passes get() = this == FailureReason.SourceUnavailable || this == FailureReason.Other

@get:StringRes
val FailureReason.message: Int
    get() = when (this) {
        FailureReason.Unsupported -> R.string.error_unsupported
        FailureReason.Heic -> R.string.error_heic
        FailureReason.TooLarge -> R.string.error_too_large
        FailureReason.Corrupt -> R.string.error_corrupt
        FailureReason.OutOfMemory -> R.string.error_out_of_memory
        FailureReason.StorageFull -> R.string.error_import_storage_full
        FailureReason.SourceUnavailable -> R.string.error_source_unavailable
        FailureReason.Other -> R.string.error_generic
    }
