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

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.Icon
import androidx.annotation.AnyThread
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt
import org.linphone.R
import org.linphone.core.tools.Log

/**
 * Renders the TelePhone launcher logo into a circular bitmap with fully
 * transparent outer corners so host dialers (Google Dialer account picker)
 * never display a square frame around the calling account icon.
 */
object TelePhoneAccountIcons {
    private const val TAG = "[TelePhone Account Icons]"
    private const val DEFAULT_ICON_SIZE_PX = 128
    private const val FOREGROUND_SCALE = 1.4f
    private const val CIRCLE_PADDING_RATIO = 0.015f

    @AnyThread
    fun createRoundedPhoneAccountIcon(context: Context): Icon {
        return Icon.createWithBitmap(createCircularIconBitmap(context))
    }

    @AnyThread
    fun createCircularIconBitmap(
        context: Context,
        sizePx: Int = DEFAULT_ICON_SIZE_PX
    ): Bitmap {
        val size = sizePx.coerceAtLeast(32)
        val result = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)

        try {
            val background = ContextCompat.getDrawable(context, R.drawable.ic_launcher_background)
            if (background != null) {
                background.setBounds(0, 0, size, size)
                background.draw(canvas)
            } else {
                canvas.drawColor(Color.parseColor("#1B4DFF"))
            }

            val foreground = ContextCompat.getDrawable(context, R.drawable.ic_launcher_foreground)
            if (foreground != null) {
                // The adaptive-icon foreground glyph sits in the 66/108 safe zone,
                // which makes it look small once cropped to a circle. Scale it up
                // slightly around the center so the phone glyph fills the badge.
                val expand = (size * (FOREGROUND_SCALE - 1f) / 2f).roundToInt()
                foreground.setBounds(-expand, -expand, size + expand, size + expand)
                foreground.draw(canvas)
            }
        } catch (e: Exception) {
            Log.e("$TAG Failed to draw TelePhone launcher layers: $e")
        }

        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        val padding = size * CIRCLE_PADDING_RATIO
        canvas.drawOval(padding, padding, size - padding, size - padding, maskPaint)
        maskPaint.xfermode = null
        return result
    }
}
