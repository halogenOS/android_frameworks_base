/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.fontstores

import android.graphics.fonts.FontFileUtil.OpticalMetrics
import android.graphics.fonts.FontStyle
import android.graphics.fonts.FontVariationAxis
import android.text.FontConfig
import kotlin.math.abs

/** A font and its optical metrics at [FontSizeAdjust.regularInstanceAxes]. */
data class MeasuredFont(val font: FontConfig.Font, val opticalMetrics: OpticalMetrics)

/**
 * Scales the fonts of a font family so that their x-height matches the x-height of the reference
 * font, which has the optical metrics [reference]. Without a reference, every font keeps its size.
 */
class FontSizeAdjust(private val reference: OpticalMetrics?) {
    /**
     * Returns [fonts], the fonts of one family, each with the size scale that matches the regular
     * font of the family to the reference, so that the weights and styles keep their sizes relative
     * to each other.
     */
    fun applyTo(fonts: List<MeasuredFont>): List<FontConfig.Font> {
        val sizeScale =
            reference?.let { reference ->
                fonts.minWithOrNull(compareBy(REGULAR_STYLE_FIRST) { it.font })?.let {
                    computeScale(it.opticalMetrics, reference)
                }
            } ?: 1f
        return fonts.map { it.font.withSizeScale(sizeScale) }
    }

    companion object {
        /**
         * Returns the factor that scales a font with [metrics] to the x-height of [reference],
         * limited so that the scaled cap height stays within 10 % of the cap height of [reference],
         * and to [0.85, 1.15]. These bounds have priority over the cap height where both cannot
         * hold. Without an x-height of both, the factor is 1.
         */
        private fun computeScale(metrics: OpticalMetrics, reference: OpticalMetrics): Float {
            val xHeight = metrics.xHeight().positiveOrNull() ?: return 1f
            val referenceXHeight = reference.xHeight().positiveOrNull() ?: return 1f
            val xHeightScale = referenceXHeight / xHeight
            val capHeight = metrics.capHeight().positiveOrNull()
            val referenceCapHeight = reference.capHeight().positiveOrNull()
            val capLimitedScale =
                if (capHeight != null && referenceCapHeight != null) {
                    val capHeightRatio = referenceCapHeight / capHeight
                    xHeightScale.coerceIn(
                        MIN_CAP_HEIGHT_RATIO * capHeightRatio,
                        MAX_CAP_HEIGHT_RATIO * capHeightRatio,
                    )
                } else {
                    xHeightScale
                }
            return capLimitedScale.coerceIn(MIN_SIZE_SCALE, MAX_SIZE_SCALE)
        }

        /**
         * The variation axes at which the optical metrics of [font] are measured: the axes of
         * [font] with the weight axis at the regular weight, which a font without a weight axis
         * ignores.
         */
        @JvmStatic
        fun regularInstanceAxes(font: FontConfig.Font): Array<FontVariationAxis> =
            (FontVariationAxis.fromFontVariationSettingsForList(font.fontVariationSettings)
                    .filterNot { it.tag == WEIGHT_AXIS } +
                    FontVariationAxis(WEIGHT_AXIS, FontStyle.FONT_WEIGHT_NORMAL.toFloat()))
                .toTypedArray()

        /**
         * Orders fonts by closeness to the regular upright style: upright before italic, then the
         * weight closest to the regular weight, then the lighter weight.
         */
        internal val REGULAR_STYLE_FIRST: Comparator<FontConfig.Font> =
            compareBy<FontConfig.Font>(
                { it.style.slant != FontStyle.FONT_SLANT_UPRIGHT },
                { abs(it.style.weight - FontStyle.FONT_WEIGHT_NORMAL) },
                { it.style.weight },
            )

        private fun Float?.positiveOrNull(): Float? = this?.takeIf { it > 0f }

        private const val WEIGHT_AXIS = "wght"

        /** The size scale limits, which keep a font with odd metrics close to its own size. */
        private const val MIN_SIZE_SCALE = 0.85f
        private const val MAX_SIZE_SCALE = 1.15f

        /** The limits of the scaled cap height relative to the cap height of the reference. */
        private const val MIN_CAP_HEIGHT_RATIO = 0.90f
        private const val MAX_CAP_HEIGHT_RATIO = 1.10f
    }
}
