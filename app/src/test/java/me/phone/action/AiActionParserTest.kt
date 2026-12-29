package me.phone.action

import me.phone.action.core.ai.AiActionParser
import me.phone.action.data.model.ActionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiActionParserTest {

    @Test
    fun `plain text answer produces no actions`() {
        val raw = "The capital of France is Paris."
        val parsed = AiActionParser.parse(raw)
        assertEquals(raw, parsed.spokenText)
        assertTrue(parsed.actions.isEmpty())
    }

    @Test
    fun `valid JSON parses reply and allowlisted actions`() {
        val json = """
            {"reply":"Opening WhatsApp now","actions":[{"type":"open_app","parameters":{"query":"whatsapp"}}]}
        """.trimIndent()
        val parsed = AiActionParser.parse(json)
        assertEquals("Opening WhatsApp now", parsed.spokenText)
        val action = parsed.actions.single()
        assertEquals(ActionType.OPEN_APP, action.type)
        assertEquals("whatsapp", action.parameters["query"])
        assertTrue(action.isValid)
    }

    @Test
    fun `markdown fenced JSON is extracted`() {
        val fenced = """
            Sure, here is the plan:
            ```json
            {"reply":"Volume increasing","actions":[{"type":"volume_up"}]}
            ```
        """.trimIndent()
        val parsed = AiActionParser.parse(fenced)
        assertEquals("Volume increasing", parsed.spokenText)
        assertEquals(ActionType.VOLUME_UP, parsed.actions.single().type)
    }

    @Test
    fun `non-allowlisted shell or code actions are dropped`() {
        val json = """
            {
              "reply": "I cannot run shell commands.",
              "actions": [
                {"type": "shell_exec", "parameters": {"cmd": "rm -rf /"}},
                {"type": "run_code", "parameters": {"code": "while(true){}"}},
                {"type": "volume_down"}
              ]
            }
        """.trimIndent()
        val parsed = AiActionParser.parse(json)
        assertEquals(1, parsed.actions.size)
        assertEquals(ActionType.VOLUME_DOWN, parsed.actions.single().type)
    }

    @Test
    fun `javascript and file URLs are marked invalid`() {
        val json = """
            {"reply":"Opening link","actions":[{"type":"open_url","parameters":{"url":"javascript:alert(1)"}}]}
        """.trimIndent()
        val parsed = AiActionParser.parse(json)
        val action = parsed.actions.single()
        assertEquals(ActionType.OPEN_URL, action.type)
        assertFalse(action.isValid)
        assertNotNull(action.validationMessage)
    }

    @Test
    fun `settings section is normalized into Android settings action`() {
        val json = """
            {"reply":"Wi-Fi settings","actions":[{"type":"open_settings","parameters":{"section":"wifi"}}]}
        """.trimIndent()
        val parsed = AiActionParser.parse(json)
        val action = parsed.actions.single()
        assertEquals(ActionType.OPEN_SETTINGS, action.type)
        assertEquals("android.settings.WIFI_SETTINGS", action.parameters["action"])
        assertTrue(action.isValid)
    }

    @Test
    fun `sensitive confirmation flag applies to url and message actions only`() {
        val json = """
            {
              "reply": "Prepare actions",
              "actions": [
                {"type":"open_url","parameters":{"url":"https://example.com"}},
                {"type":"open_app","parameters":{"query":"chrome"}}
              ]
            }
        """.trimIndent()
        val parsed = AiActionParser.parse(json, defaultConfirm = true)
        val urlAction = parsed.actions.first { it.type == ActionType.OPEN_URL }
        val appAction = parsed.actions.first { it.type == ActionType.OPEN_APP }
        assertTrue(urlAction.requiresConfirmation)
        assertFalse(appAction.requiresConfirmation)
    }

    @Test
    fun `missing required parameters produce validation message`() {
        val json = """{"reply":"Search","actions":[{"type":"web_search","parameters":{"query":""}}]}"""
        val action = AiActionParser.parse(json).actions.single()
        assertFalse(action.isValid)
        assertNotNull(action.validationMessage)
    }
}
