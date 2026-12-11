/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.action

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.KeyEvent
import android.widget.Toast
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.input.FcitxInputMethodService
import org.fcitx.fcitx5.android.input.action.ButtonAction
import org.fcitx.fcitx5.android.input.keyboard.KeyRef
import org.fcitx.fcitx5.android.input.keyboard.MacroStep
import org.fcitx.fcitx5.android.ui.main.settings.SettingsRoute
import org.fcitx.fcitx5.android.ui.main.settings.behavior.SplitKeyboardCalibrationActivity
import org.fcitx.fcitx5.android.ui.main.settings.behavior.webeditor.ImeWebEditorBridgeServer
import org.fcitx.fcitx5.android.utils.AppUtil

private val FCITX_KEY_TO_ANDROID = mapOf(
    "Ctrl_L" to KeyEvent.KEYCODE_CTRL_LEFT,
    "Ctrl_R" to KeyEvent.KEYCODE_CTRL_RIGHT,
    "Shift_L" to KeyEvent.KEYCODE_SHIFT_LEFT,
    "Shift_R" to KeyEvent.KEYCODE_SHIFT_RIGHT,
    "Alt_L" to KeyEvent.KEYCODE_ALT_LEFT,
    "Alt_R" to KeyEvent.KEYCODE_ALT_RIGHT,
    "Meta_L" to KeyEvent.KEYCODE_META_LEFT,
    "Meta_R" to KeyEvent.KEYCODE_META_RIGHT,
    "Super_L" to KeyEvent.KEYCODE_META_LEFT,
    "Super_R" to KeyEvent.KEYCODE_META_RIGHT,
    "Hyper_L" to KeyEvent.KEYCODE_FUNCTION,
    "Hyper_R" to KeyEvent.KEYCODE_FUNCTION,
    "Mode_switch" to KeyEvent.KEYCODE_ALT_RIGHT,
    "ISO_Level3_Shift" to KeyEvent.KEYCODE_ALT_RIGHT,
    "ISO_Level5_Shift" to KeyEvent.KEYCODE_ALT_RIGHT,
    "Enter" to KeyEvent.KEYCODE_ENTER,
    "Tab" to KeyEvent.KEYCODE_TAB,
    "Escape" to KeyEvent.KEYCODE_ESCAPE,
    "Space" to KeyEvent.KEYCODE_SPACE,
    "Delete" to KeyEvent.KEYCODE_FORWARD_DEL,
    "BackSpace" to KeyEvent.KEYCODE_DEL,
    "Home" to KeyEvent.KEYCODE_MOVE_HOME,
    "End" to KeyEvent.KEYCODE_MOVE_END,
    "Page_Up" to KeyEvent.KEYCODE_PAGE_UP,
    "Page_Down" to KeyEvent.KEYCODE_PAGE_DOWN,
    "Left" to KeyEvent.KEYCODE_DPAD_LEFT,
    "Right" to KeyEvent.KEYCODE_DPAD_RIGHT,
    "Up" to KeyEvent.KEYCODE_DPAD_UP,
    "Down" to KeyEvent.KEYCODE_DPAD_DOWN,
    "F1" to KeyEvent.KEYCODE_F1, "F2" to KeyEvent.KEYCODE_F2, "F3" to KeyEvent.KEYCODE_F3,
    "F4" to KeyEvent.KEYCODE_F4, "F5" to KeyEvent.KEYCODE_F5, "F6" to KeyEvent.KEYCODE_F6,
    "F7" to KeyEvent.KEYCODE_F7, "F8" to KeyEvent.KEYCODE_F8, "F9" to KeyEvent.KEYCODE_F9,
    "F10" to KeyEvent.KEYCODE_F10, "F11" to KeyEvent.KEYCODE_F11, "F12" to KeyEvent.KEYCODE_F12,
    "NumLock" to KeyEvent.KEYCODE_NUM_LOCK,
    "Caps_Lock" to KeyEvent.KEYCODE_CAPS_LOCK,
) + ('A'..'Z').associate { it.toString() to KeyEvent.KEYCODE_A + (it - 'A') } +
    ('0'..'9').associate { it.toString() to KeyEvent.KEYCODE_0 + (it - '0') }

