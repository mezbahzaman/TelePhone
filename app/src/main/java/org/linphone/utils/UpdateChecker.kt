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
package org.linphone.utils

import android.os.Handler
import android.os.Looper
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import org.linphone.BuildConfig
import org.linphone.LinphoneApplication.Companion.corePreferences
import org.linphone.core.tools.Log

object UpdateChecker {
    private const val TAG = "[Update Checker]"
    private const val LATEST_RELEASE_API_URL =
        "https://api.github.com/repos/mezbahzaman/TelePhone/releases/latest"
    private const val CONNECT_TIMEOUT_MS = 10000
    private const val READ_TIMEOUT_MS = 10000

    data class UpdateInfo(val version: String, val releaseUrl: String)

    sealed class Result {
        data class UpdateAvailable(val info: UpdateInfo) : Result()
        object UpToDate : Result()
        data class Error(val message: String) : Result()
    }

    fun check(callback: (Result) -> Unit) {
        val mainHandler = Handler(Looper.getMainLooper())
        Thread {
            val result = try {
                fetchLatestRelease()
            } catch (e: Exception) {
                Log.e("$TAG Failed to check for updates: $e")
                Result.Error(e.message ?: "Network error")
            }
            mainHandler.post { callback(result) }
        }.start()
    }

    private fun fetchLatestRelease(): Result {
        val connection = (URL(LATEST_RELEASE_API_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "TelePhone/${BuildConfig.VERSION_NAME}")
        }
        try {
            val responseCode = connection.responseCode
            if (responseCode != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException("GitHub API returned HTTP $responseCode")
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            val tagName = json.optString("tag_name").trim()
            val releaseUrl = json.optString("html_url").trim()
            if (tagName.isEmpty() || releaseUrl.isEmpty()) {
                throw IllegalStateException("Latest release metadata is incomplete")
            }
            val version = tagName.removePrefix("v").removePrefix("V")
            Log.i("$TAG Latest release version is [$version], current is [${BuildConfig.VERSION_NAME}]")
            if (isNewerVersion(version, BuildConfig.VERSION_NAME)) {
                return Result.UpdateAvailable(UpdateInfo(version, releaseUrl))
            }
            return Result.UpToDate
        } finally {
            connection.disconnect()
        }
    }

    fun isNewerVersion(latest: String, current: String): Boolean {
        val latestParts = parseVersion(latest)
        val currentParts = parseVersion(current)
        val count = maxOf(latestParts.size, currentParts.size)
        for (i in 0 until count) {
            val l = latestParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (l != c) return l > c
        }
        return false
    }

    private fun parseVersion(version: String): List<Int> {
        val core = version.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
        return core.split('.').mapNotNull { part ->
            part.takeWhile { it.isDigit() }.toIntOrNull()
        }
    }

    fun isAutomaticPromptAllowed(info: UpdateInfo): Boolean {
        if (corePreferences.updateNeverAskAgain) {
            Log.i("$TAG Automatic update prompt disabled by user")
            return false
        }
        if (corePreferences.updateReminderVersion == info.version) {
            val timestamp = corePreferences.updateReminderTimestamp.toLongOrNull() ?: 0L
            val elapsed = System.currentTimeMillis() - timestamp
            if (elapsed in 0 until REMIND_INTERVAL_MS) {
                Log.i("$TAG Update reminder for version [${info.version}] is still active")
                return false
            }
        }
        return true
    }

    fun markNeverAskAgain() {
        corePreferences.updateNeverAskAgain = true
    }

    fun markRemindLater(version: String) {
        corePreferences.updateReminderVersion = version
        corePreferences.updateReminderTimestamp = System.currentTimeMillis().toString()
    }

    private const val REMIND_INTERVAL_MS = 24L * 60L * 60L * 1000L
}
