/*
 * Copyright (C) 2023 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */

package com.android.systemui.keyguard.ui.view

import android.content.Context
import android.graphics.Paint
import android.graphics.text.LineBreakConfig
import android.text.StaticLayout
import android.text.TextUtils
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.marginLeft
import androidx.core.view.marginRight
import com.android.systemui.res.R
import com.android.systemui.statusbar.phone.KeyguardIndicationTextView

class KeyguardIndicationArea(context: Context, private val attrs: AttributeSet?) :
    LinearLayout(context, attrs) {

    private val bottomRow = indicationBottomRow()

    init {
        setId(R.id.keyguard_indication_area)
        orientation = LinearLayout.VERTICAL

        addView(indicationTopRow(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(
            bottomRow,
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            },
        )
    }

    var bottomGap: BottomGap = BottomGap.Fixed(height = 0)
        set(value) {
            if (field != value) {
                field = value
                bottomRow.gravity = value.textGravity
                requestLayout()
            }
        }

    private var bottomInset = 0

    private var isSuppressingLayoutRequests = false

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        rootWindowInsets?.let(::updateBottomInset)
        requestApplyInsets()
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        updateBottomInset(insets)
        return super.onApplyWindowInsets(insets)
    }

    private fun updateBottomInset(insets: WindowInsets) {
        val navigationBarHeight = insets.getInsets(WindowInsets.Type.navigationBars()).bottom
        if (bottomInset != navigationBarHeight) {
            bottomInset = navigationBarHeight
            requestLayout()
        }
    }

    override fun requestLayout() {
        if (!isSuppressingLayoutRequests) {
            super.requestLayout()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // The area ends at the bottom of its parent, so the height the parent offers is the y of
        // that bottom edge in the parent.
        val bottomInParent = MeasureSpec.getSize(heightMeasureSpec)
        updateBottomRowLines(
            widthMeasureSpec = widthMeasureSpec,
            heightMeasureSpec = heightMeasureSpec,
        )
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        bottomRow.isSelected = bottomRow.isSingleLine
        val rows =
            MeasuredRows(
                height = measuredHeight,
                textHeight = measuredHeight - bottomRowEmptyHeight(),
            )
        setMeasuredDimension(
            measuredWidthAndState,
            rows.height +
                bottomGap.heightBelow(
                    rows = rows,
                    bottomInParent = bottomInParent,
                    bottomInset = bottomInset,
                ),
        )
    }

    private fun updateBottomRowLines(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (
            MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED ||
                MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED
        ) {
            return
        }
        val textRoom =
            bottomGap.textRoom(
                bottomInParent = MeasureSpec.getSize(heightMeasureSpec),
                bottomInset = bottomInset,
            )
        val singleLine =
            textRoom != null &&
                textRoom < bottomRow.wrappedTextHeight(bottomRowTextWidth(widthMeasureSpec))
        if (bottomRow.isSingleLine != singleLine) {
            withoutLayoutRequests { bottomRow.applyLines(singleLine = singleLine) }
        }
    }

    private inline fun withoutLayoutRequests(configure: () -> Unit) {
        val wasSuppressing = isSuppressingLayoutRequests
        isSuppressingLayoutRequests = true
        try {
            configure()
        } finally {
            isSuppressingLayoutRequests = wasSuppressing
        }
    }

    private fun bottomRowTextWidth(widthMeasureSpec: Int): Int {
        val rowWidthSpec =
            getChildMeasureSpec(
                widthMeasureSpec,
                paddingLeft + paddingRight + bottomRow.marginLeft + bottomRow.marginRight,
                bottomRow.layoutParams.width,
            )
        return (MeasureSpec.getSize(rowWidthSpec) -
                bottomRow.compoundPaddingLeft -
                bottomRow.compoundPaddingRight)
            .coerceAtLeast(0)
    }

    private fun TextView.wrappedTextHeight(textWidth: Int): Int {
        val wrappedText =
            StaticLayout.Builder.obtain(text, 0, text.length, paint, textWidth)
                .setTextDirection(textDirectionHeuristic)
                .setLineSpacing(lineSpacingExtra, lineSpacingMultiplier)
                .setIncludePad(includeFontPadding)
                .setUseLineSpacingFromFallbacks(isFallbackLineSpacing)
                .setBreakStrategy(breakStrategy)
                .setHyphenationFrequency(hyphenationFrequency)
                .setJustificationMode(justificationMode)
                .setLineBreakConfig(
                    LineBreakConfig.Builder()
                        .setLineBreakStyle(lineBreakStyle)
                        .setLineBreakWordStyle(lineBreakWordStyle)
                        .build()
                )
                .setUseBoundsForWidth(useBoundsForWidth)
                .setMinimumFontMetrics(resolvedMinimumFontMetrics())
                .setMaxLines(BOTTOM_ROW_MAX_LINES)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setEllipsizedWidth(textWidth)
                .build()
        return compoundPaddingTop + wrappedText.height + compoundPaddingBottom
    }

    private fun TextView.resolvedMinimumFontMetrics(): Paint.FontMetrics? =
        minimumFontMetrics
            ?: if (isLocalePreferredLineHeightForMinimumUsed) {
                Paint.FontMetrics().also(paint::getFontMetricsForLocale)
            } else {
                null
            }

    /** Height of the bottom row that its minimum height adds to its text. */
    private fun bottomRowEmptyHeight(): Int =
        bottomRow.layout
            ?.takeIf { bottomRow.visibility != View.GONE }
            ?.let { textLayout ->
                (bottomRow.measuredHeight -
                        bottomRow.compoundPaddingTop -
                        bottomRow.compoundPaddingBottom -
                        textLayout.height)
                    .coerceAtLeast(0)
            } ?: 0

    override fun setAlpha(alpha: Float) {
        super.setAlpha(alpha)

        if (alpha == 0f) {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        } else {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        }
    }

    private fun indicationTopRow(): KeyguardIndicationTextView {
        return KeyguardIndicationTextView(context, attrs).apply {
            id = R.id.keyguard_indication_text
            gravity = Gravity.CENTER
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            setTextAppearance(R.style.TextAppearance_Keyguard_BottomArea)

            val padding = R.dimen.keyguard_indication_text_padding.dp()
            setPaddingRelative(padding, 0, padding, 0)
        }
    }

    private fun indicationBottomRow(): KeyguardIndicationTextView {
        return KeyguardIndicationTextView(context, attrs).apply {
            id = R.id.keyguard_indication_text_bottom
            gravity = Gravity.CENTER
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE

            setTextAppearance(R.style.TextAppearance_Keyguard_BottomArea)
            applyLines(singleLine = false)
            marqueeRepeatLimit = MARQUEE_REPEAT_FOREVER
            accessibilityDelegate = MarqueeNotSelectedAccessibilityDelegate
            setAlpha(0.8f)
            setVisibility(View.GONE)

            val padding = R.dimen.keyguard_indication_text_padding.dp()
            setPaddingRelative(padding, 0, padding, 0)
        }
    }

    private fun KeyguardIndicationTextView.applyLines(singleLine: Boolean) {
        isSelected = false
        isSingleLine = singleLine
        minHeight = R.dimen.keyguard_indication_text_min_height.dp()
        if (singleLine) {
            ellipsize = TextUtils.TruncateAt.MARQUEE
        } else {
            maxLines = BOTTOM_ROW_MAX_LINES
            ellipsize = TextUtils.TruncateAt.END
        }
        isHorizontalFadingEdgeEnabled = singleLine
    }

    private object MarqueeNotSelectedAccessibilityDelegate : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.isSelected = false
        }
    }

    /** Height of the measured rows, and the part of it taken by their text. */
    data class MeasuredRows(val height: Int, val textHeight: Int)

    sealed interface BottomGap {
        /** Gravity of the text in the bottom row, which can be taller than its text. */
        val textGravity: Int

        fun heightBelow(rows: MeasuredRows, bottomInParent: Int, bottomInset: Int): Int

        fun textRoom(bottomInParent: Int, bottomInset: Int): Int? = null

        data class Fixed(val height: Int) : BottomGap {
            override val textGravity: Int = Gravity.CENTER

            override fun heightBelow(
                rows: MeasuredRows,
                bottomInParent: Int,
                bottomInset: Int,
            ): Int = height
        }

        /**
         * The text sits at the top of the rows, so where the room below the limit is short, the
         * empty part of the rows below the text runs over the navigation bar and past the bottom of
         * the parent before the text moves above the limit. The text itself stays above the
         * navigation bar.
         */
        data class RowsBelow(val maximum: Int, val rowsTopLimitInParent: Int) : BottomGap {
            override val textGravity: Int = Gravity.TOP or Gravity.CENTER_HORIZONTAL

            override fun heightBelow(
                rows: MeasuredRows,
                bottomInParent: Int,
                bottomInset: Int,
            ): Int =
                (bottomInParent - rowsTopLimitInParent - rows.height)
                    .coerceAtMost(maximum)
                    .coerceAtLeast(bottomInset + rows.textHeight - rows.height)

            override fun textRoom(bottomInParent: Int, bottomInset: Int): Int =
                bottomInParent - bottomInset - rowsTopLimitInParent
        }

        data class RowsAbove(val rowsBottomInParent: Int) : BottomGap {
            override val textGravity: Int = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL

            override fun heightBelow(
                rows: MeasuredRows,
                bottomInParent: Int,
                bottomInset: Int,
            ): Int = (bottomInParent - rowsBottomInParent).coerceAtLeast(0)
        }
    }

    private fun Int.dp(): Int {
        return context.resources.getDimensionPixelSize(this)
    }

    private companion object {
        const val BOTTOM_ROW_MAX_LINES = 2
        const val MARQUEE_REPEAT_FOREVER = -1
    }
}