/** 执行后应收起当前选区的编辑动作。 */
private val SELECTION_CLEARING_EDITS = setOf("copy", "cut", "paste")

private val EDIT_ACTION_MAP = mapOf(
    "copy" to android.R.id.copy,
    "cut" to android.R.id.cut,
    "selectAll" to android.R.id.selectAll,
    "selectall" to android.R.id.selectAll,
    "select_all" to android.R.id.selectAll,
    "undo" to android.R.id.undo,
    "redo" to android.R.id.redo,
)

private val ROUTE_MAP = mapOf(
    "addon_list" to SettingsRoute.AddonList
)

fun resolveKeyCode(fcitxKey: String): Int {
    FCITX_KEY_TO_ANDROID[fcitxKey]?.let { return it }
    if (fcitxKey.length == 1) {
        val c = fcitxKey[0].uppercaseChar()
        FCITX_KEY_TO_ANDROID["$c"]?.let { return it }
    }
    return KeyEvent.KEYCODE_UNKNOWN
}

fun resolveKeyRefCode(ref: KeyRef): Int = when (ref) {
    is KeyRef.Android -> ref.code
    is KeyRef.Fcitx -> resolveKeyCode(ref.code)
}

/** 常见的成对符号；宏「输入文本」整段命中时自动把光标移到中间。 */
private val PAIRED_SYMBOLS = setOf(
    "\"\"", "“”", "‘’", "「」", "『』", "【】", "《》", "〈〉", "（）", "()", "[]", "{}", "〔〕", "〖〗"
)

fun executeMacroSteps(steps: List<MacroStep>, service: FcitxInputMethodService, context: Context? = null) {
    var hasOsLConsumingStep = false
    for (step in steps) {
        when (step) {
            is MacroStep.Down -> {
                if (step.keys.isNotEmpty()) hasOsLConsumingStep = true
                step.keys.forEach { k ->
                    val kc = resolveKeyRefCode(k)
                    if (kc != KeyEvent.KEYCODE_UNKNOWN) service.sendSimulatedKeyEventOrFallback(kc, true)
                }
            }
            is MacroStep.Up -> {
                if (step.keys.isNotEmpty()) hasOsLConsumingStep = true
                step.keys.forEach { k ->
                    val kc = resolveKeyRefCode(k)
                    if (kc != KeyEvent.KEYCODE_UNKNOWN) service.sendSimulatedKeyEventOrFallback(kc, false)
                }
            }
            is MacroStep.Tap -> {
                if (step.keys.isNotEmpty()) hasOsLConsumingStep = true
                step.keys.forEach { k ->
                    val kc = resolveKeyRefCode(k)
                    if (kc != KeyEvent.KEYCODE_UNKNOWN) {
                        service.sendSimulatedKeyEventOrFallback(kc, true)
                        service.sendSimulatedKeyEventOrFallback(kc, false)
                    }
                }
            }
            is MacroStep.Combo -> {
                if (step.keys.isNotEmpty()) hasOsLConsumingStep = true
                val keyCodes = step.keys.mapNotNull { k ->
                    val kc = resolveKeyRefCode(k)
                    if (kc != KeyEvent.KEYCODE_UNKNOWN) kc else null
                }
                keyCodes.forEach { service.sendSimulatedKeyEventOrFallback(it, true) }
                keyCodes.reversed().forEach { service.sendSimulatedKeyEventOrFallback(it, false) }
            }
            is MacroStep.Text -> {
                if (step.text.isNotEmpty()) hasOsLConsumingStep = true
                service.commitText(step.text)
                // 成对符号：上屏后把光标移到中间，免去手动左移。
                if (step.text in PAIRED_SYMBOLS) {
                    service.currentInputConnection?.let { ic ->
                        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT))
                        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT))
                    }
                }
            }
            is MacroStep.KeyDelete -> {
                // 键删是左滑手势的标记，顺序执行时没有可做的动作。
            }
            is MacroStep.Edit -> {
                if (step.action.isNotBlank()) hasOsLConsumingStep = true
                if (step.action == "paste") {
                    // 应用内粘贴优先使用编辑后的历史条目，系统剪贴板仍是编辑前的旧内容。
                    service.pasteClipboardHistoryOrSystem()
                } else {
                    val menuId = EDIT_ACTION_MAP[step.action]
                    if (menuId != null) {
                        service.currentInputConnection?.performContextMenuAction(menuId)
                    }
                }
                // 复制/剪切/粘贴后取消选区，避免选区一直悬着。
                if (step.action.lowercase() in SELECTION_CLEARING_EDITS) {
                    service.cancelSelection()
                }
            }
            is MacroStep.AppAction -> {
                if (step.id.isNotBlank()) hasOsLConsumingStep = true
                if (ButtonAction.fromId(step.id) != null) {
                    service.inputView?.executeButtonAction(step.id)
                } else {
                    val route = ROUTE_MAP[step.id]
                    if (route != null && context != null) {
                        AppUtil.launchMainToRoute(context, route)
                    } else if (step.id == "edit_buttons" && context != null) {
                        context.startActivity(Intent(context, org.fcitx.fcitx5.android.ui.main.settings.behavior.ButtonsCustomizerActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        })
                    } else if (step.id == "split_keyboard_calibration" && context != null) {
                        context.startActivity(Intent(context, SplitKeyboardCalibrationActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        })
                    } else if (step.id == "web_editor_bridge" && context != null) {
                        try {
                            val session = ImeWebEditorBridgeServer.start()
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(session.editorUrl)).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            })
                        } catch (_: Exception) {
                            context.let {
                                Toast.makeText(it, it.getString(R.string.web_editor_bridge_start_failed, "unknown"), Toast.LENGTH_SHORT).show()
                            }
                        }
                    } else {
                        context?.let {
                            Toast.makeText(it, it.getString(R.string.edit_button_unknown_action, step.id), Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            is MacroStep.Shortcut -> {
                hasOsLConsumingStep = true
                executeShortcutStep(service, step)
            }
            is MacroStep.LayerSwitch -> {
                service.inputView?.executeLayerSwitch(step.mode, step.target)
            }
        }
    }
    if (hasOsLConsumingStep) {
        service.inputView?.consumeOneShotLayer()
    }
}

