/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settingslib.bluetooth.audioquality

import android.content.Context
import com.android.bluetooth.audioquality.aidl.AudioQuality
import com.android.bluetooth.audioquality.aidl.AudioQualityLevel
import com.android.bluetooth.audioquality.aidl.EncoderBitrateReading
import com.android.bluetooth.audioquality.aidl.LdacQuality
import com.android.settingslib.R
import kotlin.math.roundToInt

private const val BITS_PER_KILOBIT = 1000

/**
 * Formats text for the codec and the quality it plays at, such as "LDAC · 990 kbps", "LDAC ·
 * hardware offload" or "Fixed for aptX". It shows the codec alone while the setting of the codec
 * matches none of its levels, and while the LDAC encoder reports no bitrate.
 */
fun AudioQuality.formatSummary(context: Context): String =
    if (hasUserSetting) {
        formatPlayingQuality(context)?.let {
            context.getString(
                R.string.bluetooth_audio_quality_codec_and_level,
                codecType.codecName,
                it,
            )
        } ?: codecType.codecName
    } else {
        context.getString(R.string.bluetooth_audio_quality_fixed, codecType.codecName)
    }

/** The quality the codec plays at: the LDAC encoder reading, or the level the codec runs at. */
private fun AudioQuality.formatPlayingQuality(context: Context): String? =
    when (val ldac = ldac) {
        null -> currentLevel?.formatLabel(context)
        else -> ldac.formatPlayingQuality(context)
    }

/**
 * "hardware offload" while the phone encodes LDAC in hardware, otherwise the bitrate the software
 * encoder runs at, or null while it reports none.
 */
private fun LdacQuality.formatPlayingQuality(context: Context): String? =
    if (encodedInHardware) {
        context.getString(R.string.bluetooth_audio_quality_hardware_offload)
    } else {
        (encoderBitrate as? EncoderBitrateReading.Running)?.bitrate?.formatLabel(context)
    }

/** Formats the label of the level from its bitrate. */
fun AudioQualityLevel.formatLabel(context: Context): String = bitrate.formatLabel(context)

/**
 * Formats the bitrate: a fixed bitrate rounded to the nearest kbps, such as "660 kbps", or
 * "Variable" or "Adaptive".
 */
fun AudioQualityLevel.Bitrate.formatLabel(context: Context): String =
    when (this) {
        is AudioQualityLevel.Bitrate.Fixed ->
            context.getString(R.string.bluetooth_audio_quality_kbps, kbps)
        AudioQualityLevel.Bitrate.Variable ->
            context.getString(R.string.bluetooth_audio_quality_variable)
        AudioQualityLevel.Bitrate.Adaptive ->
            context.getString(R.string.bluetooth_audio_quality_adaptive)
    }

/** This bitrate rounded to the nearest kbps. */
val AudioQualityLevel.Bitrate.Fixed.kbps: Int
    get() = (bitsPerSecond.toDouble() / BITS_PER_KILOBIT).roundToInt()

/**
 * Reads [text] as a positive whole number of kbps, such as "1200", or returns null when it is not
 * one or does not fit a fixed bitrate.
 */
fun parseKbpsBitrate(text: CharSequence): AudioQualityLevel.Bitrate.Fixed? =
    text
        .toString()
        .toIntOrNull()
        ?.takeIf { kbps -> kbps in 1..Int.MAX_VALUE / BITS_PER_KILOBIT }
        ?.let { kbps -> AudioQualityLevel.Bitrate.Fixed(bitsPerSecond = kbps * BITS_PER_KILOBIT) }
