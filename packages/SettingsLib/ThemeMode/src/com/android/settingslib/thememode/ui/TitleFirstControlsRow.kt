// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: Apache-2.0

package com.android.settingslib.thememode.ui

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup

class TitleFirstControlsRow
@JvmOverloads
constructor(context: Context, attrs: AttributeSet? = null) : ViewGroup(context, attrs) {

    private lateinit var title: View
    private lateinit var controls: View
    private var areControlsBelowTitle = false

    override fun onFinishInflate() {
        super.onFinishInflate()
        check(childCount == 2) {
            "TitleFirstControlsRow holds the title and the controls, not $childCount children"
        }
        title = getChildAt(0)
        controls = getChildAt(1)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val rowWidth = MeasureSpec.getSize(widthMeasureSpec)
        val contentWidth = rowWidth - paddingLeft - paddingRight
        measureChildWithin(controls, contentWidth, MeasureSpec.AT_MOST, heightMeasureSpec)
        // Measured without a width limit, the title is as wide as its text on one line. The choice
        // uses that measured width, not the text layout of the title: a view that takes its size
        // from the measure cache keeps the text layout of an earlier measure.
        measureChildWithin(title, 0, MeasureSpec.UNSPECIFIED, heightMeasureSpec)
        areControlsBelowTitle = title.widthWithMargins + controls.widthWithMargins > contentWidth
        if (areControlsBelowTitle) {
            measureChildWithin(title, contentWidth, MeasureSpec.AT_MOST, heightMeasureSpec)
            measureChildWithin(controls, contentWidth, MeasureSpec.EXACTLY, heightMeasureSpec)
        }
        val contentHeight =
            if (areControlsBelowTitle) {
                title.heightWithMargins + controls.heightWithMargins
            } else {
                maxOf(title.heightWithMargins, controls.heightWithMargins)
            }
        val rowHeight = maxOf(contentHeight + paddingTop + paddingBottom, suggestedMinimumHeight)
        setMeasuredDimension(rowWidth, resolveSize(rowHeight, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        if (areControlsBelowTitle) {
            layoutChild(title, start = 0, top = paddingTop)
            layoutChild(controls, start = 0, top = paddingTop + title.heightWithMargins)
        } else {
            val contentWidth = width - paddingLeft - paddingRight
            layoutChild(title, start = 0, top = centeredTop(title))
            layoutChild(
                controls,
                start = contentWidth - controls.widthWithMargins,
                top = centeredTop(controls),
            )
        }
    }

    override fun shouldDelayChildPressedState() = false

    override fun checkLayoutParams(p: LayoutParams?) = p is MarginLayoutParams

    override fun generateDefaultLayoutParams(): LayoutParams =
        MarginLayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)

    override fun generateLayoutParams(attrs: AttributeSet?): LayoutParams =
        MarginLayoutParams(context, attrs)

    override fun generateLayoutParams(p: LayoutParams?): LayoutParams = MarginLayoutParams(p)

    private fun measureChildWithin(
        child: View,
        maxWidth: Int,
        widthMode: Int,
        parentHeightMeasureSpec: Int,
    ) {
        val margins = child.margins
        val width = (maxWidth - margins.marginStart - margins.marginEnd).coerceAtLeast(0)
        child.measure(
            MeasureSpec.makeMeasureSpec(width, widthMode),
            getChildMeasureSpec(
                parentHeightMeasureSpec,
                paddingTop + paddingBottom + margins.topMargin + margins.bottomMargin,
                margins.height,
            ),
        )
    }

    private fun centeredTop(child: View): Int =
        paddingTop + (height - paddingTop - paddingBottom - child.heightWithMargins) / 2

    private fun layoutChild(child: View, start: Int, top: Int) {
        val margins = child.margins
        val offsetFromStartEdge = paddingStart + start + margins.marginStart
        val left =
            if (layoutDirection == LAYOUT_DIRECTION_RTL) {
                width - offsetFromStartEdge - child.measuredWidth
            } else {
                offsetFromStartEdge
            }
        val childTop = top + margins.topMargin
        child.layout(left, childTop, left + child.measuredWidth, childTop + child.measuredHeight)
    }

    private val View.margins: MarginLayoutParams
        get() = layoutParams as MarginLayoutParams

    private val View.widthWithMargins: Int
        get() =
            if (visibility == GONE) 0
            else measuredWidth + margins.marginStart + margins.marginEnd

    private val View.heightWithMargins: Int
        get() =
            if (visibility == GONE) 0
            else measuredHeight + margins.topMargin + margins.bottomMargin
}
