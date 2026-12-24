package com.donzyx.ide

import com.donzyx.ide.engine.ai.pipeline.MultiProtocolAiClient
import com.donzyx.ide.engine.phonecontrol.PhoneControlOverlayManager
import com.donzyx.ide.engine.phonecontrol.VoiceTextControlManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiProtocolAndPolishTest {

    @Test
    fun multiProtocol_detectsOpenAiGeminiAndAnthropicCorrectly() {
        assertEquals(
            MultiProtocolAiClient.PROTO_OPENAI,
            MultiProtocolAiClient.detectProtocol("openai_compatible", "https://api.groq.com/openai/v1")
        )
        assertEquals(
            MultiProtocolAiClient.PROTO_OPENAI,
            MultiProtocolAiClient.detectProtocol("openai_compatible", "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions")
        )
        assertEquals(
            MultiProtocolAiClient.PROTO_GEMINI,
            MultiProtocolAiClient.detectProtocol("gemini_rest", "https://generativelanguage.googleapis.com")
        )
        assertEquals(
            MultiProtocolAiClient.PROTO_ANTHROPIC,
            MultiProtocolAiClient.detectProtocol("anthropic", "https://api.anthropic.com")
        )
    }

    @Test
    fun multiProtocol_buildsAndParsesAllThreeProtocolsIncludingVision() {
        val openAiReq = MultiProtocolAiClient.buildRequest(
            MultiProtocolAiClient.PROTO_OPENAI, "https://api.openai.com/v1", "gpt-4o-mini", "sk-test",
            "SYS", "Hello", "BASE64IMG", 0.1, 512
        )
        assertTrue(openAiReq.url.toString().endsWith("/chat/completions"))
        assertEquals("Bearer sk-test", openAiReq.header("Authorization"))
        assertEquals(
            "openai-ok",
            MultiProtocolAiClient.parseResponse(
                MultiProtocolAiClient.PROTO_OPENAI,
                """{"choices":[{"message":{"content":"openai-ok"}}]}"""
            )
        )

        val gemReq = MultiProtocolAiClient.buildRequest(
            MultiProtocolAiClient.PROTO_GEMINI, "https://generativelanguage.googleapis.com", "gemini-3.5-flash-lite", "gem-key",
            "SYS", "Hello", "BASE64IMG", 0.0, 512
        )
        assertTrue(gemReq.url.toString().contains(":generateContent?key=gem-key"))
        assertEquals(
            "gemini-ok",
            MultiProtocolAiClient.parseResponse(
                MultiProtocolAiClient.PROTO_GEMINI,
                """{"candidates":[{"content":{"parts":[{"text":"gemini-ok"}]}}]}"""
            )
        )

        val antReq = MultiProtocolAiClient.buildRequest(
            MultiProtocolAiClient.PROTO_ANTHROPIC, "https://api.anthropic.com", "claude-3-5-sonnet-latest", "ant-key",
            "SYS", "Hello", "BASE64IMG", 0.0, 512
        )
        assertTrue(antReq.url.toString().endsWith("/v1/messages"))
        assertEquals("ant-key", antReq.header("x-api-key"))
        assertEquals("2023-06-01", antReq.header("anthropic-version"))
        assertEquals(
            "claude-ok",
            MultiProtocolAiClient.parseResponse(
                MultiProtocolAiClient.PROTO_ANTHROPIC,
                """{"content":[{"type":"text","text":"claude-ok"}]}"""
            )
        )
    }

    @Test
    fun voiceControl_detectsEarlySteeringIntentsFromPartials() {
        assertEquals("Open Chrome", VoiceTextControlManager.detectEarlyIntent("Open Chrome"))
        assertEquals("wait stop", VoiceTextControlManager.detectEarlyIntent("wait stop"))
        assertEquals("scroll down now", VoiceTextControlManager.detectEarlyIntent("scroll down now"))
        assertEquals("", VoiceTextControlManager.detectEarlyIntent("hello there"))
    }

    @Test
    fun bubbleOverlay_snapsLeftOrRightAndDetectsDismissZone() {
        assertEquals(16, PhoneControlOverlayManager.snapEdgeX(200f, 1080, 140))
        assertEquals(1080 - 140 - 16, PhoneControlOverlayManager.snapEdgeX(900f, 1080, 140))

        assertTrue(PhoneControlOverlayManager.isInDismissZone(540f, 2244f, 1080, 2400))
        assertFalse(PhoneControlOverlayManager.isInDismissZone(100f, 500f, 1080, 2400))
    }
}
