// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: Apache-2.0

package com.android.systemui.keyguard.data.repository

import com.android.systemui.kosmos.Kosmos
import com.android.systemui.util.settings.data.repository.userAwareSecureSettingsRepository

val Kosmos.keyguardIndicationPositionRepository by
    Kosmos.Fixture {
        KeyguardIndicationPositionRepository(
            secureSettingsRepository = userAwareSecureSettingsRepository
        )
    }
