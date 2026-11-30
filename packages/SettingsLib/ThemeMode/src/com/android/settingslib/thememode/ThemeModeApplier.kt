// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: Apache-2.0

package com.android.settingslib.thememode

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map

class ThemeModeApplier(private val apply: suspend (ThemeMode) -> ThemeModeResult) {
    private val requestedMode = MutableStateFlow<ThemeMode?>(null)
    private val lastFailure = MutableStateFlow<ThemeModeFailure?>(null)

    val failure: StateFlow<ThemeModeFailure?> = lastFailure.asStateFlow()

    val isApplying: Flow<Boolean> = requestedMode.map { it != null }.distinctUntilChanged()

    fun request(mode: ThemeMode) {
        requestedMode.value = mode
    }

    suspend fun applyRequestedModes() {
        try {
            requestedMode.filterNotNull().collect { mode ->
                lastFailure.value = apply(mode) as? ThemeModeFailure
                requestedMode.compareAndSet(mode, null)
            }
        } finally {
            requestedMode.value = null
        }
    }
}
