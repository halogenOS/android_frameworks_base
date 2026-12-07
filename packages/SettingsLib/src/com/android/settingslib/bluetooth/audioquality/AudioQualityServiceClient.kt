/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settingslib.bluetooth.audioquality

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothCodecType
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothStatusCodes
import android.content.AttributionSource
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.RemoteException
import android.util.Log
import com.android.bluetooth.audioquality.aidl.AudioQuality
import com.android.bluetooth.audioquality.aidl.AudioQualityCall
import com.android.bluetooth.audioquality.aidl.AudioQualityLevel
import com.android.bluetooth.audioquality.aidl.AudioQualityServiceBinding
import com.android.bluetooth.audioquality.aidl.AudioQualityServiceCall
import com.android.bluetooth.audioquality.aidl.EncoderBitrateReading
import com.android.bluetooth.audioquality.aidl.IAudioQuality
import com.android.bluetooth.audioquality.aidl.IAudioQualityCollector
import com.android.bluetooth.audioquality.aidl.IEncoderBitrateCollector
import com.android.bluetooth.audioquality.aidl.ISendQueueCollector
import com.android.bluetooth.audioquality.aidl.LdacBitrate
import com.android.bluetooth.audioquality.aidl.SendQueueReading
import com.android.bluetooth.audioquality.aidl.callService
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

private const val TAG = "AudioQualityServiceClient"

