/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BackKeyTrackingTest {
    // KeyEvent.FLAG_START_TRACKING is hidden from the public SDK.
    private val flagStartTracking = 0x40000000

    @Test
    fun passedThroughBackDownStartsTracking() {
        val event = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
        val handled = FcitxInputMethodService.markPassedThroughBackAsTracking(event, handled = false)
        assertFalse(handled)
        assertTrue("declined Back DOWN must enter tracking", event.flags and flagStartTracking != 0)
    }

    @Test
    fun consumedBackDownIsUntouched() {
        val event = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
        val handled = FcitxInputMethodService.markPassedThroughBackAsTracking(event, handled = true)
        assertTrue(handled)
        assertEquals(0, event.flags and flagStartTracking)
    }

    @Test
    fun otherKeysAreUntouched() {
        val event = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE)
        val handled = FcitxInputMethodService.markPassedThroughBackAsTracking(event, handled = false)
        assertFalse(handled)
        assertEquals(0, event.flags and flagStartTracking)
    }
}
