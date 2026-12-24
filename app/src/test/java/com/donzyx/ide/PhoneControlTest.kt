package com.donzyx.ide

import com.donzyx.ide.engine.phonecontrol.PhoneControlAgentLoop
import com.donzyx.ide.engine.phonecontrol.RealTouchEngine
import com.donzyx.ide.engine.phonecontrol.SafetyGuard
import com.donzyx.ide.engine.phonecontrol.ScreenVisionCaptureManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneControlTest {

    @Test
    fun safetyGuard_flagsSensitiveCategoriesAndAiFlag() {
        assertTrue(SafetyGuard.evaluate(true, "Custom risk", "tap", "OK", "", "").requiresConfirmation)
        assertTrue(SafetyGuard.evaluate(false, "", "tap", "Send Money", "Pay now", "").requiresConfirmation)
        assertTrue(SafetyGuard.evaluate(false, "", "tap", "Delete permanently", "", "").requiresConfirmation)
        assertTrue(SafetyGuard.evaluate(false, "", "tap", "Uninstall app", "", "").requiresConfirmation)
        assertTrue(SafetyGuard.evaluate(false, "", "tap", "Send", "Tap Send SMS", "").requiresConfirmation)
        assertTrue(SafetyGuard.evaluate(false, "", "type", "password", "Enter OTP code", "").requiresConfirmation)
        assertFalse(SafetyGuard.evaluate(false, "", "tap", "Run Server", "Tapping Run Server in Donzyx IDE", "[]").requiresConfirmation)
    }

    @Test
    fun killSwitchTracker_triggersWithin500msAndResetsAfterWindow() {
        val tracker = SafetyGuard.KillSwitchTracker()
        assertFalse(tracker.onVolumeDownPress(1000L))
        assertTrue(tracker.onVolumeDownPress(1400L))

        assertFalse(tracker.onEscapePress(2000L))
        assertFalse(tracker.onEscapePress(2700L))
        assertTrue(tracker.onEscapePress(3100L))
    }

    @Test
    fun realTouchHelpers_clampCoordinatesAndDetectClipboardPaste() {
        assertEquals(0, RealTouchEngine.clampCoordinate(-50, 1080))
        assertEquals(1079, RealTouchEngine.clampCoordinate(5000, 1080))
        assertEquals(540, RealTouchEngine.clampCoordinate(540, 1080))

        assertFalse(RealTouchEngine.needsClipboardPaste("hello world"))
        assertTrue(RealTouchEngine.needsClipboardPaste("if (a > 0) {\n  return;\n}"))
        assertTrue(RealTouchEngine.needsClipboardPaste("price=\$10"))
    }

    @Test
    fun agentLoop_parsesStrictJsonProtocolAndFlagsTextOnlyModels() {
        val raw = """
            {
              "thought": "Button Run Server is centered",
              "hud_text": "Step 2/5: Tapping Run Server",
              "highlight_bounds": [100, 200, 500, 320],
              "is_sensitive": false,
              "sensitive_reason": "",
              "action": {
                "type": "tap",
                "x": 300,
                "y": 260,
                "x2": 0,
                "y2": 0,
                "duration_ms": 100,
                "text": "",
                "key_code": 0,
                "package": "",
                "message": ""
              }
            }
        """.trimIndent()

        val parsed = PhoneControlAgentLoop.parseActionJson(raw)
        assertNotNull(parsed)
        assertEquals("tap", parsed!!.type)
        assertEquals(300, parsed.x)
        assertEquals(260, parsed.y)
        assertFalse(parsed.isSensitive)
        assertEquals(4, parsed.highlightBounds.size)

        assertTrue(PhoneControlAgentLoop.isLikelyTextOnlyModel("qwen2.5-coder-7b"))
        assertFalse(PhoneControlAgentLoop.isLikelyTextOnlyModel("gemini-3.5-flash-lite"))
    }

    @Test
    fun screenCapture_parsesUiDumpXmlIntoCompactJson() {
        val xml = """
            <hierarchy rotation="0">
              <node text="Run Server" resource-id="com.donzyx.ide:id/btn_run" content-desc="" clickable="true" bounds="[120,400][520,520]" />
              <node text="" resource-id="" content-desc="" clickable="false" bounds="[0,0][1080,2400]" />
            </hierarchy>
        """.trimIndent()
        val json = ScreenVisionCaptureManager.parseUiDumpXmlToJson(xml)
        assertTrue(json.contains("Run Server"))
        assertTrue(json.contains("btn_run"))
        assertTrue(json.contains("120,400,520,520"))
    }
}