/**
 * Client of the audio quality service of the Bluetooth app. While Bluetooth is on and a flow of
 * this client is collected, the client binds the service as the current user, the user the
 * Bluetooth stack runs in. Every flow of the client uses that one binding, and the flows for one
 * device share one collector in the service.
 *
 * @param scope the scope in which the binding and the shared flows run while they are collected
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AudioQualityServiceClient(private val context: Context, private val scope: CoroutineScope) {
    /** The service while Bluetooth is on and the binding is connected, and null otherwise. */
    private val service: StateFlow<IAudioQuality?> =
        context
            .bluetoothOnFlow()
            .flatMapLatest { isOn -> if (isOn) context.audioQualityServiceFlow() else flowOf(null) }
            .flowOn(Dispatchers.Default)
            .stateIn(scope, SharingStarted.WhileSubscribed(), initialValue = null)

    private val qualityFlows = ConcurrentHashMap<BluetoothDevice, SharedFlow<AudioQuality?>>()

    private val encoderBitrateFlows =
        ConcurrentHashMap<BluetoothDevice, SharedFlow<EncoderBitrateReading?>>()

    private val sendQueueFlows = ConcurrentHashMap<BluetoothDevice, SharedFlow<SendQueueReading?>>()

    /**
     * [Flow] of the audio quality reported for [device]: the current quality first, then every
     * change. While [device] is not connected, the quality comes from the last connection, with
     * [AudioQuality.isConnected] false. It sends null while the stack has neither an A2DP codec
     * status for [device] from a connection nor a stored one, while Bluetooth is off, and while the
     * service is not connected.
     */
    fun qualityFlow(device: BluetoothDevice): Flow<AudioQuality?> =
        shareForDevice(qualityFlows, device) { it.qualityFlow(device, context.attributionSource) }

    /**
     * [Flow] of the LDAC bitrate the phone encodes at for [device]: the latest reading first, then
     * each new reading. It sends null while Bluetooth is off and while the service is not
     * connected.
     */
    fun encoderBitrateFlow(device: BluetoothDevice): Flow<EncoderBitrateReading?> =
        shareForDevice(encoderBitrateFlows, device) {
            it.encoderBitrateFlow(device, context.attributionSource)
        }

    /**
     * [Flow] of the audio quality reported for [device] with the LDAC bitrate the phone encodes at
     * for it, combined from [qualityFlow] and [encoderBitrateFlow], so a new reading does not send
     * the quality across binder again. It sends null while [qualityFlow] sends null.
     */
    fun qualityWithReadingFlow(device: BluetoothDevice): Flow<AudioQualityWithReading?> =
        combine(qualityFlow(device), encoderBitrateFlow(device)) { quality, encoderBitrateReading ->
            quality?.let { AudioQualityWithReading(it, encoderBitrateReading) }
        }

    /**
     * [Flow] of the send queue readings for [device]: the latest reading first, then the reading of
     * each new window. It sends null while the phone does not encode audio in software for
     * [device], while Bluetooth is off, and while the service is not connected.
     */
    fun sendQueueFlow(device: BluetoothDevice): Flow<SendQueueReading?> =
        shareForDevice(sendQueueFlows, device) {
            it.sendQueueFlow(device, context.attributionSource)
        }

    /**
     * Sets [device] to [level]. The screens show the level reported by the stack, so after a
     * failure they still show the level used before.
     */
    fun setLevel(device: BluetoothDevice, level: AudioQualityLevel) =
        callService("setLevel") { it.setLevel(device, level, context.attributionSource) }

    /**
     * Makes [choice] for [device]. The Bluetooth stack stores it for the headset and applies it on
     * every connection. The screens show the choice reported by the stack, so after a failure they
     * still show the choice made before.
     */
    fun setCodec(device: BluetoothDevice, choice: CodecChoice) =
        callService("setCodec") {
            it.setCodec(device, choice.toChosenCodec(), context.attributionSource)
        }

    /**
     * Sets the LDAC bitrate of [device] to [bitrate], and returns the BluetoothStatusCodes value
     * from the service. A software encoder that runs for [device] applies the bitrate to the
     * packets it sends from the next one on, hardware offload applies it when the next stream
     * starts, and the flow for [device] emits the quality with it.
     */
    suspend fun setLdacBitrate(
        device: BluetoothDevice,
        bitrate: LdacBitrate,
    ): AudioQualityCall<Int> =
        withContext(Dispatchers.Default) {
            callService("setLdacBitrate") {
                it.setLdacBitrate(device, bitrate, context.attributionSource)
            }
        }

    /**
     * Sets for every headset whether the phone encodes [codecType] in hardware offload. The screens
     * show the choice reported by the stack, so after a failure they still show the choice made
     * before.
     */
    fun setCodecOffloaded(codecType: BluetoothCodecType, offloaded: Boolean) =
        callService("setCodecOffloaded") {
            it.setCodecOffloaded(codecType, offloaded, context.attributionSource)
        }

    /**
     * The flow in [flows] for [device], made once: it collects [remoteFlow] of the connected
     * service for every collector together, and sends null while the service is not connected.
     */
    private fun <T> shareForDevice(
        flows: ConcurrentHashMap<BluetoothDevice, SharedFlow<T?>>,
        device: BluetoothDevice,
        remoteFlow: (IAudioQuality) -> Flow<T?>,
    ): Flow<T?> =
        flows.computeIfAbsent(device) {
            service
                .flatMapLatest { it?.let(remoteFlow) ?: flowOf(null) }
                .flowOn(Dispatchers.Default)
                .shareIn(
                    scope,
                    SharingStarted.WhileSubscribed(replayExpirationMillis = 0),
                    replay = 1,
                )
        }

    /**
     * Makes [call], which returns a BluetoothStatusCodes value, to the connected service, logs each
     * outcome other than SUCCESS, and returns the outcome.
     */
    private fun callService(
        method: String,
        call: AudioQualityServiceCall<Int>,
    ): AudioQualityCall<Int> =
        service.value.callService(call).also {
            when (it) {
                is AudioQualityCall.Returned ->
                    if (it.value != BluetoothStatusCodes.SUCCESS) {
                        Log.w(TAG, "$method returned status ${it.value}")
                    }
                AudioQualityCall.NotConnected -> Log.w(TAG, "$method: the service is not connected")
                is AudioQualityCall.Failed -> Log.w(TAG, "$method failed", it.error)
            }
        }
}

/** [Flow] of whether Bluetooth is on, the only state in which the audio quality service runs. */
private fun Context.bluetoothOnFlow(): Flow<Boolean> =
    callbackFlow {
            val receiver =
                object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) {
                        trySend(
                            intent.getIntExtra(
                                BluetoothAdapter.EXTRA_STATE,
                                BluetoothAdapter.ERROR,
                            ) == BluetoothAdapter.STATE_ON
                        )
                    }
                }
            registerReceiver(receiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
            trySend(getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true)
            awaitClose { unregisterReceiver(receiver) }
        }
        .distinctUntilChanged()

