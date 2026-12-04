/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settingslib.bluetooth.audioquality

import com.android.bluetooth.audioquality.aidl.AudioQuality
import com.android.bluetooth.audioquality.aidl.EncoderBitrateReading

/**
 * The audio quality reported for a headset, with the LDAC bitrate the phone encodes at for it.
 *
 * @property encoderBitrateReading the latest LDAC encoder reading for the headset, or null while
 *   the service does not report one
 */
data class AudioQualityWithReading(
    val quality: AudioQuality,
    val encoderBitrateReading: EncoderBitrateReading?,
)
