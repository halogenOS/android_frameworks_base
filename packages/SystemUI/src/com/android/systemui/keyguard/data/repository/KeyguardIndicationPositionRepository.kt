// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: Apache-2.0

package com.android.systemui.keyguard.data.repository

import android.provider.Settings.Secure.LOCK_SCREEN_INDICATION_ABOVE_UDFPS
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.shared.settings.data.repository.SecureSettingsRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

@SysUISingleton
class KeyguardIndicationPositionRepository
@Inject
constructor(secureSettingsRepository: SecureSettingsRepository) {
    val isAboveUdfpsChosen: Flow<Boolean> =
        secureSettingsRepository.boolSetting(LOCK_SCREEN_INDICATION_ABOVE_UDFPS, false)
}
