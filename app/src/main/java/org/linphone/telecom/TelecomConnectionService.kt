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

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.DisconnectCause
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import org.linphone.LinphoneApplication.Companion.coreContext
import org.linphone.core.GlobalState
import org.linphone.core.tools.Log

class TelecomConnectionService : ConnectionService() {
    companion object {
        private const val TAG = "[Telecom Connection Service]"
        private const val CORE_WAIT_MS = 50L
        private const val CORE_WAIT_ATTEMPTS = 160
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreateOutgoingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest
    ): Connection {
        val uri = request.address
        Log.i("$TAG Received request with URI [$uri] account [${request.accountHandle?.id}]")

        if (GoogleDialerAccounts.isCallingAccount(request.accountHandle)) {
            return createManagedOutgoing(request.accountHandle, uri)
        }

        // Existing connection-manager path: start the SIP call in the app and
        // let Telecom drop this placeholder connection.
        if (uri.toString().startsWith("tel:")) {
            Log.w("$TAG Uri is using tel: scheme, aborting Linphone call")
            return Connection.createCanceledConnection()
        }

        if (!coreContext.isReady()) {
            Log.e("$TAG Core is not ready, aborting connection-manager call")
            return Connection.createCanceledConnection()
        }

        if (coreContext.core.callsNb == 0) {
            val address = coreContext.core.interpretUrl(uri.toString(), true)
            if (address != null) {
                Log.i("$TAG Starting call to [${address.asStringUriOnly()}]")
                coreContext.startCall(address = address, skipNetworkReachabilityTest = true)
                // Required here to show activity in case notification times out
                // or if confirmation notification is disabled in settings
                coreContext.showCallActivity()
            } else {
                Log.e("$TAG Failed to parse [$uri] as a SIP address!")
            }
        } else {
            Log.w("$TAG At least another call exists, do nothing")
        }

        return Connection.createCanceledConnection()
    }

    override fun onCreateIncomingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest
    ): Connection {
        if (!GoogleDialerAccounts.isCallingAccount(request.accountHandle)) {
            Log.w("$TAG Incoming connection is not for a SIP calling account")
            return Connection.createFailedConnection(DisconnectCause(DisconnectCause.ERROR))
        }

        val connection = GoogleDialerConnection()
        val extras = request.extras ?: Bundle()
        connection.setInitialized()
        connection.setRinging()
        request.address?.let {
            connection.setAddress(it, TelecomManager.PRESENTATION_ALLOWED)
        }

        whenCoreReady(0, connection) {
            coreContext.postOnCoreThread {
                val call = GoogleDialerAccounts.attachIncoming(connection, extras)
                if (call == null) {
                    connection.failFromTelecom("Incoming call is no longer ringing")
                } else {
                    val displayName = call.remoteAddress.displayName ?: call.remoteAddress.username
                    mainHandler.post {
                        connection.setCallerDisplayName(
                            displayName,
                            TelecomManager.PRESENTATION_ALLOWED
                        )
                    }
                }
            }
        }
        return connection
    }

    override fun onCreateOutgoingConnectionFailed(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest
    ) {
        Log.e("$TAG Outgoing connection failed for [${request.address}]")
    }

    override fun onCreateIncomingConnectionFailed(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest
    ) {
        Log.e("$TAG Incoming connection failed for [${request.address}]")
        val key = request.extras?.getString(GoogleDialerAccounts.EXTRA_CALL_KEY)
            ?: request.extras?.getBundle(TelecomManager.EXTRA_INCOMING_CALL_EXTRAS)
                ?.getString(GoogleDialerAccounts.EXTRA_CALL_KEY)
        if (key == null || !coreContext.isReady()) return
        coreContext.postOnCoreThread { core ->
            val call = core.calls.firstOrNull { GoogleDialerAccounts.callKey(it) == key }
                ?: core.calls.firstOrNull {
                    GoogleDialerAccounts.owns(it) && org.linphone.utils.LinphoneUtils.isCallIncoming(it.state)
                }
            if (call != null) {
                Log.w("$TAG Declining incoming call because the system dialer could not show it")
                coreContext.terminateCall(call)
                GoogleDialerAccounts.forget(call)
            }
        }
    }

    private fun createManagedOutgoing(
        handle: PhoneAccountHandle?,
        uri: Uri?
    ): Connection {
        val connection = GoogleDialerConnection()
        connection.setInitialized()
        connection.setDialing()
        if (uri != null) {
            connection.setAddress(uri, TelecomManager.PRESENTATION_ALLOWED)
        }
        GoogleDialerAccounts.beginOutgoing(connection)
        whenCoreReady(0, connection) {
            GoogleDialerAccounts.placeOutgoing(connection, handle, uri)
        }
        return connection
    }

    private fun whenCoreReady(
        attempt: Int,
        connection: GoogleDialerConnection,
        block: () -> Unit
    ) {
        val ready = try {
            coreContext.isReady() && coreContext.core.globalState == GlobalState.On
        } catch (e: Exception) {
            false
        }
        if (ready) {
            block()
            return
        }
        if (attempt >= CORE_WAIT_ATTEMPTS) {
            Log.e("$TAG Core did not start in time")
            GoogleDialerAccounts.finishOutgoing()
            connection.failFromTelecom("The phone service is not ready")
            return
        }
        mainHandler.postDelayed({
            whenCoreReady(attempt + 1, connection, block)
        }, CORE_WAIT_MS)
    }
}
