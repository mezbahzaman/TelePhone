/*
 * Copyright (c) 2010-2023 Belledonne Communications SARL.
 *
 * This file is part of linphone-android
 * (see https://www.linphone.org).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.linphone.telecom

import android.telecom.DisconnectCause
import androidx.annotation.WorkerThread
import androidx.core.telecom.CallAttributesCompat
import androidx.core.telecom.CallControlResult
import androidx.core.telecom.CallControlScope
import androidx.core.telecom.CallEndpointCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.linphone.LinphoneApplication.Companion.coreContext
import org.linphone.LinphoneApplication.Companion.corePreferences
import org.linphone.core.AudioDevice
import org.linphone.core.Call
import org.linphone.core.CallListenerStub
import org.linphone.core.Reason
import org.linphone.core.tools.Log
import org.linphone.utils.AudioUtils
import org.linphone.utils.Event
import org.linphone.utils.LinphoneUtils

class TelecomCallControlCallback(
    private val call: Call,
    private val callControl: CallControlScope,
    private val scope: CoroutineScope
) {
    companion object {
        private const val TAG = "[Telecom Call Control Callback]"
    }

    private var mutedByTelecomManager = false

    @Volatile
    private var availableEndpoints: List<CallEndpointCompat> = emptyList()

    @Volatile
    private var currentEndpointType: Int = CallEndpointCompat.TYPE_UNKNOWN

    @Volatile
    private var firstEndpointReceived = false

    @Volatile
    private var endpointRequestInFlight = false

    @Volatile
    private var pendingAudioDeviceType: AudioDevice.Type? = null

    private val callListener = object : CallListenerStub() {
        @WorkerThread
        override fun onAudioDeviceChanged(call: Call, audioDevice: AudioDevice) {
            Log.i("$TAG Call audio device changed to [${audioDevice.deviceName} (${audioDevice.type})]")
            syncAudioRouteToTelecom(audioDevice.type)
        }

        @WorkerThread
        override fun onStateChanged(call: Call, state: Call.State?, message: String) {
            Log.i("$TAG Call [${call.remoteAddress.asStringUriOnly()}] state changed [$state]")
            if (state == Call.State.Connected) {
                if (call.dir == Call.Dir.Incoming) {
                    answerCall()
                } else {
                    scope.launch {
                        Log.i("$TAG Setting call active")
                        val result = callControl.setActive()
                        if (result is CallControlResult.Error) {
                            Log.e("$TAG Failed to set call control active: $result")
                        }
                    }
                }
            } else if (state == Call.State.End) {
                callEnded()
            } else if (state == Call.State.Error) {
                callError(message)
            } else if (state == Call.State.Pausing) {
                scope.launch {
                    Log.i("$TAG Pausing call")
                    val result = callControl.setInactive()
                    if (result is CallControlResult.Error) {
                        Log.e("$TAG Failed to set call control inactive: $result")
                    }
                }
            } else if (state == Call.State.Resuming) {
                scope.launch {
                    Log.i("$TAG Resuming call")
                    val result = callControl.setActive()
                    if (result is CallControlResult.Error) {
                        Log.e("$TAG Failed to set call control active: $result")
                    }
                }
            }
        }
    }

    init {
        // NEVER CALL ANY METHOD FROM callControl OBJECT IN HERE!
        Log.i("$TAG Created callback for call")
        coreContext.postOnCoreThread {
            call.addListener(callListener)
        }
    }

    fun onCallControlCallbackSet() {
        Log.i(
            "$TAG Callback have been set for call, Telecom call ID is [${callControl.getCallId()}]"
        )

        coreContext.postOnCoreThread {
            val state = call.state
            Log.i("$TAG Call state currently is [$state]")
            when (state) {
                Call.State.Connected, Call.State.StreamsRunning -> answerCall()
                Call.State.End -> callEnded()
                Call.State.Error -> callError("")
                Call.State.Released -> callEnded()
                else -> {} // doing nothing
            }
        }

        callControl.availableEndpoints.onEach { list ->
            availableEndpoints = list
            Log.i("$TAG New available audio endpoints list with [${list.size}] endpoint(s)")
            for (endpoint in list) {
                Log.i(
                    "$TAG Available audio endpoint [${endpoint.name}] with type [${endpointTypeToString(endpoint.type)}]"
                )
            }

            if (firstEndpointReceived) {
                coreContext.postOnCoreThread {
                    val audioDevice = call.outputAudioDevice
                    if (audioDevice != null) {
                        syncAudioRouteToTelecom(audioDevice.type)
                    }
                }
            }
        }.launchIn(scope)

        callControl.currentCallEndpoint.onEach { endpoint ->
            Log.i(
                "$TAG Android requests us to use [${endpoint.name}] audio endpoint with type [${endpointTypeToString(endpoint.type)}]"
            )
            currentEndpointType = endpoint.type
            if (!firstEndpointReceived) {
                firstEndpointReceived = true
                Log.i(
                    "$TAG Initial system audio endpoint, keeping Linphone audio route and syncing Telecom with it"
                )
                coreContext.postOnCoreThread {
                    val audioDevice = call.outputAudioDevice
                    if (audioDevice != null) {
                        syncAudioRouteToTelecom(audioDevice.type)
                    }
                }
                return@onEach
            }

            val route = routeForEndpointType(endpoint.type)
            if (route == null) {
                Log.w(
                    "$TAG System audio endpoint type [${endpointTypeToString(endpoint.type)}] doesn't match any Linphone audio device type, ignoring it"
                )
                return@onEach
            }

            coreContext.postOnCoreThread {
                val currentDevice = call.outputAudioDevice
                if (currentDevice != null && route.contains(currentDevice.type)) {
                    Log.i(
                        "$TAG Linphone is already using [${currentDevice.type}] output audio device, no route change needed"
                    )
                    return@postOnCoreThread
                }

                Log.i(
                    "$TAG Applying system audio endpoint [${endpoint.name}] route [$route] to Linphone call"
                )
                if (!AudioUtils.applyAudioRouteChangeInLinphone(call, route)) {
                    Log.w("$TAG Failed to apply audio route change, trying again in 200ms")
                    coreContext.postOnCoreThreadDelayed({
                        if (!AudioUtils.applyAudioRouteChangeInLinphone(call, route)) {
                            Log.e("$TAG Failed to apply audio route change after retry")
                            val audioDevice = call.outputAudioDevice
                            if (audioDevice != null) {
                                syncAudioRouteToTelecom(audioDevice.type)
                            }
                        }
                    }, 200)
                }
            }
        }.launchIn(scope)

        callControl.isMuted.onEach { muted ->
            coreContext.postOnCoreThread {
                val callState = call.state
                Log.i(
                    "$TAG We're asked to [${if (muted) "mute" else "unmute"}] the call in state [$callState]"
                )
                // Only follow un-mute requests for not outgoing calls (such as joining a conference muted)
                // and if connected to Android Auto that has a way to let user mute/unmute from the car directly
                // or if we muted the call previously following Telecom Manager request.
                if (muted || mutedByTelecomManager || (!LinphoneUtils.isCallOutgoing(callState, false) && coreContext.isConnectedToAndroidAuto)) {
                    mutedByTelecomManager = muted
                    call.microphoneMuted = muted
                    coreContext.refreshMicrophoneMuteStateEvent.postValue(Event(true))
                } else {
                    if (coreContext.isConnectedToAndroidAuto) {
                        Log.w(
                            "$TAG Not following unmute request because call is in state [$callState]"
                        )
                    } else {
                        Log.w(
                            "$TAG Not following unmute request because user isn't connected to Android Auto and call is in state [$callState]"
                        )
                    }
                }
            }
        }.launchIn(scope)
    }

    @WorkerThread
    private fun syncAudioRouteToTelecom(audioDeviceType: AudioDevice.Type) {
        val endpointType = endpointTypeForAudioDeviceType(audioDeviceType)
        if (endpointType == CallEndpointCompat.TYPE_UNKNOWN) {
            Log.w(
                "$TAG No system audio endpoint matches Linphone audio device type [$audioDeviceType], not syncing"
            )
            return
        }
        if (currentEndpointType == endpointType) {
            Log.i(
                "$TAG System audio endpoint already matches Linphone audio device type [$audioDeviceType], no sync needed"
            )
            return
        }

        val endpoint = availableEndpoints.find { it.type == endpointType }
        if (endpoint == null) {
            Log.w(
                "$TAG No available system audio endpoint with type [${endpointTypeToString(endpointType)}] to match Linphone audio device type [$audioDeviceType]"
            )
            return
        }

        val state = call.state
        if (state == Call.State.End || state == Call.State.Released || state == Call.State.Error) {
            return
        }

        if (endpointRequestInFlight) {
            Log.i(
                "$TAG An audio endpoint change request is already in flight, remembering [$audioDeviceType] for next sync"
            )
            pendingAudioDeviceType = audioDeviceType
            return
        }

        endpointRequestInFlight = true
        scope.launch {
            try {
                Log.i(
                    "$TAG Asking Telecom to use [${endpoint.name}] audio endpoint with type [${endpointTypeToString(endpoint.type)}] to match Linphone route"
                )
                val result = callControl.requestEndpointChange(endpoint)
                if (result is CallControlResult.Error) {
                    Log.w(
                        "$TAG Failed to request audio endpoint change to [${endpoint.name}]: $result"
                    )
                } else {
                    Log.i("$TAG Audio endpoint change request to [${endpoint.name}] succeeded")
                }
            } catch (e: Exception) {
                Log.e("$TAG Exception while requesting audio endpoint change: $e")
            } finally {
                endpointRequestInFlight = false
                val pending = pendingAudioDeviceType
                pendingAudioDeviceType = null
                if (pending != null) {
                    coreContext.postOnCoreThread {
                        syncAudioRouteToTelecom(pending)
                    }
                }
            }
        }
    }

    private fun routeForEndpointType(type: Int): List<AudioDevice.Type>? {
        return when (type) {
            CallEndpointCompat.TYPE_EARPIECE -> arrayListOf(AudioDevice.Type.Earpiece)
            CallEndpointCompat.TYPE_SPEAKER -> arrayListOf(AudioDevice.Type.Speaker)
            CallEndpointCompat.TYPE_BLUETOOTH -> arrayListOf(
                AudioDevice.Type.Bluetooth,
                AudioDevice.Type.HearingAid
            )
            CallEndpointCompat.TYPE_WIRED_HEADSET -> arrayListOf(
                AudioDevice.Type.Headphones,
                AudioDevice.Type.Headset
            )
            else -> null
        }
    }

    private fun endpointTypeForAudioDeviceType(type: AudioDevice.Type): Int {
        return when (type) {
            AudioDevice.Type.Earpiece -> CallEndpointCompat.TYPE_EARPIECE
            AudioDevice.Type.Speaker -> CallEndpointCompat.TYPE_SPEAKER
            AudioDevice.Type.Bluetooth, AudioDevice.Type.HearingAid ->
                CallEndpointCompat.TYPE_BLUETOOTH
            AudioDevice.Type.Headphones, AudioDevice.Type.Headset ->
                CallEndpointCompat.TYPE_WIRED_HEADSET
            else -> CallEndpointCompat.TYPE_UNKNOWN
        }
    }

    private fun answerCall() {
        val isVideo = LinphoneUtils.isVideoEnabled(call)
        val type = if (isVideo) {
            CallAttributesCompat.CALL_TYPE_VIDEO_CALL
        } else {
            CallAttributesCompat.CALL_TYPE_AUDIO_CALL
        }
        scope.launch {
            Log.i("$TAG Answering [${if (isVideo) "video" else "audio"}] call")
            val result = callControl.answer(type)
            if (result is CallControlResult.Error) {
                Log.e("$TAG Failed to answer call control: $result")
            }
        }

        if (isVideo && corePreferences.routeAudioToSpeakerWhenVideoIsEnabled) {
            Log.i("$TAG Answering video call, routing audio to speaker")
            AudioUtils.routeAudioToSpeaker(call)
        }
    }

    private fun callEnded() {
        val reason = call.reason
        val direction = call.dir
        scope.launch {
            val disconnectCause = when (reason) {
                Reason.NotAnswered -> DisconnectCause.REMOTE
                Reason.Declined -> DisconnectCause.REJECTED
                Reason.Busy -> {
                    if (direction == Call.Dir.Incoming) {
                        DisconnectCause.MISSED
                    } else {
                        DisconnectCause.BUSY
                    }
                }
                else -> DisconnectCause.LOCAL
            }
            Log.i("$TAG Disconnecting [${if (direction == Call.Dir.Incoming)"incoming" else "outgoing"}] call with cause [${disconnectCauseToString(disconnectCause)}] because it has ended with reason [$reason]")
            try {
                val result = callControl.disconnect(DisconnectCause(disconnectCause))
                if (result is CallControlResult.Error) {
                    Log.e("$TAG Failed to disconnect call control: $result")
                }
            } catch (ise: IllegalArgumentException) {
                Log.e("$TAG Couldn't disconnect call control with cause [${disconnectCauseToString(disconnectCause)}]: $ise")
            }
        }
    }

    private fun callError(message: String) {
        val reason = call.reason
        scope.launch {
            // For some reason DisconnectCause.ERROR or DisconnectCause.BUSY triggers an IllegalArgumentException with following message
            // Valid DisconnectCause codes are limited to [DisconnectCause.LOCAL, DisconnectCause.REMOTE, DisconnectCause.MISSED, or DisconnectCause.REJECTED]
            val disconnectCause = DisconnectCause.REJECTED
            Log.w("$TAG Disconnecting call with cause [${disconnectCauseToString(disconnectCause)}] due to error [$message] and reason [$reason]")
            try {
                val result = callControl.disconnect(DisconnectCause(disconnectCause))
                if (result is CallControlResult.Error) {
                    Log.e("$TAG Failed to disconnect call control: $result")
                }
            } catch (ise: IllegalArgumentException) {
                Log.e("$TAG Couldn't disconnect call control with cause [${disconnectCauseToString(disconnectCause)}]: $ise")
            }
        }
    }

    private fun disconnectCauseToString(cause: Int): String {
        return when (cause) {
            DisconnectCause.UNKNOWN -> "UNKNOWN"
            DisconnectCause.ERROR -> "ERROR"
            DisconnectCause.LOCAL -> "LOCAL"
            DisconnectCause.REMOTE -> "REMOTE"
            DisconnectCause.CANCELED -> "CANCELED"
            DisconnectCause.MISSED -> "MISSED"
            DisconnectCause.REJECTED -> "REJECTED"
            DisconnectCause.BUSY -> "BUSY"
            DisconnectCause.RESTRICTED -> "RESTRICTED"
            DisconnectCause.OTHER -> "OTHER"
            DisconnectCause.CONNECTION_MANAGER_NOT_SUPPORTED -> "CONNECTION_MANAGER_NOT_SUPPORTED"
            DisconnectCause.ANSWERED_ELSEWHERE -> "ANSWERED_ELSEWHERE"
            DisconnectCause.CALL_PULLED -> "CALL_PULLED"
            else -> "UNEXPECTED: $cause"
        }
    }

    private fun endpointTypeToString(type: Int): String {
        return when (type) {
            CallEndpointCompat.TYPE_UNKNOWN -> "UNKNOWN"
            CallEndpointCompat.TYPE_EARPIECE -> "EARPIECE"
            CallEndpointCompat.TYPE_BLUETOOTH -> "BLUETOOTH"
            CallEndpointCompat.TYPE_WIRED_HEADSET -> "WIRED HEADSET"
            CallEndpointCompat.TYPE_SPEAKER -> "SPEAKER"
            CallEndpointCompat.TYPE_STREAMING -> "STREAMING"
            else -> "UNEXPECTED: $type"
        }
    }
}
