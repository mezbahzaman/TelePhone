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

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.annotation.AnyThread
import androidx.annotation.UiThread
import kotlin.math.hypot
import org.linphone.LinphoneApplication.Companion.coreContext
import org.linphone.LinphoneApplication.Companion.corePreferences
import org.linphone.R
import org.linphone.core.GlobalState
import org.linphone.core.tools.Log
import org.linphone.utils.LinphoneUtils

/**
 * Floating button shown over Google Dialer's call UI while a SIP call managed
 * by a TelePhone calling account is live. Tapping it brings TelePhone's own
 * [org.linphone.ui.call.CallActivity] to the front without touching the call.
 */
object SwitchToTelePhoneOverlay {
    private const val TAG = "[Dialer Call Overlay]"
    private const val PREFS = "dialer_call_overlay"
    private const val PREF_EDGE = "edge"
    private const val PREF_Y = "y"
    private const val EDGE_LEFT = 0
    private const val EDGE_RIGHT = 1
    private const val BUTTON_SIZE_DP = 56

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var callActivityVisible = false

    private var overlayView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var windowManager: WindowManager? = null

    private var initialX = 0
    private var initialY = 0
    private var initialTouchX = 0f
    private var initialTouchY = 0f
    private var dragging = false
    private var touchSlop = 0

    @AnyThread
    fun setCallActivityVisible(visible: Boolean) {
        callActivityVisible = visible
        runOnMain {
            if (visible) {
                removeOverlay()
            } else {
                refreshOnMain()
            }
        }
    }

    @AnyThread
    fun refresh() {
        runOnMain { refreshOnMain() }
    }

    @AnyThread
    fun hide() {
        runOnMain { removeOverlay() }
    }

