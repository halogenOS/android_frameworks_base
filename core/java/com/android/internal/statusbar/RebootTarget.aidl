/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.internal.statusbar;

@JavaDerive(equals = true, toString = true)
union RebootTarget {
    @Backing(type = "int")
    enum BuiltInMode {
        RECOVERY,
        BOOTLOADER,
        SIDELOAD,
        FASTBOOTD,
    }

    @JavaDerive(equals = true, toString = true)
    parcelable DeviceMode {
        String reason;
        String name;
    }

    DeviceMode device;
    BuiltInMode builtIn;
}
