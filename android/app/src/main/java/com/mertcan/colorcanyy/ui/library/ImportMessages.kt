package com.mertcan.colorcanyy.ui.library

import android.content.res.Resources
import androidx.annotation.StringRes
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.FailureReason
import com.mertcan.colorcanyy.data.ImportSummary

/** One sentence for what became of the picked photos. */
fun ImportSummary.sentence(resources: Resources): String {
    fun count(id: Int, n: Int) = resources.getQuantityString(id, n, n)

    if (added == 0 && failures.isEmpty()) return count(R.plurals.import_all_already_there, alreadyThere)
    val parts = listOfNotNull(
        if (added > 0) count(R.plurals.import_added, added) else resources.getString(R.string.import_none_added),
        if (alreadyThere > 0) count(R.plurals.import_already_there, alreadyThere) else null,
        if (failures.isNotEmpty()) count(R.plurals.import_failed, failures.size) else null,
    )
    return resources.getString(R.string.import_sentence, parts.joinToString(resources.getString(R.string.import_part_separator)))
}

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
