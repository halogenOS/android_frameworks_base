/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.systemui.shared.clocks

import android.content.Context
import com.android.systemui.plugins.PluginManager
import com.android.systemui.shared.plugins.PluginEnabler
import com.android.systemui.shared.plugins.PluginManagerImpl
import com.android.systemui.shared.system.UncaughtExceptionPreHandlerManager_Factory
import java.util.concurrent.Executors

/**
 * The plugin manager of an app outside SystemUI that shows lock screen clock faces. Every allowed
 * plugin is enabled, since the enabler that remembers plugin state belongs to SystemUI. A process
 * creates it once.
 */
fun createClockPluginManager(context: Context, allowedPackages: Collection<String>): PluginManager =
    PluginManagerImpl.create(
        context,
        (STOCK_CLOCK_PLUGIN_PACKAGES + allowedPackages).toList(),
        PluginEnabler.AlwaysEnabled(),
        Executors.newSingleThreadExecutor(),
        UncaughtExceptionPreHandlerManager_Factory.create().get(),
    )
