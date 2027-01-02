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

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.annotation.AnyThread
import androidx.annotation.WorkerThread
import androidx.core.net.toUri
import androidx.core.text.isDigitsOnly
import java.util.concurrent.ConcurrentHashMap
import org.linphone.LinphoneApplication.Companion.coreContext
import org.linphone.LinphoneApplication.Companion.corePreferences
import org.linphone.R
import org.linphone.core.Account
import org.linphone.core.Call
import org.linphone.core.Core
import org.linphone.core.CoreListenerStub
import org.linphone.core.tools.Log
import org.linphone.utils.LinphoneUtils

/**
 * Publishes one managed calling account per SIP account so the system dialer
 * can offer them beside the SIM accounts.
 *
 * Calls started inside the app keep using the existing CallsManager path.
 * Only calls owned by these accounts are handled by [TelecomConnectionService].
 */
object GoogleDialerAccounts {
    private const val TAG = "[Google Dialer Accounts]"
    private const val HANDLE_PREFIX = "calling:"
    private const val PREFS = "google_dialer_accounts"
    private const val PREF_IDS = "handle_ids"
    const val EXTRA_CALL_KEY = "org.linphone.telecom.CALL_KEY"

    private val ownedCallKeys = ConcurrentHashMap.newKeySet<String>()
    private val connections = ConcurrentHashMap<String, GoogleDialerConnection>()

    @Volatile
    var placingOutgoing: Boolean = false
        private set

    @Volatile
    private var pendingOutgoing: GoogleDialerConnection? = null

    private val coreListener = object : CoreListenerStub() {
        @WorkerThread
        override fun onCallStateChanged(
            core: Core,
            call: Call,
            state: Call.State?,
            message: String
        ) {
            if (state == Call.State.IncomingReceived || state == Call.State.IncomingEarlyMedia) {
                reportIncoming(call)
            }
            connectionFor(call)?.onLinphoneState(call, state)
            if (state == Call.State.End || state == Call.State.Error || state == Call.State.Released) {
                forget(call)
            }
            SwitchToTelePhoneOverlay.refresh()
        }

        @WorkerThread
        override fun onAccountRegistrationStateChanged(
            core: Core,
            account: Account,
            state: org.linphone.core.RegistrationState?,
            message: String
        ) {
            sync(core)
        }
    }

    @WorkerThread
    fun onCoreStarted(core: Core) {
        try {
            sync(core)
            core.addListener(coreListener)
            SwitchToTelePhoneOverlay.refresh()
        } catch (e: Exception) {
            Log.e("$TAG Failed to start calling-account sync: $e")
        }
    }

    @WorkerThread
    fun onCoreStopped(core: Core) {
        try {
            core.removeListener(coreListener)
        } catch (e: Exception) {
            Log.e("$TAG Failed to remove calling-account listener: $e")
        }
        SwitchToTelePhoneOverlay.hide()
    }

