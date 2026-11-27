/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.fontstores

import java.io.IOException

/** Why a font file was not installed. */
enum class FontFileRefusal {
    COPY_FAILED,
    NOT_A_FONT,
    FAMILY_NAME_MISSING,
    FAMILY_NAME_TAKEN,
    NO_TYPEFACE,
    MOVE_FAILED,
}

/**
 * The font families that the installed files went into, in the order first seen, and the refusal of
 * each file not installed, in the order of the files.
 */
data class InstallResult(val familyNames: List<String>, val refusals: List<FontFileRefusal>)

internal class FontFileRefusalException(
    val refusal: FontFileRefusal,
    message: String?,
    cause: Throwable? = null,
) : Exception(message, cause)

/** Runs [block], and refuses the font file with [refusal] when it fails to read or write. */
internal inline fun <T> refusingWith(refusal: FontFileRefusal, block: () -> T): T =
    try {
        block()
    } catch (e: IOException) {
        throw FontFileRefusalException(refusal, e.message, e)
    }
