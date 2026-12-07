/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settingslib.bluetooth.audioquality

import android.bluetooth.BluetoothCodecType
import com.android.bluetooth.audioquality.aidl.AudioQuality

/** A codec choice for a headset: Automatic, or one codec that the phone and the headset share. */
sealed interface CodecChoice {
    /** Plays the best codec that the phone and the headset share. */
    data object Automatic : CodecChoice

    /** Plays [codecType] while the headset offers it, and the best shared codec otherwise. */
    data class Codec(val codecType: BluetoothCodecType) : CodecChoice
}

/** The choices for the headset: Automatic first, then [AudioQuality.codecs], best first. */
val AudioQuality.codecChoices: List<CodecChoice>
    get() = listOf(CodecChoice.Automatic) + codecs.map(CodecChoice::Codec)

/** The choice made for the headset, also while the headset does not offer the chosen codec. */
val AudioQuality.chosenCodecChoice: CodecChoice
    get() = chosenCodec?.let(CodecChoice::Codec) ?: CodecChoice.Automatic

/**
 * True when the headset shares more than one codec with the phone, or when a codec is chosen for
 * it, so the user can change or reset the choice.
 */
val AudioQuality.hasCodecChoice: Boolean
    get() = codecs.size > 1 || chosenCodec != null
