/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.fontstores

import java.io.File

/** Fails for a font file from which no Typeface can be made and drawn. */
fun interface TypefaceCheck {
    @Throws(Throwable::class) fun tryToCreateTypeface(file: File)
}
