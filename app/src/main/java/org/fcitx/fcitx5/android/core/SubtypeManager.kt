/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2023 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.core

import android.os.Build
import android.view.inputmethod.InputMethodSubtype
import android.view.inputmethod.InputMethodSubtype.InputMethodSubtypeBuilder
import androidx.annotation.RequiresApi
import org.fcitx.fcitx5.android.utils.InputMethodUtil
import org.fcitx.fcitx5.android.utils.appContext
import org.fcitx.fcitx5.android.utils.inputMethodManager

object SubtypeManager {

    private const val MODE_KEYBOARD = "keyboard"

    private const val IM_KEYBOARD = "keyboard-us"

    private val knownSubtypes: HashMap<String, InputMethodSubtype> = hashMapOf()

    fun subtypeOf(inputMethod: String): InputMethodSubtype? {
        return knownSubtypes[inputMethod]
    }

    fun inputMethodOf(subtype: InputMethodSubtype): String {
        return subtype.extraValue.ifEmpty { IM_KEYBOARD }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    fun syncWith(inputMethods: Array<InputMethodEntry>) {
        // 系统输入法选择器需单行显示 IME 名称（“中州鹅”）。动态注册 subtype 后，
        // OEM 选择器会显示“子类型名 / IME 名”两行（如“中州韵 / 中州鹅”），
        // 即便两者同名也仍占两行。应用内已有状态栏方案切换，这里不再向系统注册。
        knownSubtypes.clear()
        // 主动清空旧版本已经注册过的动态 subtype，否则升级后选择器仍是两行。
        val imm = appContext.inputMethodManager
        val imiId = InputMethodUtil.componentName
        @Suppress("DEPRECATION")
        imm.setAdditionalInputMethodSubtypes(imiId, arrayOf<InputMethodSubtype>())
        imm.setExplicitlyEnabledInputMethodSubtypes(imiId, IntArray(0))
    }
}
