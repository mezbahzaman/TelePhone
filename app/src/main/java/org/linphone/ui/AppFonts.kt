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
package org.linphone.ui

import android.content.Context
import android.content.res.Resources
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import org.linphone.LinphoneApplication.Companion.corePreferences
import org.linphone.R
import org.linphone.core.tools.Log

object AppFonts {
    private const val TAG = "[App Fonts]"

    const val DEFAULT_FONT = "noto_sans"

    val availableKeys = listOf(
        "noto_sans",
        "google_sans",
        "lato",
        "linotte",
        "roboto",
        "inter",
        "poppins",
        "montserrat",
        "open_sans"
    )

    fun currentKey(): String {
        return try {
            val key = corePreferences.appFont
            if (key in availableKeys) key else DEFAULT_FONT
        } catch (e: Exception) {
            DEFAULT_FONT
        }
    }

    fun fontResForKey(key: String, weight: NotoSansFont): Int {
        return when (key) {
            "google_sans" -> R.font.google_sans
            "lato" -> if (weight == NotoSansFont.NotoSansBold || weight == NotoSansFont.NotoSansExtraBold) {
                R.font.lato_bold
            } else {
                R.font.lato_regular
            }
            "linotte" -> R.font.linotte_bold
            "roboto" -> if (weight == NotoSansFont.NotoSansBold || weight == NotoSansFont.NotoSansExtraBold) {
                R.font.roboto_bold
            } else {
                R.font.roboto_regular
            }
            "inter" -> R.font.inter
            "poppins" -> when (weight) {
                NotoSansFont.NotoSansRegular -> R.font.poppins_regular
                NotoSansFont.NotoSansMedium -> R.font.poppins_medium
                NotoSansFont.NotoSansBold, NotoSansFont.NotoSansExtraBold -> R.font.poppins_bold
            }
            "montserrat" -> if (weight == NotoSansFont.NotoSansBold || weight == NotoSansFont.NotoSansExtraBold) {
                R.font.montserrat_bold
            } else {
                R.font.montserrat_regular
            }
            "open_sans" -> if (weight == NotoSansFont.NotoSansBold || weight == NotoSansFont.NotoSansExtraBold) {
                R.font.open_sans_bold
            } else {
                R.font.open_sans_regular
            }
            else -> when (weight) {
                NotoSansFont.NotoSansRegular -> R.font.noto_sans_regular
                NotoSansFont.NotoSansMedium -> R.font.noto_sans_medium
                NotoSansFont.NotoSansBold -> R.font.noto_sans_bold
                NotoSansFont.NotoSansExtraBold -> R.font.noto_sans_extra_bold
            }
        }
    }

    fun getTypeface(
        context: Context,
        weight: NotoSansFont,
        key: String = currentKey()
    ): Typeface {
        return try {
            ResourcesCompat.getFont(context, fontResForKey(key, weight)) ?: Typeface.DEFAULT
        } catch (e: Exception) {
            Log.e("$TAG Failed to load font [$key] for weight [$weight]: $e")
            Typeface.DEFAULT
        }
    }

    fun applyFontOverlay(theme: Resources.Theme) {
        val styleRes = when (currentKey()) {
            "google_sans" -> R.style.Theme_LinphoneFontGoogleSans
            "lato" -> R.style.Theme_LinphoneFontLato
            "linotte" -> R.style.Theme_LinphoneFontLinotte
            "roboto" -> R.style.Theme_LinphoneFontRoboto
            "inter" -> R.style.Theme_LinphoneFontInter
            "poppins" -> R.style.Theme_LinphoneFontPoppins
            "montserrat" -> R.style.Theme_LinphoneFontMontserrat
            "open_sans" -> R.style.Theme_LinphoneFontOpenSans
            else -> R.style.Theme_LinphoneFontNotoSans
        }
        theme.applyStyle(styleRes, true)
    }

    fun applyFontOverlay(context: Context) {
        applyFontOverlay(context.theme)
    }
}
