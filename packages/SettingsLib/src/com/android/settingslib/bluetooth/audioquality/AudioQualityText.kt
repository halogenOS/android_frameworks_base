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
 * hardware offload" or "Fixed for aptX". The LDAC bitrate comes from
 * [AudioQualityWithReading.encoderBitrateReading]. It shows only the codec name while the codec
 * setting matches none of the levels for that codec, and while the LDAC encoder does not report a
 * bitrate.
 */
fun AudioQualityWithReading.formatSummary(context: Context): String =
    when (val ldac = quality.ldac) {
        null -> quality.formatSummary(context)
        else -> quality.formatSummary(context, ldac.findPlayingQuality(encoderBitrateReading))
    }

/**
 * Formats text for the codec and the level it runs at, such as "AAC · Variable" or "Fixed for
 * aptX". It shows only the codec name while the codec setting matches none of the levels for that
 * codec.
 */
fun AudioQuality.formatSummary(context: Context): String =
    formatSummary(context, currentLevel?.bitrate?.let(PlayingQuality::Bitrate))

/** The quality a codec with a user setting plays at. */
private sealed interface PlayingQuality {
    data class Bitrate(val bitrate: AudioQualityLevel.Bitrate) : PlayingQuality

    data object HardwareOffload : PlayingQuality
}

private fun PlayingQuality.formatLabel(context: Context): String =
    when (this) {
        is PlayingQuality.Bitrate -> bitrate.formatLabel(context)
        PlayingQuality.HardwareOffload ->
            context.getString(R.string.bluetooth_audio_quality_hardware_offload)
    }

private fun AudioQuality.formatSummary(context: Context, playingQuality: PlayingQuality?): String =
    if (hasUserSetting) {
        playingQuality?.let {
            context.getString(
                R.string.bluetooth_audio_quality_codec_and_level,
                codecType.codecName,
                it.formatLabel(context),
            )
        } ?: codecType.codecName
    } else {
        context.getString(R.string.bluetooth_audio_quality_fixed, codecType.codecName)
    }

/**
 * Hardware offload while the phone encodes LDAC in hardware, otherwise the bitrate the software
 * encoder runs at, taken from [reading], or null while the encoder does not report a bitrate.
 */
private fun LdacQuality.findPlayingQuality(reading: EncoderBitrateReading?): PlayingQuality? =
    if (encodedInHardware) {
        PlayingQuality.HardwareOffload
    } else {
        (reading as? EncoderBitrateReading.Running)?.bitrate?.let(PlayingQuality::Bitrate)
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
