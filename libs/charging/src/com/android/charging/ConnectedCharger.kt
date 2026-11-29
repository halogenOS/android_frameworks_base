/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.charging

import android.os.BatteryManager
import custom.health.charging.ChargeLimitMode
import custom.health.charging.ChargeLimitState

/** The battery state shows no charger while the charge limit pauses it. */
val ChargeLimitState?.pausesCharger: Boolean
    get() = this != null && mode == ChargeLimitMode.DRAIN && chargerPresent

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
 * Callers synchronize access with their own lock.
 */
class ConnectedCharger {
    private var powered = false
    private var pluggedIn: ChargerKind? = null
    private var lastPoweredBy: ChargerKind? = null
    private var chargeLimitState: ChargeLimitState? = null

    fun onBatteryChanged(powered: Boolean, pluggedIn: ChargerKind?) {
        this.powered = powered
        this.pluggedIn = pluggedIn
        if (powered) lastPoweredBy = pluggedIn
    }

    fun onChargeLimitStateChanged(state: ChargeLimitState?) {
        chargeLimitState = state
        if (!isConnected) lastPoweredBy = null
    }

    val isPaused: Boolean
        get() = chargeLimitState.pausesCharger

    val isConnected: Boolean
        get() = chargerCountsAsConnected(powered, chargerPaused = isPaused)

    val isWirelessConnected: Boolean
        get() = isConnected && (if (powered) pluggedIn else lastPoweredBy) == ChargerKind.WIRELESS

    override fun toString() =
        "ConnectedCharger(powered=$powered, pluggedIn=$pluggedIn, lastPoweredBy=$lastPoweredBy, " +
            "paused=$isPaused)"
}
