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

import android.view.View.MeasureSpec
import android.view.ViewGroup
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
import com.android.systemui.shared.customization.data.SensorLocation
import com.android.systemui.statusbar.KeyguardIndicationController
import com.android.systemui.util.mockito.whenever
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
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

    private fun layOutRows(text: CharSequence? = null, row: Row = Row.Aod): IndicationRows {
        val constraintLayout = ConstraintLayout(context, null)
        underTest.addViews(constraintLayout)
        underTest.applyConstraints(ConstraintSet())
        val area =
            constraintLayout.requireViewById<KeyguardIndicationArea>(R.id.keyguard_indication_area)
        Row.entries.forEach { area.requireViewById<TextView>(it.id).isVisible = it == row }
        val textView = area.requireViewById<TextView>(row.id)
        text?.let { textView.text = it }
        area.measure(
            MeasureSpec.makeMeasureSpec(PARENT_WIDTH, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(PARENT_HEIGHT, MeasureSpec.AT_MOST),
        )
        val rowsHeight = area.children.filter { it.isVisible }.sumOf { it.measuredHeight }
        val gapBelow = area.measuredHeight - rowsHeight
        val bottom = PARENT_HEIGHT - gapBelow
        val textTop = bottom - rowsHeight + textView.totalPaddingTop
        return IndicationRows(
            bottom = bottom,
            height = rowsHeight,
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
    }
}
