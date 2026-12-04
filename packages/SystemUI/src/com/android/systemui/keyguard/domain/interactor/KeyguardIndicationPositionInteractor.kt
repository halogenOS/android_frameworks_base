// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: Apache-2.0

package com.android.systemui.keyguard.domain.interactor

import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.deviceentry.domain.interactor.DeviceEntryUdfpsInteractor
import com.android.systemui.keyguard.data.repository.KeyguardIndicationPositionRepository
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

@SysUISingleton
class KeyguardIndicationPositionInteractor
@Inject
constructor(
    @Application applicationScope: CoroutineScope,
    repository: KeyguardIndicationPositionRepository,
    deviceEntryUdfpsInteractor: DeviceEntryUdfpsInteractor,
) {
    val isAboveUdfps: StateFlow<Boolean> =
        combine(repository.isAboveUdfpsChosen, deviceEntryUdfpsInteractor.isUdfpsSupported) {
                isAboveUdfpsChosen,
                isUdfpsSupported ->
                isAboveUdfpsChosen && isUdfpsSupported
            }
            .stateIn(applicationScope, SharingStarted.Eagerly, initialValue = false)
}
