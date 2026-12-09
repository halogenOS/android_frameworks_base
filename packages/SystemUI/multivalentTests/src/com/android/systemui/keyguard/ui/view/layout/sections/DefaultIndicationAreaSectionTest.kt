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

package com.android.systemui.keyguard.ui.view.layout.sections

import android.graphics.Insets
import android.testing.ViewUtils
import android.text.TextUtils
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintSet
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.systemui.SysuiTestCase
import com.android.systemui.keyguard.domain.interactor.KeyguardIndicationPositionInteractor
import com.android.systemui.keyguard.ui.view.KeyguardIndicationArea
import com.android.systemui.keyguard.ui.viewmodel.DeviceEntryIconViewModel
import com.android.systemui.keyguard.ui.viewmodel.KeyguardIndicationAreaViewModel
import com.android.systemui.res.R
import com.android.systemui.runOnMainThreadAndWaitForIdleSync
import com.android.systemui.shared.customization.data.SensorLocation
import com.android.systemui.statusbar.KeyguardIndicationController
import com.android.systemui.util.mockito.whenever
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.MockitoAnnotations

@RunWith(AndroidJUnit4::class)
@SmallTest
class DefaultIndicationAreaSectionTest : SysuiTestCase() {

    @Mock private lateinit var keyguardIndicationAreaViewModel: KeyguardIndicationAreaViewModel
    @Mock private lateinit var indicationController: KeyguardIndicationController
    @Mock private lateinit var deviceEntryIconViewModel: DeviceEntryIconViewModel
    @Mock private lateinit var indicationPositionInteractor: KeyguardIndicationPositionInteractor

    private val isAboveUdfps = MutableStateFlow(false)

    private lateinit var underTest: DefaultIndicationAreaSection

    private lateinit var area: KeyguardIndicationArea

    @Before
    fun setup() {
        MockitoAnnotations.initMocks(this)
        whenever(indicationPositionInteractor.isAboveUdfps).thenReturn(isAboveUdfps)
        whenever(deviceEntryIconViewModel.isUdfpsSupported).thenReturn(MutableStateFlow(false))
        underTest =
            DefaultIndicationAreaSection(
                context,
                keyguardIndicationAreaViewModel,
                indicationController,
                IndicationBottomGapResolver(
                    context,
                    { deviceEntryIconViewModel },
                    indicationPositionInteractor,
                ),
            )
    }

    @Test
    fun addViewsConditionally() {
        val constraintLayout = ConstraintLayout(context, null)
        underTest.addViews(constraintLayout)
        assertThat(constraintLayout.childCount).isGreaterThan(0)
    }

