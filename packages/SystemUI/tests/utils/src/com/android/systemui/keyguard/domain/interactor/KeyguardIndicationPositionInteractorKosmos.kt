// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: Apache-2.0

package com.android.systemui.keyguard.domain.interactor

import com.android.systemui.deviceentry.domain.interactor.deviceEntryUdfpsInteractor
import com.android.systemui.keyguard.data.repository.keyguardIndicationPositionRepository
import com.android.systemui.kosmos.Kosmos
import com.android.systemui.kosmos.applicationCoroutineScope

val Kosmos.keyguardIndicationPositionInteractor by
    Kosmos.Fixture {
        KeyguardIndicationPositionInteractor(
            applicationScope = applicationCoroutineScope,
            repository = keyguardIndicationPositionRepository,
            deviceEntryUdfpsInteractor = deviceEntryUdfpsInteractor,
        )
    }