private fun executeShortcutStep(service: FcitxInputMethodService, step: MacroStep.Shortcut) {
    val normalizedKey = when (val key = step.key) {
        is KeyRef.Fcitx -> {
            if (key.code.length == 1 && key.code[0].isLetter()) key.copy(code = key.code.lowercase()) else key
        }
        is KeyRef.Android -> key
    }
    val modifierKeys = step.modifiers.filter { mod ->
        when (mod) {
            is KeyRef.Android -> true
            is KeyRef.Fcitx -> mod.code in SUPPORTED_SHORTCUT_MODIFIERS
        }
    }

    modifierKeys.forEach { mod ->
        service.sendMacroKey(mod, isDown = true)
    }
    service.sendMacroKey(normalizedKey, isDown = true)
    service.sendMacroKey(normalizedKey, isDown = false)
    modifierKeys.asReversed().forEach { mod ->
        service.sendMacroKey(mod, isDown = false)
    }
}

private fun FcitxInputMethodService.sendMacroKey(key: KeyRef, isDown: Boolean) {
    val keyCode = resolveKeyRefCode(key)
    if (keyCode == KeyEvent.KEYCODE_UNKNOWN) return
    sendSimulatedKeyEventOrFallback(keyCode, isDown)
}

private val SUPPORTED_SHORTCUT_MODIFIERS = setOf(
    "Ctrl_L", "Ctrl_R",
    "Alt_L", "Alt_R",
    "Shift_L", "Shift_R",
    "Meta_L", "Meta_R",
    "Super_L", "Super_R",
    "Hyper_L", "Hyper_R",
    "Mode_switch",
    "ISO_Level3_Shift",
    "ISO_Level5_Shift"
)