    @AnyThread
    fun getCallActivityIntent(context: Context, incoming: Boolean = false): Intent {
        return LinphoneUtils.getCallActivityIntent(context).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            )
            if (incoming) {
                putExtra("IncomingCall", true)
            } else {
                putExtra("ActiveCall", true)
            }
        }
    }

    @AnyThread
    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    @UiThread
    private fun refreshOnMain() {
        if (shouldShowOverlay()) {
            showOverlay()
        } else {
            removeOverlay()
        }
    }

    private fun shouldShowOverlay(): Boolean {
        val context = coreContext.context
        if (!corePreferences.showDialerCallOverlay) return false
        val canDraw = try {
            Settings.canDrawOverlays(context)
        } catch (e: Exception) {
            Log.w("$TAG Failed to read overlay permission state: $e")
            false
        }
        if (!canDraw) return false
        if (callActivityVisible) return false
        if (!coreContext.isReady()) return false
        val hasActiveCall = try {
            val core = coreContext.core
            core.globalState == GlobalState.On && core.callsNb > 0
        } catch (e: Exception) {
            Log.w("$TAG Failed to read Core call state: $e")
            false
        }
        if (!hasActiveCall) return false
        return GoogleDialerAccounts.hasSystemCallUi()
    }

    @UiThread
    private fun showOverlay() {
        if (overlayView != null) return
        val context = coreContext.context
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        if (wm == null) {
            Log.e("$TAG WindowManager is unavailable")
            return
        }
        val view = try {
            val themedContext = ContextThemeWrapper(context, overlayThemeRes())
            LayoutInflater.from(themedContext)
                .inflate(R.layout.overlay_switch_to_telephone_button, null)
        } catch (e: Exception) {
            Log.e("$TAG Failed to inflate overlay button: $e")
            return
        }
        val params = createLayoutParams(context, wm)
        setupTouchListener(view, params, wm)
        try {
            wm.addView(view, params)
            overlayView = view
            layoutParams = params
            windowManager = wm
            Log.i("$TAG Floating switch button added at (${params.x}, ${params.y})")
        } catch (e: Exception) {
            Log.e("$TAG Failed to add floating switch button: $e")
            overlayView = null
            layoutParams = null
            windowManager = null
        }
    }

    @UiThread
    private fun removeOverlay() {
        val view = overlayView ?: return
        val wm = windowManager
        overlayView = null
        layoutParams = null
        windowManager = null
        if (wm != null) {
            try {
                wm.removeView(view)
                Log.i("$TAG Floating switch button removed")
            } catch (e: Exception) {
                Log.w("$TAG Failed to remove floating switch button: $e")
            }
        }
    }

    private fun overlayThemeRes(): Int {
        return when (corePreferences.themeMainColor) {
            "terracotta" -> R.style.Theme_LinphoneTerracotta
            "lavender" -> R.style.Theme_LinphoneLavender
            "honey" -> R.style.Theme_LinphoneHoney
            "burgundy" -> R.style.Theme_LinphoneBurgundy
            "mint" -> R.style.Theme_LinphoneMint
            "coral" -> R.style.Theme_LinphoneCoral
            "plum" -> R.style.Theme_LinphonePlum
            "titanium" -> R.style.Theme_LinphoneTitanium
            "mineral_blue" -> R.style.Theme_LinphoneMineralBlue
            "gray" -> R.style.Theme_LinphoneGray
            "blue" -> R.style.Theme_LinphoneBlue
            "red" -> R.style.Theme_LinphoneRed
            else -> R.style.Theme_Linphone
        }
    }

    private fun createLayoutParams(context: Context, wm: WindowManager): WindowManager.LayoutParams {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val screen = screenSize(wm)
        val buttonPx = dpToPx(context, BUTTON_SIZE_DP)
        val edge = prefs.getInt(PREF_EDGE, EDGE_RIGHT)
        val maxY = (screen.y - buttonPx).coerceAtLeast(0)
        val y = prefs.getInt(PREF_Y, (screen.y * 0.35f).toInt()).coerceIn(0, maxY)
        val x = if (edge == EDGE_LEFT) 0 else (screen.x - buttonPx).coerceAtLeast(0)
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupTouchListener(
        view: View,
        params: WindowManager.LayoutParams,
        wm: WindowManager
    ) {
        val context = coreContext.context
        touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - initialTouchX
                    val dy = event.rawY - initialTouchY
                    if (!dragging && hypot(dx.toDouble(), dy.toDouble()) > touchSlop) {
                        dragging = true
                    }
                    if (dragging) {
                        val screen = screenSize(wm)
                        val width = v.width.takeIf { it > 0 } ?: dpToPx(context, BUTTON_SIZE_DP)
                        val height = v.height.takeIf { it > 0 } ?: dpToPx(context, BUTTON_SIZE_DP)
                        params.x = (initialX + dx.toInt()).coerceIn(0, (screen.x - width).coerceAtLeast(0))
                        params.y = (initialY + dy.toInt()).coerceIn(0, (screen.y - height).coerceAtLeast(0))
                        updateView(wm, v, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        snapToEdge(v, params, wm)
                    } else {
                        onButtonTapped()
                    }
                    dragging = false
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (dragging) snapToEdge(v, params, wm)
                    dragging = false
                    true
                }
                else -> false
            }
        }
    }

    private fun snapToEdge(
        view: View,
        params: WindowManager.LayoutParams,
        wm: WindowManager
    ) {
        val context = coreContext.context
        val screen = screenSize(wm)
        val width = view.width.takeIf { it > 0 } ?: dpToPx(context, BUTTON_SIZE_DP)
        val height = view.height.takeIf { it > 0 } ?: dpToPx(context, BUTTON_SIZE_DP)
        val centerX = params.x + width / 2
        val edge = if (centerX < screen.x / 2) EDGE_LEFT else EDGE_RIGHT
        params.x = if (edge == EDGE_LEFT) 0 else (screen.x - width).coerceAtLeast(0)
        params.y = params.y.coerceIn(0, (screen.y - height).coerceAtLeast(0))
        updateView(wm, view, params)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(PREF_EDGE, edge)
            .putInt(PREF_Y, params.y)
            .apply()
    }

    private fun updateView(wm: WindowManager, view: View, params: WindowManager.LayoutParams) {
        try {
            wm.updateViewLayout(view, params)
        } catch (e: Exception) {
            Log.w("$TAG Failed to move floating switch button: $e")
        }
    }

    @UiThread
    private fun onButtonTapped() {
        val context = coreContext.context
        val incoming = isIncomingCallActive()
        removeOverlay()
        try {
            context.startActivity(getCallActivityIntent(context, incoming))
            Log.i("$TAG Opening TelePhone call UI from floating button (incoming=$incoming)")
        } catch (e: Exception) {
            Log.e("$TAG Failed to open TelePhone call UI: $e")
        }
    }

    private fun isIncomingCallActive(): Boolean {
        return try {
            val core = coreContext.core
            val call = core.currentCall ?: core.calls.firstOrNull()
            call != null && LinphoneUtils.isCallIncoming(call.state)
        } catch (e: Exception) {
            Log.w("$TAG Failed to read current call state: $e")
            false
        }
    }

    private fun screenSize(wm: WindowManager): Point {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            Point(bounds.width(), bounds.height())
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            Point(metrics.widthPixels, metrics.heightPixels)
        }
    }

    private fun dpToPx(context: Context, value: Int): Int {
        return (value * context.resources.displayMetrics.density + 0.5f).toInt()
    }
}
