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

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.core.net.toUri
import androidx.lifecycle.LifecycleOwner
import org.linphone.LinphoneApplication.Companion.coreContext
import org.linphone.R
import org.linphone.core.tools.Log

object UpdateUi {
    private const val TAG = "[Update UI]"

    fun showUpdateAvailableDialog(
        activity: Activity,
        lifecycleOwner: LifecycleOwner,
        info: UpdateChecker.UpdateInfo
    ) {
        val message = activity.getString(R.string.update_dialog_message, info.version)
        val model = UpdateAvailableDialogModel(message)
        val dialog = DialogUtils.getUpdateAvailableDialog(activity, model, message)

        model.dismissEvent.observe(lifecycleOwner) {
            it.consume {
                dialog.dismiss()
            }
        }

        model.neverAskAgainEvent.observe(lifecycleOwner) {
            it.consume {
                coreContext.postOnCoreThread {
                    Log.i("$TAG User asked to never be prompted for updates again")
                    UpdateChecker.markNeverAskAgain()
                }
                dialog.dismiss()
            }
        }

        model.remindLaterEvent.observe(lifecycleOwner) {
            it.consume {
                coreContext.postOnCoreThread {
                    Log.i("$TAG User asked to be reminded later about version [${info.version}]")
                    UpdateChecker.markRemindLater(info.version)
                }
                dialog.dismiss()
            }
        }

        model.updateNowEvent.observe(lifecycleOwner) {
            it.consume {
                dialog.dismiss()
                openUrlInBrowser(activity, info.releaseUrl)
            }
        }

        activity.window.decorView.post {
            if (!activity.isFinishing && !activity.isDestroyed) {
                try {
                    dialog.show()
                } catch (e: Exception) {
                    Log.e("$TAG Failed to show update dialog: $e")
                }
            }
        }
    }

    fun openUrlInBrowser(activity: Activity, url: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (anfe: ActivityNotFoundException) {
            Log.e("$TAG Can't start ACTION_VIEW intent for URL [$url], ActivityNotFoundException: $anfe")
        } catch (e: Exception) {
            Log.e("$TAG Can't start ACTION_VIEW intent for URL [$url]: $e")
        }
    }
}
