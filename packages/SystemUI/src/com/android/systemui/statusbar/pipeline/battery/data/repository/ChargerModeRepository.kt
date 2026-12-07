/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.pipeline.battery.data.repository

import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.utils.coroutines.flow.conflatedCallbackFlow
import custom.health.charging.ChargeLimitMode
import custom.health.charging.ChargeLimitState
import custom.health.charging.IChargeLimitStateCollector
import custom.health.charging.IChargingControlManager
import custom.health.charging.connected.pausesCharger
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/** What the charge limit set the charger to */
sealed interface ChargerMode {
    /** True while the charge limit pauses a cable or pad that stays connected */
    val pausesCharger: Boolean
        get() = false

    /** The charger charges the battery */
    data object Charge : ChargerMode

    /** The charger powers the phone without charging the battery */
    data object Hold : ChargerMode

    /**
     * The phone runs on battery. [pausesCharger] is false where the device cannot read whether a
     * cable or pad is connected.
     */
    data class Drain(override val pausesCharger: Boolean) : ChargerMode
}

/** The mode set by the charge limit, as reported by the charging control service */
interface ChargerModeRepository {
    /**
     * The current mode, or null while it is unknown. That covers a device without a charge limit
     * HAL that reports modes, a HAL that is not running, and a HAL that failed to set the charger.
     */
    val chargerMode: Flow<ChargerMode?>
}

@SysUISingleton
class ChargerModeRepositoryImpl
@Inject
constructor(
    manager: IChargingControlManager?,
    @Background scope: CoroutineScope,
    @Background bgDispatcher: CoroutineDispatcher,
) : ChargerModeRepository {
    override val chargerMode: StateFlow<ChargerMode?> =
        (manager?.chargerModes() ?: emptyFlow())
            .flowOn(bgDispatcher)
            .stateIn(scope, SharingStarted.WhileSubscribed(), null)
}

/** Emits the current mode reported by the charging control service, then each change. */
private fun IChargingControlManager.chargerModes(): Flow<ChargerMode?> = conflatedCallbackFlow {
    val states = limitStateFlow
    val collector =
        object : IChargeLimitStateCollector.Stub() {
            override fun emit(state: ChargeLimitState?) {
                trySend(state?.toChargerMode())
            }
        }
    states.collect(collector)
    awaitClose { states.cancel(collector) }
}

private fun ChargeLimitState.toChargerMode(): ChargerMode? =
    when (mode) {
        ChargeLimitMode.CHARGE -> ChargerMode.Charge
        ChargeLimitMode.HOLD -> ChargerMode.Hold
        ChargeLimitMode.DRAIN -> ChargerMode.Drain(pausesCharger = pausesCharger)
        // A mode added to the service after this build is unknown here.
        else -> null
    }