    @Test
    fun applyConstraints() {
        whenever(deviceEntryIconViewModel.isUdfpsSupported).thenReturn(MutableStateFlow(false))
        val cs = ConstraintSet()
        underTest.applyConstraints(cs)

        val constraint = cs.getConstraint(R.id.keyguard_indication_area)

        assertThat(constraint.layout.bottomToBottom).isEqualTo(ConstraintSet.PARENT_ID)
        assertThat(constraint.layout.startToStart).isEqualTo(ConstraintSet.PARENT_ID)
        assertThat(constraint.layout.endToEnd).isEqualTo(ConstraintSet.PARENT_ID)
        assertThat(constraint.layout.mWidth).isEqualTo(ViewGroup.LayoutParams.MATCH_PARENT)
        assertThat(constraint.layout.mHeight).isEqualTo(ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    @Test
    fun noUdfps_aboveChosen_keepsStockGapBelowRows() {
        isAboveUdfps.value = true

        val rows = layOutRows()

        assertThat(rows.gapBelow).isEqualTo(stockGapBelowRows())
    }

    @Test
    fun udfpsWithoutLocation_keepsStockGapBelowRows() {
        placeUdfps(location = null)

        val rows = layOutRows()

        assertThat(rows.gapBelow).isEqualTo(stockGapBelowRows())
    }

    @Test
    fun belowChosen_roomBelowSensor_keepsStockGapBelowRows() {
        placeUdfps(SensorLocation(CENTER_X, PARENT_HEIGHT / 2, SENSOR_RADIUS))

        val rows = layOutRows()

        assertThat(rows.gapBelow).isEqualTo(stockGapBelowRows())
        assertThat(rows.top).isAtLeast(PARENT_HEIGHT / 2 + SENSOR_RADIUS)
    }

    @Test
    fun belowChosen_littleRoomBelowSensor_rowsStartOneMarginBelowSensorBottom() {
        val rowsHeight = layOutRows().height
        val sensorBottom = PARENT_HEIGHT - rowsHeight - stockGapBelowRows() / 2
        placeUdfps(SensorLocation(CENTER_X, sensorBottom - SENSOR_RADIUS, SENSOR_RADIUS))

        val rows = layOutRows()

        assertThat(rows.top).isEqualTo(sensorBottom + udfpsMargin())
        assertThat(rows.gapBelow).isLessThan(stockGapBelowRows())
    }

    @Test
    fun noUdfps_lockScreenTextCenteredInRow() {
        val rows = layOutRows(text = "first line", row = Row.LockScreen)

        assertThat(rows.textHeight).isLessThan(rows.height)
        assertThat(rows.textTop - rows.top).isWithin(1).of(rows.bottom - rows.textBottom)
    }

    @Test
    fun belowChosen_roomForRow_lockScreenTextStartsOneMarginBelowSensorBottom() {
        val stock = layOutRows(text = "first line", row = Row.LockScreen)
        val sensorBottom = PARENT_HEIGHT - stockGapBelowRows() / 2 - stock.height - udfpsMargin()
        placeUdfps(SensorLocation(CENTER_X, sensorBottom - SENSOR_RADIUS, SENSOR_RADIUS))

        val rows = layOutRows(text = "first line", row = Row.LockScreen)

        assertThat(rows.textHeight).isLessThan(rows.height)
        assertThat(rows.textTop).isEqualTo(sensorBottom + udfpsMargin())
    }

    @Test
    fun belowChosen_roomForTextOnly_lockScreenTextStartsOneMarginBelowSensorBottom() {
        val stock = layOutRows(text = "first line", row = Row.LockScreen)
        val emptyRowHeight = stock.height - stock.textHeight
        val sensorBottom = PARENT_HEIGHT - udfpsMargin() - stock.textHeight - emptyRowHeight / 2
        placeUdfps(SensorLocation(CENTER_X, sensorBottom - SENSOR_RADIUS, SENSOR_RADIUS))

        val rows = layOutRows(text = "first line", row = Row.LockScreen)

        assertThat(rows.textTop).isEqualTo(sensorBottom + udfpsMargin())
        assertThat(rows.textBottom).isAtMost(PARENT_HEIGHT)
        assertThat(rows.bottom).isGreaterThan(PARENT_HEIGHT)
    }

    @Test
    fun belowChosen_noRoomForText_lockScreenTextEndsAtParentBottom() {
        val stock = layOutRows(text = "first line", row = Row.LockScreen)
        val sensorBottom = PARENT_HEIGHT - udfpsMargin() - stock.textHeight / 2
        placeUdfps(SensorLocation(CENTER_X, sensorBottom - SENSOR_RADIUS, SENSOR_RADIUS))

        val rows = layOutRows(text = "first line", row = Row.LockScreen)

        assertThat(rows.textBottom).isEqualTo(PARENT_HEIGHT)
    }

    @Test
    fun aboveChosen_lockScreenTextEndsOneMarginAboveSensorTop() {
        val sensorTop = PARENT_HEIGHT * 3 / 4
        placeUdfps(SensorLocation(CENTER_X, sensorTop + SENSOR_RADIUS, SENSOR_RADIUS))
        isAboveUdfps.value = true

        val rows = layOutRows(text = "first line", row = Row.LockScreen)

        assertThat(rows.textHeight).isLessThan(rows.height)
        assertThat(rows.textBottom).isEqualTo(sensorTop - udfpsMargin())
    }

    @Test
    fun aboveChosen_rowsEndOneMarginAboveSensorTop() {
        val sensorTop = PARENT_HEIGHT * 3 / 4
        placeUdfps(SensorLocation(CENTER_X, sensorTop + SENSOR_RADIUS, SENSOR_RADIUS))
        isAboveUdfps.value = true

        val rows = layOutRows()

        assertThat(rows.bottom).isEqualTo(sensorTop - udfpsMargin())
        assertThat(rows.bottom).isLessThan(sensorTop)
    }

    @Test
    fun aboveChosen_twoLines_rowsGrowUpwardFromSameBottom() {
        val sensorTop = PARENT_HEIGHT * 3 / 4
        placeUdfps(SensorLocation(CENTER_X, sensorTop + SENSOR_RADIUS, SENSOR_RADIUS))
        isAboveUdfps.value = true
        val oneLine = layOutRows(text = "first line")

        val twoLines = layOutRows(text = "first line\nsecond line")

        assertThat(twoLines.bottom).isEqualTo(oneLine.bottom)
        assertThat(twoLines.top).isLessThan(oneLine.top)
        assertThat(twoLines.bottom).isLessThan(sensorTop)
    }

    @Test
    fun belowChosen_roomForOneLineAboveNavigationBar_lockScreenTextScrollsOnOneLine() {
        val sensorBottom = sensorBottomWithTextRoom(lines = ONE_AND_A_HALF_LINES)

        val rows = layOutLockScreenText(text = LONG_TEXT)

        assertThat(lockScreenRow().isScrollingOnOneLine()).isTrue()
        assertThat(lockScreenRow().isSelected).isTrue()
        assertThat(rows.textTop).isAtLeast(sensorBottom + udfpsMargin())
        assertThat(rows.textBottom).isAtMost(PARENT_HEIGHT - NAVIGATION_BAR_HEIGHT)
    }

    @Test
    fun belowChosen_scrollingLockScreenText_notSelectedForAccessibility() {
        sensorBottomWithTextRoom(lines = ONE_AND_A_HALF_LINES)

        layOutLockScreenText(text = LONG_TEXT)

        assertThat(lockScreenRow().isSelected).isTrue()
        assertThat(lockScreenRow().createAccessibilityNodeInfo().isSelected).isFalse()
    }

    @Test
    fun belowChosen_roomChanges_sameLockScreenTextSwitchesLinesKeepingMinimumHeight() {
        val shortRoomSensorBottom = sensorBottomWithTextRoom(lines = ONE_AND_A_HALF_LINES)
        val shortRoomSensor =
            SensorLocation(CENTER_X, shortRoomSensorBottom - SENSOR_RADIUS, SENSOR_RADIUS)
        layOutLockScreenText(text = LONG_TEXT)
        val row = lockScreenRow()

        assertThat(row.isScrollingOnOneLine()).isTrue()
        assertThat(row.hasMinimumHeight()).isTrue()

        placeUdfps(SensorLocation(CENTER_X, PARENT_HEIGHT / 2, SENSOR_RADIUS))
        layOutAgain(row = Row.LockScreen)

        assertThat(row.isWrappingOntoTwoLines()).isTrue()
        assertThat(row.isSelected).isFalse()
        assertThat(row.lineCount).isEqualTo(2)
        assertThat(row.hasMinimumHeight()).isTrue()

        placeUdfps(shortRoomSensor)
        layOutAgain(row = Row.LockScreen)

        assertThat(row.isScrollingOnOneLine()).isTrue()
        assertThat(row.isSelected).isTrue()
        assertThat(row.hasMinimumHeight()).isTrue()
    }

    @Test
    fun addedToAttachedParent_noRoomForText_lockScreenTextEndsAtWindowNavigationBarTop() {
        placeUdfps(
            SensorLocation(CENTER_X, PARENT_HEIGHT - udfpsMargin() - SENSOR_RADIUS, SENSOR_RADIUS)
        )
        val constraintLayout = ConstraintLayout(context, null)
        runOnMainThreadAndWaitForIdleSync { ViewUtils.attachView(constraintLayout) }
        try {
            val (navigationBarHeight, rows) =
                runOnMainThreadAndWaitForIdleSync {
                    addArea(constraintLayout)
                    val windowInsets = checkNotNull(area.rootWindowInsets)
                    windowInsets.getInsets(WindowInsets.Type.navigationBars()).bottom to
                        showAndLayOut(text = "first line", row = Row.LockScreen)
                }
            assumeTrue(navigationBarHeight > 0)

            assertThat(rows.textBottom).isEqualTo(PARENT_HEIGHT - navigationBarHeight)
        } finally {
            runOnMainThreadAndWaitForIdleSync { ViewUtils.detachView(constraintLayout) }
        }
    }

    @Test
    fun belowChosen_noRoomForTextAboveNavigationBar_lockScreenTextEndsAtNavigationBarTop() {
        sensorBottomWithTextRoom(lines = HALF_LINE)

        val rows = layOutLockScreenText(text = "first line")

        assertThat(rows.textBottom).isEqualTo(PARENT_HEIGHT - NAVIGATION_BAR_HEIGHT)
    }

    @Test
    fun belowChosen_roomForTwoLinesAboveNavigationBar_lockScreenTextWrapsOntoTwoLines() {
        placeUdfps(SensorLocation(CENTER_X, PARENT_HEIGHT / 2, SENSOR_RADIUS))

        layOutLockScreenText(text = LONG_TEXT)

        assertThat(lockScreenRow().isWrappingOntoTwoLines()).isTrue()
        assertThat(lockScreenRow().isSelected).isFalse()
    }

    @Test
    fun aboveChosen_lockScreenTextWrapsOntoTwoLines() {
        val sensorTop = PARENT_HEIGHT - NAVIGATION_BAR_HEIGHT - udfpsMargin()
        placeUdfps(SensorLocation(CENTER_X, sensorTop + SENSOR_RADIUS, SENSOR_RADIUS))
        isAboveUdfps.value = true

        layOutLockScreenText(text = LONG_TEXT)

        assertThat(lockScreenRow().isWrappingOntoTwoLines()).isTrue()
        assertThat(lockScreenRow().isSelected).isFalse()
    }

    private fun sensorBottomWithTextRoom(lines: Float): Int {
        val oneLine = layOutLockScreenText(text = "first line").textHeight
        val textRoom = oneLine + ((lines - 1) * lockScreenRow().lineHeight).toInt()
        val sensorBottom = PARENT_HEIGHT - NAVIGATION_BAR_HEIGHT - udfpsMargin() - textRoom
        placeUdfps(SensorLocation(CENTER_X, sensorBottom - SENSOR_RADIUS, SENSOR_RADIUS))
        return sensorBottom
    }

    private fun layOutLockScreenText(text: CharSequence): IndicationRows =
        layOutRows(text = text, row = Row.LockScreen, navigationBarHeight = NAVIGATION_BAR_HEIGHT)

    private fun lockScreenRow(): TextView = area.requireViewById(Row.LockScreen.id)

    private fun TextView.isScrollingOnOneLine(): Boolean =
        isSingleLine &&
            maxLines == 1 &&
            ellipsize == TextUtils.TruncateAt.MARQUEE &&
            marqueeRepeatLimit == -1 &&
            isHorizontalFadingEdgeEnabled

    private fun TextView.isWrappingOntoTwoLines(): Boolean =
        !isSingleLine &&
            maxLines == 2 &&
            ellipsize == TextUtils.TruncateAt.END &&
            !isHorizontalFadingEdgeEnabled

    private fun TextView.hasMinimumHeight(): Boolean {
        val minimumHeight =
            context.resources.getDimensionPixelSize(R.dimen.keyguard_indication_text_min_height)
        return minHeight == minimumHeight && measuredHeight >= minimumHeight
    }

    private fun placeUdfps(location: SensorLocation?) {
        whenever(deviceEntryIconViewModel.isUdfpsSupported).thenReturn(MutableStateFlow(true))
        whenever(deviceEntryIconViewModel.udfpsLocation).thenReturn(MutableStateFlow(location))
    }

    private fun stockGapBelowRows(): Int =
        context.resources.getDimensionPixelSize(R.dimen.keyguard_indication_margin_bottom)

    private fun udfpsMargin(): Int =
        context.resources.getDimensionPixelSize(R.dimen.keyguard_indication_margin_udfps)

    /** The row that shows the text: the one of the always-on display, or of the lock screen. */
    private enum class Row(val id: Int) {
        Aod(R.id.keyguard_indication_text),
        LockScreen(R.id.keyguard_indication_text_bottom),
    }

    private fun layOutRows(
        text: CharSequence? = null,
        row: Row = Row.Aod,
        navigationBarHeight: Int = 0,
    ): IndicationRows {
        addArea(ConstraintLayout(context, null))
        area.dispatchApplyWindowInsets(
            WindowInsets.Builder()
                .setInsets(
                    WindowInsets.Type.navigationBars(),
                    Insets.of(0, 0, 0, navigationBarHeight),
                )
                .build()
        )
        return showAndLayOut(text = text, row = row)
    }

    private fun addArea(constraintLayout: ConstraintLayout) {
        underTest.addViews(constraintLayout)
        area = constraintLayout.requireViewById(R.id.keyguard_indication_area)
    }

    private fun showAndLayOut(text: CharSequence?, row: Row): IndicationRows {
        Row.entries.forEach { area.requireViewById<TextView>(it.id).isVisible = it == row }
        text?.let { area.requireViewById<TextView>(row.id).text = it }
        return layOutAgain(row = row)
    }

    private fun layOutAgain(row: Row): IndicationRows {
        underTest.applyConstraints(ConstraintSet())
        area.measure(
            MeasureSpec.makeMeasureSpec(PARENT_WIDTH, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(PARENT_HEIGHT, MeasureSpec.AT_MOST),
        )
        area.layout(0, PARENT_HEIGHT - area.measuredHeight, PARENT_WIDTH, PARENT_HEIGHT)
        val visibleRows = area.children.filter { it.isVisible }
        val textView = area.requireViewById<TextView>(row.id)
        val textTop = area.top + textView.top + textView.totalPaddingTop
        return IndicationRows(
            bottom = area.top + visibleRows.last().bottom,
            height = visibleRows.sumOf { it.height },
            textTop = textTop,
            textBottom = textTop + textView.layout.height,
        )
    }

    /** The visible rows and the text of the shown row, in the coordinates of the parent. */
    private data class IndicationRows(
        val bottom: Int,
        val height: Int,
        val textTop: Int,
        val textBottom: Int,
    ) {
        val top: Int = bottom - height
        val gapBelow: Int = PARENT_HEIGHT - bottom
        val textHeight: Int = textBottom - textTop
    }

    private companion object {
        const val PARENT_WIDTH = 1080
        const val PARENT_HEIGHT = 2400
        const val CENTER_X = PARENT_WIDTH / 2
        const val SENSOR_RADIUS = 100
        const val NAVIGATION_BAR_HEIGHT = 63
        const val HALF_LINE = 0.5f
        const val ONE_AND_A_HALF_LINES = 1.5f
        const val LONG_TEXT =
            "Fingerprint not recognized, try again or use your PIN to unlock this device, " +
                "and keep the finger on the sensor until the device unlocks"
    }
}
