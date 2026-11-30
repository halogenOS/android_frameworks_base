/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.globalactions

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.android.internal.statusbar.RebootTarget
import com.android.internal.statusbar.RebootTarget.BuiltInMode
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.plugins.GlobalActions.GlobalActionsManager
import com.android.systemui.res.R
import javax.inject.Inject

data class RestartMode(val target: RebootTarget, val name: String, @DrawableRes val icon: Int)

@SysUISingleton
class RestartModes
@Inject
constructor(
    @Application private val context: Context,
    private val globalActionsManager: GlobalActionsManager,
) {
    fun listOffered(): List<RestartMode> = globalActionsManager.rebootTargets.map(::toRestartMode)

    fun restartInto(mode: RestartMode) {
        globalActionsManager.rebootToTarget(mode.target)
    }

    fun toRestartMode(target: RebootTarget): RestartMode {
        fun builtIn(@StringRes name: Int, @DrawableRes icon: Int) =
            RestartMode(target, context.getString(name), icon)
        return when (target.tag) {
            RebootTarget.device ->
                RestartMode(target, target.device.name, R.drawable.ic_restart_mode_device)
            else ->
                when (target.builtIn) {
                    BuiltInMode.RECOVERY ->
                        builtIn(
                            R.string.global_action_advanced_restart_recovery,
                            R.drawable.ic_restart_mode_recovery,
                        )
                    BuiltInMode.BOOTLOADER ->
                        builtIn(
                            R.string.global_action_advanced_restart_bootloader,
                            R.drawable.ic_restart_mode_bootloader,
                        )
                    BuiltInMode.SIDELOAD ->
                        builtIn(
                            R.string.global_action_advanced_restart_sideload,
                            R.drawable.ic_restart_mode_sideload,
                        )
                    BuiltInMode.FASTBOOTD ->
                        builtIn(
                            R.string.global_action_advanced_restart_fastbootd,
                            R.drawable.ic_restart_mode_fastbootd,
                        )
                    else -> error("No name for built-in restart mode ${target.builtIn}")
                }
        }
    }
}
