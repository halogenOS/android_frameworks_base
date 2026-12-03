/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.fontstores

import android.graphics.fonts.FontFileUtil.OpticalMetrics
import android.graphics.fonts.FontStyle
import android.graphics.fonts.FontStyle.FONT_SLANT_ITALIC
import android.graphics.fonts.FontStyle.FONT_SLANT_UPRIGHT
import android.text.FontConfig
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.io.IOException
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(AndroidJUnit4::class)
class FontSizeAdjustTest {
    @Test
    fun applyTo_matchesXHeightOfShippedFontsToRobotoFlex() {
        assertThat(scaleOf(ROBOTO_FLEX, ROBOTO_FLEX)).isEqualTo(1f)
        assertThat(scaleOf(ADWAITA_SANS, ROBOTO_FLEX)).isWithin(DECIMAL_TOLERANCE).of(0.940966f)
        assertThat(scaleOf(FIGTREE, ROBOTO_FLEX)).isWithin(DECIMAL_TOLERANCE).of(1.027344f)
        assertThat(scaleOf(LATO, ROBOTO_FLEX)).isWithin(DECIMAL_TOLERANCE).of(1.014160f)
        assertThat(scaleOf(RUBIK, ROBOTO_FLEX)).isWithin(DECIMAL_TOLERANCE).of(0.987831f)
    }

    @Test
    fun applyTo_limitsScaleTo85To115Percent() {
        val reference = OpticalMetrics(0.5f, null)
        assertThat(scaleOf(OpticalMetrics(0.4f, null), reference)).isEqualTo(1.15f)
        assertThat(scaleOf(OpticalMetrics(0.625f, null), reference)).isEqualTo(0.85f)
    }

    @Test
    fun applyTo_keepsScaledCapHeightWithin10PercentOfReference() {
        val reference = OpticalMetrics(0.5f, 0.7f)
        // The x-height asks for 1.111111, the cap height allows at most 1.1 * 0.7 / 0.75.
        assertThat(scaleOf(OpticalMetrics(0.45f, 0.75f), reference))
            .isWithin(DECIMAL_TOLERANCE)
            .of(1.026667f)
        // The x-height asks for 0.909091, the cap height needs at least 0.9 * 0.7 / 0.6.
        assertThat(scaleOf(OpticalMetrics(0.55f, 0.6f), reference))
            .isWithin(DECIMAL_TOLERANCE)
            .of(1.05f)
    }

    @Test
    fun applyTo_limitsTo115PercentWhereCapHeightNeedsMore() {
        // The cap height needs at least 0.9 * 0.7 / 0.5 = 1.26.
        assertThat(scaleOf(OpticalMetrics(0.5f, 0.5f), OpticalMetrics(0.5f, 0.7f))).isEqualTo(1.15f)
    }

    @Test
    fun applyTo_isOneWithoutXHeight() {
        val reference = OpticalMetrics(0.5f, 0.7f)
        assertThat(scaleOf(OpticalMetrics(null, 0.7f), reference)).isEqualTo(1f)
        assertThat(scaleOf(OpticalMetrics(0f, 0.7f), reference)).isEqualTo(1f)
        assertThat(scaleOf(OpticalMetrics(-0.4f, 0.7f), reference)).isEqualTo(1f)
        assertThat(scaleOf(OpticalMetrics(0.4f, 0.7f), OpticalMetrics(null, 0.7f))).isEqualTo(1f)
    }

    @Test
    fun applyTo_usesOnlyXHeightWithoutCapHeightOfBoth() {
        // With both cap heights, 0.5 and 0.7, the scale would be at least 1.15.
        assertThat(scaleOf(OpticalMetrics(0.45f, null), OpticalMetrics(0.5f, 0.7f)))
            .isWithin(DECIMAL_TOLERANCE)
            .of(1.111111f)
        assertThat(scaleOf(OpticalMetrics(0.45f, 0f), OpticalMetrics(0.5f, 0.7f)))
            .isWithin(DECIMAL_TOLERANCE)
            .of(1.111111f)
        assertThat(scaleOf(OpticalMetrics(0.45f, 0.5f), OpticalMetrics(0.5f, null)))
            .isWithin(DECIMAL_TOLERANCE)
            .of(1.111111f)
    }

    @Test
    fun applyTo_scalesEveryFontOfFamilyByItsRegularUprightFont() {
        val fonts =
            listOf(
                measuredFont(300, FONT_SLANT_UPRIGHT, OpticalMetrics(0.4f, null)),
                measuredFont(400, FONT_SLANT_ITALIC, OpticalMetrics(0.45f, null)),
                measuredFont(400, FONT_SLANT_UPRIGHT, OpticalMetrics(0.5f, null)),
                measuredFont(700, FONT_SLANT_UPRIGHT, OpticalMetrics(0.6f, null)),
            )

        val scaled = FontSizeAdjust(OpticalMetrics(0.55f, null)).applyTo(fonts)

        assertThat(scaled.map { it.sizeScale }).isEqualTo(listOf(1.1f, 1.1f, 1.1f, 1.1f))
        assertThat(scaled.map { it.withSizeScale(1f) }).isEqualTo(fonts.map { it.font })
    }

    @Test
    fun applyTo_takesClosestWeightWithoutRegularUprightFont() {
        val italicFonts =
            listOf(
                measuredFont(400, FONT_SLANT_ITALIC, OpticalMetrics(0.5f, null)),
                measuredFont(700, FONT_SLANT_ITALIC, OpticalMetrics(0.6f, null)),
            )
        assertThat(sizeScalesOf(italicFonts, OpticalMetrics(0.55f, null)))
            .isEqualTo(listOf(1.1f, 1.1f))

        val lightAndMediumFonts =
            listOf(
                measuredFont(300, FONT_SLANT_UPRIGHT, OpticalMetrics(0.5f, null)),
                measuredFont(500, FONT_SLANT_UPRIGHT, OpticalMetrics(0.55f, null)),
            )
        assertThat(sizeScalesOf(lightAndMediumFonts, OpticalMetrics(0.55f, null)))
            .isEqualTo(listOf(1.1f, 1.1f))
    }

