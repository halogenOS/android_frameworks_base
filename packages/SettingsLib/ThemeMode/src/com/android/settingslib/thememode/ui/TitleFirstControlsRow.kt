// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: Apache-2.0

package com.android.settingslib.thememode.ui

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.android.settingslib.thememode.R

class TitleFirstControlsRow
@JvmOverloads
constructor(context: Context, attrs: AttributeSet? = null) : ViewGroup(context, attrs) {

    private val titleId: Int
    private lateinit var title: TextView
    private lateinit var titleFrame: View
    private lateinit var controls: View
    private var areControlsBelowTitle = false

    init {
        val attributes = context.obtainStyledAttributes(attrs, R.styleable.TitleFirstControlsRow)
        titleId =
            attributes.getResourceId(
                R.styleable.TitleFirstControlsRow_titleFirstControlsRowTitle,
                NO_ID,
            )
        attributes.recycle()
        require(titleId != NO_ID) { "TitleFirstControlsRow needs titleFirstControlsRowTitle" }
    }

    override fun onFinishInflate() {
        super.onFinishInflate()
        check(childCount == 2) { "TitleFirstControlsRow holds 2 children, not $childCount" }
        title = requireViewById(titleId)
        titleFrame = generateSequence<View>(title) { it.parent as? View }.first { it.parent === this }
        controls = (0 until childCount).map(::getChildAt).first { it !== titleFrame }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val rowWidth = MeasureSpec.getSize(widthMeasureSpec)
        val contentWidth = rowWidth - paddingLeft - paddingRight
        measureChildWithin(controls, contentWidth, MeasureSpec.AT_MOST, heightMeasureSpec)
        measureChildWithin(
            titleFrame,
            contentWidth - controls.widthWithMargins,
            MeasureSpec.AT_MOST,
            heightMeasureSpec,
        )
        areControlsBelowTitle = !title.fitsOnOneLine
        if (areControlsBelowTitle) {
            measureChildWithin(titleFrame, contentWidth, MeasureSpec.AT_MOST, heightMeasureSpec)
            measureChildWithin(controls, contentWidth, MeasureSpec.EXACTLY, heightMeasureSpec)
        }
        val contentHeight =
            if (areControlsBelowTitle) {
                titleFrame.heightWithMargins + controls.heightWithMargins
            } else {
                maxOf(titleFrame.heightWithMargins, controls.heightWithMargins)
            }
        val rowHeight = maxOf(contentHeight + paddingTop + paddingBottom, suggestedMinimumHeight)
        setMeasuredDimension(rowWidth, resolveSize(rowHeight, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        if (areControlsBelowTitle) {
            layoutChild(titleFrame, start = 0, top = paddingTop)
            layoutChild(controls, start = 0, top = paddingTop + titleFrame.heightWithMargins)
        } else {
            val contentWidth = width - paddingLeft - paddingRight
            layoutChild(titleFrame, start = 0, top = centeredTop(titleFrame))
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

    private val TextView.fitsOnOneLine: Boolean
        get() =
            visibility == GONE ||
                layout?.let { it.lineCount == 1 && it.getEllipsisCount(0) == 0 } ?: true
}
