/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settingslib.bluetooth.audioquality

import android.content.Context
import com.android.bluetooth.audioquality.aidl.AudioQuality
import com.android.settingslib.R

/**
 * Formats the codec choice made for the headset with the codec it plays: "Automatic · LDAC", the
 * chosen codec such as "AAC", or "LDAC not available · using AAC" while the headset does not offer
 * the chosen codec. While the headset is not connected, the codec it plays is the best of
 * [AudioQuality.codecs], since [AudioQuality.codecType] is the codec of the last connection.
 */
fun AudioQuality.formatCodecChoiceSummary(context: Context): String {
    val playedCodec = if (isConnected) codecType else codecs.firstOrNull()
    return when (val choice = chosenCodecChoice) {
        CodecChoice.Automatic ->
            playedCodec?.let {
                context.getString(R.string.bluetooth_codec_automatic_summary, it.codecName)
            } ?: context.getString(R.string.bluetooth_codec_automatic)
        is CodecChoice.Codec ->
            if (playedCodec != null && isChosenCodecUnavailable && playedCodec != choice.codecType) {
                context.getString(
                    R.string.bluetooth_codec_unavailable_summary,
                    choice.codecType.codecName,
                    playedCodec.codecName,
                )
            } else {
                choice.codecType.codecName
            }
    }
}

/**
 * Formats the label of [choice]: the codec name such as "AAC", or "Automatic (LDAC)" with the best
 * of [AudioQuality.codecs], and "Automatic" while there are none.
 */
fun AudioQuality.formatCodecChoiceLabel(context: Context, choice: CodecChoice): String =
    when (choice) {
        CodecChoice.Automatic ->
            codecs.firstOrNull()?.let {
                context.getString(R.string.bluetooth_codec_automatic_with_codec, it.codecName)
            } ?: context.getString(R.string.bluetooth_codec_automatic)
        is CodecChoice.Codec -> choice.codecType.codecName
    }
