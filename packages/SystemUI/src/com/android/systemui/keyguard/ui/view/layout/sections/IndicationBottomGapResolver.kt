// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: Apache-2.0

package com.android.systemui.keyguard.ui.view.layout.sections

import android.content.Context
import com.android.systemui.keyguard.domain.interactor.KeyguardIndicationPositionInteractor
import com.android.systemui.keyguard.ui.view.KeyguardIndicationArea.BottomGap
import com.android.systemui.keyguard.ui.viewmodel.DeviceEntryIconViewModel
import com.android.systemui.res.R
import com.android.systemui.shade.ShadeDisplayAware
import dagger.Lazy
import javax.inject.Inject

class IndicationBottomGapResolver
@Inject
constructor(
    @ShadeDisplayAware private val context: Context,
    private val deviceEntryIconViewModel: Lazy<DeviceEntryIconViewModel>,
    private val indicationPositionInteractor: KeyguardIndicationPositionInteractor,
) {
    operator fun invoke(): BottomGap {
        val maximum =
            context.resources.getDimensionPixelSize(R.dimen.keyguard_indication_margin_bottom)
        val udfpsLocation =
            deviceEntryIconViewModel
                .get()
                .takeIf { it.isUdfpsSupported.value }
                ?.udfpsLocation
                ?.value ?: return BottomGap.Fixed(height = maximum)
        val udfpsIcon = DefaultDeviceEntrySection.udfpsIconRect(udfpsLocation)
        val udfpsMargin =
            context.resources.getDimensionPixelSize(R.dimen.keyguard_indication_margin_udfps)
        return if (indicationPositionInteractor.isAboveUdfps.value) {
            BottomGap.RowsAbove(rowsBottomInParent = udfpsIcon.top - udfpsMargin)
        } else {
            BottomGap.RowsBelow(
                maximum = maximum,
                rowsTopLimitInParent = udfpsIcon.bottom + udfpsMargin,
            )
        }
    }
}
