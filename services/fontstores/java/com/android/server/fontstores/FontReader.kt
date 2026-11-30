/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.fontstores

import android.text.FontConfig
import java.io.File
import java.io.IOException

/** The typographic family name in a font file, null when it names none, and its font map entry. */
data class FontFileContents(val familyName: String?, val font: FontConfig.Font)

/** Reads a font file, and fails for a file that is no usable font. */
fun interface FontReader {
    @Throws(IOException::class) fun readFontFile(file: File): FontFileContents
}
