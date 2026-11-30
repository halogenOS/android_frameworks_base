/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.statusbar;

import android.annotation.Nullable;
import android.content.res.Resources;
import android.os.PowerManager;
import android.os.SystemProperties;
import android.util.Slog;

import com.android.internal.R;
import com.android.internal.statusbar.RebootTarget;
import com.android.internal.statusbar.RebootTarget.BuiltInMode;
import com.android.internal.statusbar.RebootTarget.DeviceMode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class RebootTargets {
    private static final String TAG = "RebootTargets";
    // Without dynamic partitions, init restarts into the bootloader for "fastboot":
    // HandlePowerctlMessage, system/core/init/reboot.cpp
    private static final String DYNAMIC_PARTITIONS_PROPERTY = "ro.boot.dynamic_partitions";

    private final Map<RebootTarget, String> mReasons = new LinkedHashMap<>();

    RebootTargets(Resources resources) {
        // The reasons init reads in HandlePowerctlMessage, system/core/init/reboot.cpp
        addBuiltIn(BuiltInMode.RECOVERY, PowerManager.REBOOT_RECOVERY);
        addBuiltIn(BuiltInMode.BOOTLOADER, "bootloader");
        addBuiltIn(BuiltInMode.SIDELOAD, "sideload-auto-reboot");
        addBuiltIn(BuiltInMode.FASTBOOTD, "fastboot");
        addDeviceModes(resources);
        if (!SystemProperties.getBoolean(DYNAMIC_PARTITIONS_PROPERTY, false)) {
            mReasons.remove(RebootTarget.builtIn(BuiltInMode.FASTBOOTD));
        }
    }

    List<RebootTarget> getAll() {
        return List.copyOf(mReasons.keySet());
    }

    @Nullable
    String reasonOf(RebootTarget target) {
        return mReasons.get(target);
    }

    private void addBuiltIn(int mode, String reason) {
        mReasons.put(RebootTarget.builtIn(mode), reason);
    }

    private void addDeviceModes(Resources resources) {
        String[] reasons = resources.getStringArray(R.array.config_additionalRebootTargetReasons);
        String[] names = resources.getStringArray(R.array.config_additionalRebootTargetNames);
        if (reasons.length != names.length) {
            Slog.wtf(TAG, "Leaving out config_additionalRebootTargetReasons: it has "
                    + reasons.length + " items, config_additionalRebootTargetNames has "
                    + names.length);
            return;
        }
        for (int i = 0; i < reasons.length; i++) {
            if (mReasons.containsValue(reasons[i])) {
                Slog.wtf(TAG, "Leaving out " + reasons[i]
                        + " of config_additionalRebootTargetReasons: the list has it already");
                continue;
            }
            DeviceMode mode = new DeviceMode();
            mode.reason = reasons[i];
            mode.name = names[i];
            mReasons.put(RebootTarget.device(mode), mode.reason);
        }
    }
}
