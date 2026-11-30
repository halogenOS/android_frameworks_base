/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.globalactions

import android.os.UserManager
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import com.android.systemui.plugins.GlobalActions.GlobalActionsManager
import com.android.systemui.res.R
import com.android.systemui.settings.UserTracker
import com.android.systemui.statusbar.phone.SystemUIDialog
import javax.inject.Inject

class RestartModeSheet
@Inject
constructor(
    private val dialogFactory: SystemUIDialog.Factory,
    private val restartModes: RestartModes,
    private val globalActionsManager: GlobalActionsManager,
    private val userManager: UserManager,
    private val userTracker: UserTracker,
) {
    fun show() {
        val sheet = dialogFactory.create()
        val rows = LinearLayout(sheet.context).apply { orientation = LinearLayout.VERTICAL }
        fun addRow(@DrawableRes icon: Int, name: CharSequence, onTap: () -> Unit) =
            rows.addRestartModeRow(icon, name) {
                sheet.dismiss()
                onTap()
            }

        if (!isSafeBootRestricted()) {
            addRow(
                R.drawable.ic_restart_mode_safe_mode,
                sheet.context.getString(R.string.global_action_advanced_restart_safe_mode),
            ) {
                globalActionsManager.reboot(true)
            }
        }
        restartModes.listOffered().forEach { mode ->
            addRow(mode.icon, mode.name) { confirmRestart(mode) }
        }

        sheet.setTitle(R.string.global_action_advanced_restart_title)
        sheet.setView(rows)
        sheet.setShowForAllUsers(true)
        sheet.show()
    }

    private fun confirmRestart(mode: RestartMode) =
        dialogFactory.create().run {
            setTitle(
                context.getString(R.string.global_action_advanced_restart_confirm_title, mode.name)
            )
            setNegativeButton(android.R.string.cancel, null)
            setPositiveButton(com.android.internal.R.string.global_action_restart) { _, _ ->
                restartModes.restartInto(mode)
            }
            setShowForAllUsers(true)
            show()
        }

    private fun isSafeBootRestricted(): Boolean =
        userManager.hasUserRestrictionForUser(
            UserManager.DISALLOW_SAFE_BOOT,
            userTracker.userHandle,
        )
}

private fun ViewGroup.addRestartModeRow(
    @DrawableRes icon: Int,
    name: CharSequence,
    onTap: () -> Unit,
) {
    val row = LayoutInflater.from(context).inflate(R.layout.restart_mode_row, this, false)
    row.requireViewById<ImageView>(android.R.id.icon).setImageResource(icon)
    row.requireViewById<TextView>(android.R.id.text1).text = name
    row.setOnClickListener { onTap() }
    addView(row)
}