    @WorkerThread
    fun sync(core: Core) {
        val context = coreContext.context
        val telecom = telecomManager(context) ?: return
        val component = ComponentName(context, TelecomConnectionService::class.java)
        val currentIds = linkedSetOf<String>()

        for (account in core.accountList) {
            val identity = account.params.identityAddress ?: continue
            val handleId = handleId(account)
            currentIds.add(handleId)
            val handle = PhoneAccountHandle(component, handleId)
            val label = labelFor(account)
            // Keep the Google Dialer entry minimal: only the account display name and app icon.
            // Address, subscription address and short description expose the SIP URI there.
            // Use a circular, transparent-cornered icon so Google Dialer shows a round badge
            // beside the SIM cards instead of a square frame.
            val phoneAccount = PhoneAccount.builder(handle, label)
                .setIcon(TelePhoneAccountIcons.createRoundedPhoneAccountIcon(context))
                .setCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER)
                .setHighlightColor(context.getColor(R.color.main1_500))
                .setSupportedUriSchemes(listOf(PhoneAccount.SCHEME_TEL, PhoneAccount.SCHEME_SIP))
                .build()
            try {
                telecom.registerPhoneAccount(phoneAccount)
                Log.i("$TAG Registered calling account [$label] as [$handleId]")
            } catch (e: Exception) {
                Log.e("$TAG Failed to register calling account [$label]: $e")
            }
        }

        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val previous = prefs.getStringSet(PREF_IDS, emptySet()).orEmpty()
        for (staleId in previous - currentIds) {
            try {
                telecom.unregisterPhoneAccount(PhoneAccountHandle(component, staleId))
                Log.i("$TAG Unregistered stale calling account [$staleId]")
            } catch (e: Exception) {
                Log.e("$TAG Failed to unregister calling account [$staleId]: $e")
            }
        }
        prefs.edit().putStringSet(PREF_IDS, currentIds).apply()
    }

    @AnyThread
    fun isCallingAccount(handle: PhoneAccountHandle?): Boolean {
        return handle?.id?.startsWith(HANDLE_PREFIX) == true
    }

    @AnyThread
    fun owns(call: Call): Boolean {
        return ownedCallKeys.contains(callKey(call))
    }

    /**
     * Calls placed or answered through a system calling account stay on the
     * phone app's call screen. The Linphone call screen must not take over.
     */
    @AnyThread
    fun usesSystemCallUi(call: Call): Boolean {
        if (owns(call)) return true
        return placingOutgoing && call.dir == Call.Dir.Outgoing
    }

    @AnyThread
    fun hasSystemCallUi(): Boolean {
        return placingOutgoing || ownedCallKeys.isNotEmpty()
    }

    fun openSystemDialer(context: Context) {
        try {
            val telecom = context.getSystemService(TelecomManager::class.java)
            val dialerPackage = telecom?.defaultDialerPackage
            val intent = dialerPackage?.let { context.packageManager.getLaunchIntentForPackage(it) }
                ?: Intent(Intent.ACTION_DIAL)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e("$TAG Failed to return to the system dialer: $e")
        }
    }

    @AnyThread
    fun callKey(call: Call): String {
        return System.identityHashCode(call).toString()
    }

    @WorkerThread
    fun findAccount(core: Core, handle: PhoneAccountHandle?): Account? {
        if (handle == null) return null
        return core.accountList.find { handleId(it) == handle.id }
    }

    @WorkerThread
    fun resolveAddress(core: Core, account: Account, uri: Uri): org.linphone.core.Address? {
        val raw = uri.schemeSpecificPart?.trim().orEmpty().ifEmpty { uri.toString() }
        return try {
            if (uri.scheme == PhoneAccount.SCHEME_TEL || uri.scheme == "tel") {
                val normalized = account.normalizePhoneNumber(raw) ?: raw
                core.interpretUrl(
                    normalized,
                    account.params.useInternationalPrefixForCallsAndChats
                ) ?: core.interpretUrl(raw, true)
            } else {
                core.interpretUrl(uri.toString(), false)
                    ?: core.interpretUrl(raw, false)
            }
        } catch (e: Exception) {
            Log.e("$TAG Failed to resolve [$uri]: $e")
            null
        }
    }

    @WorkerThread
    fun reportIncoming(call: Call): Boolean {
        if (owns(call)) return true
        if (corePreferences.autoAnswerEnabled) {
            Log.i("$TAG Auto-answer is on, leaving incoming call on the existing path")
            return false
        }
        if (!LinphoneUtils.isCallIncoming(call.state)) return false

        val context = coreContext.context
        val telecom = telecomManager(context) ?: return false
        val account = accountForIncoming(call) ?: return false
        val handle = PhoneAccountHandle(
            ComponentName(context, TelecomConnectionService::class.java),
            handleId(account)
        )

        val enabled = try {
            telecom.getPhoneAccount(handle)?.isEnabled == true
        } catch (e: SecurityException) {
            Log.w("$TAG Can't read calling account state, phone permission missing: $e")
            false
        } catch (e: Exception) {
            Log.e("$TAG Failed to read calling account state: $e")
            false
        }
        if (!enabled) {
            Log.i("$TAG Calling account [${handle.id}] is not enabled, keeping the app incoming UI")
            return false
        }

        val remote = call.remoteAddress
        val username = remote.username.orEmpty()
        val incomingAddress = if (username.startsWith("+") || username.isDigitsOnly()) {
            "tel:$username".toUri()
        } else {
            remote.asStringUriOnly().toUri()
        }
        val extras = Bundle()
        extras.putParcelable(TelecomManager.EXTRA_INCOMING_CALL_ADDRESS, incomingAddress)
        val incomingExtras = Bundle()
        incomingExtras.putString(EXTRA_CALL_KEY, callKey(call))
        extras.putBundle(TelecomManager.EXTRA_INCOMING_CALL_EXTRAS, incomingExtras)

        return try {
            ownedCallKeys.add(callKey(call))
            telecom.addNewIncomingCall(handle, extras)
            Log.i("$TAG Reported incoming call [${remote.asStringUriOnly()}] to the system dialer")
            true
        } catch (e: Exception) {
            ownedCallKeys.remove(callKey(call))
            Log.e("$TAG System dialer rejected incoming call, keeping the app incoming UI: $e")
            false
        }
    }

    fun beginOutgoing(connection: GoogleDialerConnection) {
        placingOutgoing = true
        pendingOutgoing = connection
        SwitchToTelePhoneOverlay.refresh()
    }

    fun finishOutgoing() {
        placingOutgoing = false
        pendingOutgoing = null
        SwitchToTelePhoneOverlay.refresh()
    }

    @WorkerThread
    fun placeOutgoing(
        connection: GoogleDialerConnection,
        handle: PhoneAccountHandle?,
        address: Uri?
    ) {
        coreContext.postOnCoreThread { core ->
            try {
                if (address == null) {
                    finishOutgoing()
                    connection.failFromTelecom("Missing destination")
                    return@postOnCoreThread
                }
                val account = findAccount(core, handle)
                if (account == null) {
                    finishOutgoing()
                    connection.failFromTelecom("No SIP account matches this calling account")
                    return@postOnCoreThread
                }
                val remote = resolveAddress(core, account, address)
                if (remote == null) {
                    finishOutgoing()
                    connection.failFromTelecom("Could not read the number")
                    return@postOnCoreThread
                }

                beginOutgoing(connection)
                val before = core.calls.map { callKey(it) }.toSet()
                coreContext.startCall(
                    address = remote,
                    localAddress = account.params.identityAddress,
                    skipNetworkReachabilityTest = true
                )
                val call = core.calls.firstOrNull { callKey(it) !in before }
                if (call == null) {
                    finishOutgoing()
                    connection.failFromTelecom("The call did not start")
                    return@postOnCoreThread
                }
                remember(call, connection)
                finishOutgoing()
                connection.bind(call)
                Log.i("$TAG Started outgoing call [${remote.asStringUriOnly()}] from [${handle?.id}]")
            } catch (e: Exception) {
                finishOutgoing()
                Log.e("$TAG Failed to place outgoing call: $e")
                connection.failFromTelecom("The call could not be started")
            }
        }
    }

    @WorkerThread
    fun attachIncoming(connection: GoogleDialerConnection, extras: Bundle?): Call? {
        val core = coreContext.core
        val key = extras?.getString(EXTRA_CALL_KEY)
            ?: extras?.getBundle(TelecomManager.EXTRA_INCOMING_CALL_EXTRAS)?.getString(EXTRA_CALL_KEY)
        val call = core.calls.firstOrNull { callKey(it) == key }
            ?: core.calls.singleOrNull { LinphoneUtils.isCallIncoming(it.state) }
        if (call == null) {
            Log.e("$TAG No incoming SIP call found for the system dialer")
            return null
        }
        remember(call, connection)
        if (connection.hasEnded()) {
            Log.w("$TAG System dialer ended the incoming call before it was attached")
            coreContext.terminateCall(call)
            forget(call)
            return null
        }
        connection.bind(call)
        return call
    }

    fun remember(call: Call, connection: GoogleDialerConnection) {
        val key = callKey(call)
        ownedCallKeys.add(key)
        connections[key] = connection
        SwitchToTelePhoneOverlay.refresh()
    }

    fun forget(call: Call?) {
        if (call == null) return
        val key = callKey(call)
        ownedCallKeys.remove(key)
        connections.remove(key)
        SwitchToTelePhoneOverlay.refresh()
    }

    @AnyThread
    fun connectionFor(call: Call): GoogleDialerConnection? {
        return connections[callKey(call)]
    }

    @WorkerThread
    private fun accountForIncoming(call: Call): Account? {
        val local = call.callLog.localAddress
        val matched = LinphoneUtils.getAccountForAddress(local)
        if (matched != null) return matched
        Log.w("$TAG No SIP account matched incoming local address [${local.asStringUriOnly()}]")
        return coreContext.core.defaultAccount
    }

    @AnyThread
    private fun handleId(account: Account): String {
        val identity = account.params.identityAddress
        val user = identity?.username.orEmpty()
        val domain = identity?.domain.orEmpty()
        return HANDLE_PREFIX + user + "@" + domain
    }

    @AnyThread
    private fun labelFor(account: Account): String {
        val identity = account.params.identityAddress
        // Prefer the account display name and never fall back to the full SIP URI.
        val display = identity?.displayName?.trim().orEmpty()
        if (display.isNotEmpty()) return display
        val username = identity?.username?.trim().orEmpty()
        if (username.isNotEmpty()) return username
        return coreContext.context.getString(R.string.app_name)
    }

    private fun telecomManager(context: Context): TelecomManager? {
        return try {
            context.getSystemService(TelecomManager::class.java)
        } catch (e: Exception) {
            Log.e("$TAG Telecom service unavailable: $e")
            null
        }
    }
}
