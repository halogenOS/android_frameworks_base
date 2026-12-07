/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package custom.health.charging.connected

import android.os.BatteryManager
import custom.health.charging.ChargeLimitMode
import custom.health.charging.ChargeLimitState

/** The battery state shows no charger while the charge limit pauses it. */
val ChargeLimitState?.pausesCharger: Boolean
    get() = this != null && mode == ChargeLimitMode.DRAIN && chargerPresent

private val ChargeLimitState?.resumesCharger: Boolean
    get() = this != null && mode != ChargeLimitMode.DRAIN

fun chargerCountsAsConnected(powered: Boolean, chargerPaused: Boolean): Boolean =
    powered || chargerPaused

enum class ChargerKind {
    WIRED,
    WIRELESS;

    companion object {
        /** The kind behind a plug type of the battery state, or null for none or an unknown one */
        @JvmStatic
        fun ofPlugType(plugType: Int): ChargerKind? =
            when (plugType) {
                BatteryManager.BATTERY_PLUGGED_AC,
                BatteryManager.BATTERY_PLUGGED_USB,
                BatteryManager.BATTERY_PLUGGED_DOCK -> WIRED
                BatteryManager.BATTERY_PLUGGED_WIRELESS -> WIRELESS
                else -> null
            }
    }
}

/**
 * A paused charger counts as wireless when the charger that last powered the device was wireless.
 *
 * The charge limit reports that it resumed a paused charger before the battery state shows that
 * charger again, so the resumed charger counts as connected until the next battery state.
 *
 * Callers synchronize access with their own lock.
 */
class ConnectedCharger {
    private var powered = false
    private var pluggedIn: ChargerKind? = null
    private var lastPoweredBy: ChargerKind? = null
    private var chargeLimitState: ChargeLimitState? = null
    private var resumedChargerAwaitsBatteryState = false

    fun onBatteryChanged(powered: Boolean, pluggedIn: ChargerKind?) {
        this.powered = powered
        this.pluggedIn = pluggedIn
        resumedChargerAwaitsBatteryState = false
        if (powered) lastPoweredBy = pluggedIn
    }

    fun onChargeLimitStateChanged(state: ChargeLimitState?) {
        resumedChargerAwaitsBatteryState =
            !powered && (isPaused || resumedChargerAwaitsBatteryState) && state.resumesCharger
        chargeLimitState = state
        if (!isConnected) lastPoweredBy = null
    }

    val isPaused: Boolean
        get() = chargeLimitState.pausesCharger

    val isConnected: Boolean
        get() =
            chargerCountsAsConnected(powered, chargerPaused = isPaused) ||
                resumedChargerAwaitsBatteryState

    val isWirelessConnected: Boolean
        get() = isConnected && (if (powered) pluggedIn else lastPoweredBy) == ChargerKind.WIRELESS

    override fun toString() =
        "ConnectedCharger(powered=$powered, pluggedIn=$pluggedIn, lastPoweredBy=$lastPoweredBy, " +
            "paused=$isPaused, resumedChargerAwaitsBatteryState=$resumedChargerAwaitsBatteryState)"
}
