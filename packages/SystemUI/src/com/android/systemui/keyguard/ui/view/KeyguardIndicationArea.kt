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
import android.text.TextUtils
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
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

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        // The area ends at the bottom of its parent, so the height the parent offers is the y of
        // that bottom edge in the parent.
        val bottomInParent = MeasureSpec.getSize(heightMeasureSpec)
        val rows =
            MeasuredRows(
                height = measuredHeight,
                textHeight = measuredHeight - bottomRowEmptyHeight(),
            )
        setMeasuredDimension(
            measuredWidthAndState,
            rows.height + bottomGap.heightBelow(rows = rows, bottomInParent = bottomInParent),
        )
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
            setEllipsize(TextUtils.TruncateAt.END)
            setAlpha(0.8f)
            setMinHeight(R.dimen.keyguard_indication_text_min_height.dp())
            setMaxLines(2)
            setVisibility(View.GONE)

            val padding = R.dimen.keyguard_indication_text_padding.dp()
            setPaddingRelative(padding, 0, padding, 0)
        }
    }

    /** Height of the measured rows, and the part of it taken by their text. */
    data class MeasuredRows(val height: Int, val textHeight: Int)

    sealed interface BottomGap {
        /** Gravity of the text in the bottom row, which can be taller than its text. */
        val textGravity: Int

        fun heightBelow(rows: MeasuredRows, bottomInParent: Int): Int

        data class Fixed(val height: Int) : BottomGap {
            override val textGravity: Int = Gravity.CENTER

            override fun heightBelow(rows: MeasuredRows, bottomInParent: Int): Int = height
        }

        /**
         * The text sits at the top of the rows, so where the room below the limit is short, the
         * empty part of the rows below the text runs past the bottom of the parent before the text
         * moves above the limit.
         */
        data class RowsBelow(val maximum: Int, val rowsTopLimitInParent: Int) : BottomGap {
            override val textGravity: Int = Gravity.TOP or Gravity.CENTER_HORIZONTAL

            override fun heightBelow(rows: MeasuredRows, bottomInParent: Int): Int =
                (bottomInParent - rowsTopLimitInParent - rows.height).coerceIn(
                    minOf(rows.textHeight - rows.height, maximum),
                    maximum,
                )
        }

        data class RowsAbove(val rowsBottomInParent: Int) : BottomGap {
            override val textGravity: Int = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL

            override fun heightBelow(rows: MeasuredRows, bottomInParent: Int): Int =
                (bottomInParent - rowsBottomInParent).coerceAtLeast(0)
        }
    }

    private fun Int.dp(): Int {
        return context.resources.getDimensionPixelSize(this)
    }
}