    @Test
    fun applyTo_keepsSizesWithoutReference() {
        val fonts = listOf(measuredFont(400, FONT_SLANT_UPRIGHT, OpticalMetrics(0.4f, 0.6f)))
        assertThat(sizeScalesOf(fonts, null)).isEqualTo(listOf(1f))
    }

    @Test
    fun regularInstanceAxes_setsWeightToRegularAndKeepsOtherAxes() {
        val variableFont = font(700, FONT_SLANT_UPRIGHT, "'wdth' 75, 'wght' 700")
        assertThat(axisValuesOf(variableFont)).isEqualTo(mapOf("wdth" to 75f, "wght" to 400f))

        val staticFont = font(700, FONT_SLANT_UPRIGHT, "")
        assertThat(axisValuesOf(staticFont)).isEqualTo(mapOf("wght" to 400f))
    }

    @Test
    fun fontSizeReference_measuresRegularFontOfReferenceFamilyOnce() {
        val referenceFonts = listOf(100, 400, 700).map { font(it, FONT_SLANT_UPRIGHT, "") }
        val measured = mutableListOf<FontConfig.Font>()
        val reference =
            FontSizeReference(REFERENCE_FAMILY) { font ->
                measured += font
                OpticalMetrics(0.55f, null)
            }
        val config = configWith(namedFamilyListOf(REFERENCE_FAMILY, referenceFonts))
        val fonts = listOf(measuredFont(400, FONT_SLANT_UPRIGHT, OpticalMetrics(0.5f, null)))

        repeat(2) {
            assertThat(reference.adjustFor(config).applyTo(fonts).map { it.sizeScale })
                .isEqualTo(listOf(1.1f))
        }
        assertThat(measured).isEqualTo(listOf(referenceFonts[1]))
    }

    @Test
    fun fontSizeReference_keepsSizesWithoutReferenceFamily() {
        val reference = FontSizeReference(REFERENCE_FAMILY) { OpticalMetrics(0.55f, null) }
        val config =
            configWith(namedFamilyListOf("other", listOf(font(400, FONT_SLANT_UPRIGHT, ""))))
        val fonts = listOf(measuredFont(400, FONT_SLANT_UPRIGHT, OpticalMetrics(0.5f, null)))

        assertThat(reference.adjustFor(config).applyTo(fonts).map { it.sizeScale })
            .isEqualTo(listOf(1f))
    }

    @Test
    fun fontSizeReference_keepsSizesWhenReferenceFontCannotBeRead() {
        val reference = FontSizeReference(REFERENCE_FAMILY) { throw IOException("unreadable") }
        val config =
            configWith(
                namedFamilyListOf(REFERENCE_FAMILY, listOf(font(400, FONT_SLANT_UPRIGHT, "")))
            )
        val fonts = listOf(measuredFont(400, FONT_SLANT_UPRIGHT, OpticalMetrics(0.5f, null)))

        assertThat(reference.adjustFor(config).applyTo(fonts).map { it.sizeScale })
            .isEqualTo(listOf(1f))
    }

    private fun scaleOf(metrics: OpticalMetrics, reference: OpticalMetrics): Float =
        sizeScalesOf(listOf(measuredFont(400, FONT_SLANT_UPRIGHT, metrics)), reference).single()

    private fun sizeScalesOf(fonts: List<MeasuredFont>, reference: OpticalMetrics?): List<Float> =
        FontSizeAdjust(reference).applyTo(fonts).map { it.sizeScale }

    private fun axisValuesOf(font: FontConfig.Font): Map<String, Float> =
        FontSizeAdjust.regularInstanceAxes(font).associate { it.tag to it.styleValue }

    private fun measuredFont(weight: Int, slant: Int, metrics: OpticalMetrics) =
        MeasuredFont(font(weight, slant, ""), metrics)

    private fun font(weight: Int, slant: Int, fontVariationSettings: String) =
        FontConfig.Font(
            File("/fonts/font-$weight-$slant.ttf"),
            null, // originalFile
            "Font-$weight-$slant",
            FontStyle(weight, slant),
            0, // index
            fontVariationSettings,
            null, // fontFamilyName
            FontConfig.Font.VAR_TYPE_AXES_NONE,
        )

    private fun configWith(family: FontConfig.NamedFamilyList) =
        FontConfig(
            emptyList(), // fontFamilies
            emptyList(), // aliases
            listOf(family),
            emptyList(), // localeFallbackCustomizations
            0L, // lastModifiedTimeMillis
            0, // configVersion
        )

    private companion object {
        const val REFERENCE_FAMILY = "roboto-flex"

        /** The expected scales are decimal literals, rounded to six places. */
        const val DECIMAL_TOLERANCE = 1e-6f

        /** The OS/2 heights of the shipped fonts at weight 400, in font units per em. */
        val ROBOTO_FLEX = OpticalMetrics(1052f / 2048f, 1456f / 2048f)
        val ADWAITA_SANS = OpticalMetrics(1118f / 2048f, 1490f / 2048f)
        val FIGTREE = OpticalMetrics(500f / 1000f, 700f / 1000f)
        val LATO = OpticalMetrics(1013f / 2000f, 1433f / 2000f)
        val RUBIK = OpticalMetrics(520f / 1000f, 700f / 1000f)
    }
}
