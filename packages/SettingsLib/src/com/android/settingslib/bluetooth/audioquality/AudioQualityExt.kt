/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settingslib.bluetooth.audioquality

import com.android.bluetooth.audioquality.aidl.AudioQuality

/** True when the codec offers levels to choose from, false when its quality is fixed. */
val AudioQuality.isAdjustable: Boolean
    get() = levels.isNotEmpty()

/**
 * True when the user sets the quality of the codec, to one of its levels or to an LDAC bitrate, and
 * false when its quality is fixed.
 */
val AudioQuality.hasUserSetting: Boolean
    get() = isAdjustable || ldac != null

/**
 * Position of the level used by the codec in [AudioQuality.levels], or null while the setting of
 * the codec matches none of its levels.
 */
val AudioQuality.currentLevelIndex: Int?
    get() = currentLevel?.let(levels::indexOf)?.takeIf { it >= 0 }
