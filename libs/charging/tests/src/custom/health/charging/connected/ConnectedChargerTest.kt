/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package custom.health.charging.connected

import com.google.common.truth.Truth.assertThat
import custom.health.charging.ChargeLimitMode
import custom.health.charging.ChargeLimitState
import org.junit.Test

class ConnectedChargerTest {

    private fun chargeLimitState(mode: Int, chargerPresent: Boolean = false) =
        ChargeLimitState().also {
            it.mode = mode
            it.chargerPresent = chargerPresent
        }

    private val paused = chargeLimitState(ChargeLimitMode.DRAIN, chargerPresent = true)
    private val pausedWithoutCharger = chargeLimitState(ChargeLimitMode.DRAIN)
    private val charging = chargeLimitState(ChargeLimitMode.CHARGE)

    private fun pausedWirelessCharger() =
        ConnectedCharger().apply {
            onBatteryChanged(powered = true, pluggedIn = ChargerKind.WIRELESS)
            onChargeLimitStateChanged(paused)
            onBatteryChanged(powered = false, pluggedIn = null)
        }

    @Test
    fun resumedChargerStaysConnectedUntilTheBatteryStateShowsIt() {
        val charger = pausedWirelessCharger()

        charger.onChargeLimitStateChanged(charging)
        assertThat(charger.isConnected).isTrue()
        assertThat(charger.isWirelessConnected).isTrue()

        charger.onBatteryChanged(powered = true, pluggedIn = ChargerKind.WIRELESS)
        assertThat(charger.isConnected).isTrue()
        assertThat(charger.isWirelessConnected).isTrue()
    }

    @Test
    fun resumedChargerDisconnectsWhenTheBatteryStateShowsNoCharger() {
        val charger = pausedWirelessCharger()
        charger.onChargeLimitStateChanged(charging)

        charger.onBatteryChanged(powered = false, pluggedIn = null)

        assertThat(charger.isConnected).isFalse()
    }

    @Test
    fun chargerRemovedDuringThePauseDisconnectsAtOnce() {
        val charger = pausedWirelessCharger()

        charger.onChargeLimitStateChanged(pausedWithoutCharger)

        assertThat(charger.isConnected).isFalse()
    }

    @Test
    fun unknownChargeLimitStateAfterThePauseDisconnects() {
        val charger = pausedWirelessCharger()

        charger.onChargeLimitStateChanged(null)

        assertThat(charger.isConnected).isFalse()
    }

    @Test
    fun chargingModeWithoutAPausedChargerConnectsNothing() {
        val charger = ConnectedCharger()

        charger.onChargeLimitStateChanged(charging)

        assertThat(charger.isConnected).isFalse()
    }
}
