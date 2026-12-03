/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.fontstores

import android.graphics.fonts.FontFileUtil.OpticalMetrics
import android.text.FontConfig
import android.util.Slog
import com.android.internal.annotations.GuardedBy
import java.io.IOException

/** Reads the optical metrics of a font at [FontSizeAdjust.regularInstanceAxes]. */
fun interface FontMeasure {
    @Throws(IOException::class) fun readOpticalMetrics(font: FontConfig.Font): OpticalMetrics
}

/**
 * The reference font of the font size adjustment: the regular font of the font family [familyName],
 * measured with [measure].
 */
class FontSizeReference(private val familyName: String, private val measure: FontMeasure) {
    @GuardedBy("this") private var lastAdjust: Pair<FontConfig.Font?, FontSizeAdjust>? = null

    /**
     * Returns the adjustment to the reference font in [config]. Without the reference family in
     * [config], or with a reference font that cannot be read, fonts keep their sizes.
     */
    @Synchronized
    fun adjustFor(config: FontConfig): FontSizeAdjust {
        val font = referenceFontIn(config)
        lastAdjust?.let { (lastFont, adjust) -> if (lastFont == font) return adjust }
        val metrics =
            if (font == null) {
                Slog.w(TAG, "Keeping font sizes, as the reference family $familyName is missing")
                null
            } else {
                readOpticalMetrics(font)
            }
        return FontSizeAdjust(metrics).also { lastAdjust = font to it }
    }

    private fun referenceFontIn(config: FontConfig): FontConfig.Font? =
        config.namedFamilyLists
            .firstOrNull { it.name == familyName }
            ?.families
            ?.firstOrNull()
            ?.fontList
            ?.minWithOrNull(FontSizeAdjust.REGULAR_STYLE_FIRST)

    private fun readOpticalMetrics(font: FontConfig.Font): OpticalMetrics? =
        try {
            measure.readOpticalMetrics(font)
        } catch (e: IOException) {
            Slog.e(TAG, "Keeping font sizes, as the reference font ${font.file} cannot be read", e)
            null
        }
}

private const val TAG = "FontSizeReference"
