/*
 * Copyright (c) 2010-2026 Belledonne Communications SARL.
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

import android.os.Handler
import android.os.Looper
import android.telecom.CallAudioState
import android.telecom.Connection
import android.telecom.DisconnectCause
import androidx.annotation.AnyThread
import org.linphone.LinphoneApplication.Companion.coreContext
import org.linphone.core.Call
import org.linphone.core.tools.Log
import org.linphone.utils.AudioUtils

class GoogleDialerConnection : Connection() {
    companion object {
        private const val TAG = "[Google Dialer Connection]"
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var call: Call? = null

    @Volatile
    private var finished = false

    @Volatile
    private var pendingAnswer = false

    @Volatile
    private var pendingHangupCause: Int? = null

    fun hasEnded(): Boolean = finished

    init {
        connectionCapabilities = CAPABILITY_HOLD or CAPABILITY_SUPPORT_HOLD or CAPABILITY_MUTE
        audioModeIsVoip = true
    }

    fun bind(call: Call) {
        this.call = call
        val hangupCause = pendingHangupCause
        if (hangupCause != null) {
            pendingHangupCause = null
            hangUp(hangupCause)
            return
        }
        if (pendingAnswer) {
            pendingAnswer = false
            onAnswer()
        }
        onLinphoneState(call, call.state)
    }

    @AnyThread
    fun onLinphoneState(call: Call, state: Call.State?) {
        if (this.call != null && this.call != call) return
        this.call = call
        mainHandler.post {
            if (finished) return@post
            when (state) {
                Call.State.OutgoingInit, Call.State.OutgoingProgress -> setDialing()
                Call.State.OutgoingRinging, Call.State.OutgoingEarlyMedia -> setDialing()
                Call.State.IncomingReceived, Call.State.IncomingEarlyMedia -> setRinging()
                Call.State.Connected, Call.State.StreamsRunning -> setActive()
                Call.State.Pausing, Call.State.Paused, Call.State.PausedByRemote -> setOnHold()
                Call.State.Resuming -> setActive()
                Call.State.End, Call.State.Released -> finish(DisconnectCause.LOCAL, "Call ended")
                Call.State.Error -> finish(DisconnectCause.ERROR, "Call failed")
                else -> {}
            }
        }
    }

    fun failFromTelecom(reason: String) {
        mainHandler.post {
            finish(DisconnectCause.ERROR, reason)
        }
    }

    override fun onAnswer() {
        Log.i("$TAG Answer requested")
        val current = call
        if (current == null) {
            if (pendingHangupCause == null && !finished) {
                Log.i("$TAG Answer arrived before the SIP call was attached")
                pendingAnswer = true
            }
            return
        }
        coreContext.postOnCoreThread {
            try {
                coreContext.answerCall(current)
            } catch (e: Exception) {
                Log.e("$TAG Failed to answer: $e")
                failFromTelecom("Could not answer")
            }
        }
    }

    override fun onReject() {
        Log.i("$TAG Reject requested")
        hangUp(DisconnectCause.REJECTED)
    }

    override fun onDisconnect() {
        Log.i("$TAG Disconnect requested")
        hangUp(DisconnectCause.LOCAL)
    }

    override fun onAbort() {
        Log.i("$TAG Abort requested")
        hangUp(DisconnectCause.CANCELED)
    }

    override fun onHold() {
        Log.i("$TAG Hold requested")
        val current = call ?: return
        coreContext.postOnCoreThread {
            try {
                current.pause()
            } catch (e: Exception) {
                Log.e("$TAG Failed to hold: $e")
            }
        }
    }

    override fun onUnhold() {
        Log.i("$TAG Unhold requested")
        val current = call ?: return
        coreContext.postOnCoreThread {
            try {
                current.resume()
            } catch (e: Exception) {
                Log.e("$TAG Failed to resume: $e")
            }
        }
    }

    override fun onPlayDtmfTone(c: Char) {
        val current = call ?: return
        coreContext.postOnCoreThread {
            try {
                current.sendDtmf(c)
            } catch (e: Exception) {
                Log.e("$TAG Failed to send DTMF: $e")
            }
        }
    }

    override fun onCallAudioStateChanged(state: CallAudioState) {
        coreContext.postOnCoreThread {
            try {
                coreContext.core.isMicEnabled = !state.isMuted
                val current = call ?: return@postOnCoreThread
                when (state.route) {
                    CallAudioState.ROUTE_SPEAKER -> AudioUtils.routeAudioToSpeaker(current)
                    CallAudioState.ROUTE_BLUETOOTH -> AudioUtils.routeAudioToBluetooth(current)
                    CallAudioState.ROUTE_WIRED_HEADSET -> AudioUtils.routeAudioToHeadset(current)
                    CallAudioState.ROUTE_EARPIECE -> AudioUtils.routeAudioToEarpiece(current)
                }
            } catch (e: Exception) {
                Log.e("$TAG Failed to apply audio state: $e")
            }
        }
    }

    private fun hangUp(cause: Int) {
        val current = call
        if (current == null) {
            pendingAnswer = false
            pendingHangupCause = cause
            finish(cause, "Ended")
            return
        }
        coreContext.postOnCoreThread {
            try {
                coreContext.terminateCall(current)
            } catch (e: Exception) {
                Log.e("$TAG Failed to end call: $e")
            }
        }
        finish(cause, "Ended")
    }

    private fun finish(cause: Int, reason: String) {
        if (finished) return
        finished = true
        try {
            setDisconnected(DisconnectCause(cause, reason))
            destroy()
        } catch (e: Exception) {
            Log.e("$TAG Failed to close connection: $e")
        }
        GoogleDialerAccounts.forget(call)
    }
}