/** [Flow] of the service while the binding is connected, and of null while it is not. */
private fun Context.audioQualityServiceFlow(): Flow<IAudioQuality?> = callbackFlow {
    val binding = AudioQualityServiceBinding(this@audioQualityServiceFlow) { trySend(it) }
    if (!binding.bind()) {
        send(null)
    }
    awaitClose { binding.unbind() }
}

/** A collector that receives values from a flow of the service until [cancel]. */
private fun interface CollectorRegistration {
    @Throws(RemoteException::class) fun cancel()
}

/**
 * [Flow] of the audio quality the service reports for [device]. It sends null while the Bluetooth
 * stack does not allow the caller, and when the call fails.
 */
private fun IAudioQuality.qualityFlow(
    device: BluetoothDevice,
    attributionSource: AttributionSource,
): Flow<AudioQuality?> =
    remoteFlow("quality", device) { service, send ->
        val collector =
            object : IAudioQualityCollector.Stub() {
                override fun emit(quality: AudioQuality?) {
                    send(quality)
                }
            }
        service.getQualityFlow(device, attributionSource)?.let { flow ->
            flow.collect(collector)
            CollectorRegistration { flow.cancel(collector) }
        }
    }

/**
 * [Flow] of the LDAC bitrate the service reports for [device]. It sends null while the Bluetooth
 * stack does not allow the caller, and when the call fails.
 */
private fun IAudioQuality.encoderBitrateFlow(
    device: BluetoothDevice,
    attributionSource: AttributionSource,
): Flow<EncoderBitrateReading?> =
    remoteFlow("encoder bitrate", device) { service, send ->
        val collector =
            object : IEncoderBitrateCollector.Stub() {
                override fun emit(reading: EncoderBitrateReading?) {
                    send(reading)
                }
            }
        service.getEncoderBitrateFlow(device, attributionSource)?.let { flow ->
            flow.collect(collector)
            CollectorRegistration { flow.cancel(collector) }
        }
    }

/**
 * [Flow] of the send queue readings the service reports for [device]. It sends null while the
 * Bluetooth stack does not allow the caller, and when the call fails.
 */
private fun IAudioQuality.sendQueueFlow(
    device: BluetoothDevice,
    attributionSource: AttributionSource,
): Flow<SendQueueReading?> =
    remoteFlow("send queue", device) { service, send ->
        val collector =
            object : ISendQueueCollector.Stub() {
                override fun emit(reading: SendQueueReading?) {
                    send(reading)
                }
            }
        service.getSendQueueFlow(device, attributionSource)?.let { flow ->
            flow.collect(collector)
            CollectorRegistration { flow.cancel(collector) }
        }
    }

/**
 * [Flow] of the values a flow of this service sends for [device] to the collector that [register]
 * makes and registers with [send] as its receiver. It sends null when [register] returns null
 * because the Bluetooth stack does not allow the caller, and when the call fails.
 *
 * @param subject what the values are, for the log
 */
private fun <T> IAudioQuality.remoteFlow(
    subject: String,
    device: BluetoothDevice,
    register: (service: IAudioQuality, send: (T?) -> Unit) -> CollectorRegistration?,
): Flow<T?> = callbackFlow {
    val result = this@remoteFlow.callService { register(it) { value -> trySend(value) } }
    val registration =
        when (result) {
            is AudioQualityCall.Returned -> result.value
            AudioQualityCall.NotConnected -> null
            is AudioQualityCall.Failed -> {
                Log.w(TAG, "Collecting the $subject for $device failed", result.error)
                null
            }
        }
    if (registration == null) {
        send(null)
    }
    awaitClose {
        try {
            registration?.cancel()
        } catch (e: RemoteException) {
            Log.w(TAG, "Cancelling the collector for $device failed", e)
        }
    }
}

/** The chosen codec that [IAudioQuality.setCodec] expects for this choice: null for Automatic. */
private fun CodecChoice.toChosenCodec(): BluetoothCodecType? =
    when (this) {
        CodecChoice.Automatic -> null
        is CodecChoice.Codec -> codecType
    }
