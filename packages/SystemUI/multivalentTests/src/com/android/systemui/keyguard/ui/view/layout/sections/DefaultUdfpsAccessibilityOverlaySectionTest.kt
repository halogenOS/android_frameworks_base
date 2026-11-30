// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: Apache-2.0

package com.android.systemui.keyguard.ui.view.layout.sections

import android.view.View.MeasureSpec
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintSet
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.systemui.SysuiTestCase
import com.android.systemui.deviceentry.ui.viewmodel.DeviceEntryUdfpsAccessibilityOverlayViewModel
import com.android.systemui.keyguard.domain.interactor.KeyguardIndicationPositionInteractor
import com.android.systemui.keyguard.domain.interactor.KeyguardTouchHandlingInteractor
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
class DefaultUdfpsAccessibilityOverlaySectionTest : SysuiTestCase() {

    @Mock private lateinit var overlayViewModel: DeviceEntryUdfpsAccessibilityOverlayViewModel
    @Mock private lateinit var keyguardTouchHandlingInteractor: KeyguardTouchHandlingInteractor
    @Mock private lateinit var deviceEntryIconViewModel: DeviceEntryIconViewModel
    @Mock private lateinit var indicationPositionInteractor: KeyguardIndicationPositionInteractor
    @Mock private lateinit var keyguardIndicationAreaViewModel: KeyguardIndicationAreaViewModel
    @Mock private lateinit var indicationController: KeyguardIndicationController

    private val isAboveUdfps = MutableStateFlow(false)

    private lateinit var resolveBottomGap: IndicationBottomGapResolver
    private lateinit var underTest: DefaultUdfpsAccessibilityOverlaySection

    @Before
    fun setup() {
        MockitoAnnotations.initMocks(this)
        whenever(indicationPositionInteractor.isAboveUdfps).thenReturn(isAboveUdfps)
        whenever(deviceEntryIconViewModel.isUdfpsSupported).thenReturn(MutableStateFlow(true))
        whenever(deviceEntryIconViewModel.udfpsLocation)
            .thenReturn(
                MutableStateFlow(
                    SensorLocation(
                        naturalCenterX = CENTER_X,
                        naturalCenterY = SENSOR_TOP + SENSOR_RADIUS,
                        naturalRadius = SENSOR_RADIUS,
                    )
                )
            )
        resolveBottomGap =
            IndicationBottomGapResolver(
                context,
                { deviceEntryIconViewModel },
                indicationPositionInteractor,
            )
        underTest =
            DefaultUdfpsAccessibilityOverlaySection(
                context,
                overlayViewModel,
                keyguardTouchHandlingInteractor,
                resolveBottomGap,
            )
    }

    @Test
    fun belowChosen_overlayEndsAtIndicationAreaTop() {
        val overlay = applyOverlayConstraints()

        assertThat(overlay.topToBottom).isEqualTo(R.id.udfps_accessibility_overlay_top_guideline)
        assertThat(overlay.bottomToTop).isEqualTo(R.id.keyguard_indication_area)
        assertThat(overlay.bottomToBottom).isEqualTo(ConstraintSet.UNSET)
    }

    @Test
    fun aboveChosen_overlayStartsWhereRowsEndAndReachesParentBottom() {
        isAboveUdfps.value = true
        val rowsBottom = measureIndicationRowsBottom()

        val overlay = applyOverlayConstraints()

        assertThat(overlay.topToTop).isEqualTo(ConstraintSet.PARENT_ID)
        assertThat(overlay.topMargin).isEqualTo(rowsBottom)
        assertThat(overlay.bottomToBottom).isEqualTo(ConstraintSet.PARENT_ID)
        assertThat(overlay.bottomToTop).isEqualTo(ConstraintSet.UNSET)
    }

    @Test
    fun aboveChosen_noSensorLocation_overlayEndsAtIndicationAreaTop() {
        whenever(deviceEntryIconViewModel.udfpsLocation).thenReturn(MutableStateFlow(null))
        isAboveUdfps.value = true

        val overlay = applyOverlayConstraints()

        assertThat(overlay.topToBottom).isEqualTo(R.id.udfps_accessibility_overlay_top_guideline)
        assertThat(overlay.bottomToTop).isEqualTo(R.id.keyguard_indication_area)
        assertThat(overlay.bottomToBottom).isEqualTo(ConstraintSet.UNSET)
    }

    private fun applyOverlayConstraints(): ConstraintSet.Layout {
        val constraintSet = ConstraintSet()
        underTest.applyConstraints(constraintSet)
        return constraintSet.getConstraint(R.id.udfps_accessibility_overlay).layout
    }

    private fun measureIndicationRowsBottom(): Int {
        val indicationSection =
            DefaultIndicationAreaSection(
                context,
                keyguardIndicationAreaViewModel,
                indicationController,
                resolveBottomGap,
            )
        val constraintLayout = ConstraintLayout(context, null)
        indicationSection.addViews(constraintLayout)
        indicationSection.applyConstraints(ConstraintSet())
        val area =
            constraintLayout.requireViewById<KeyguardIndicationArea>(R.id.keyguard_indication_area)
        area.measure(
            MeasureSpec.makeMeasureSpec(PARENT_WIDTH, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(PARENT_HEIGHT, MeasureSpec.AT_MOST),
        )
        val rowsHeight = area.children.filter { it.isVisible }.sumOf { it.measuredHeight }
        return PARENT_HEIGHT - area.measuredHeight + rowsHeight
    }

    private companion object {
        const val PARENT_WIDTH = 1080
        const val PARENT_HEIGHT = 2400
        const val CENTER_X = PARENT_WIDTH / 2
        const val SENSOR_RADIUS = 100
        const val SENSOR_TOP = PARENT_HEIGHT * 3 / 4
    }
}
