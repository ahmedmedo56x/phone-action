package me.phone.action

import me.phone.action.core.execution.CommandInterpreter
import me.phone.action.data.model.ActionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandInterpreterTest {

    @Test
    fun `empty input produces EMPTY plan`() {
        assertEquals(CommandInterpreter.Kind.EMPTY, CommandInterpreter.interpret("   ").kind)
    }

    @Test
    fun `english app open maps whatsapp package`() {
        val plan = CommandInterpreter.interpret("Open WhatsApp")
        assertEquals(CommandInterpreter.Kind.SINGLE_ACTION, plan.kind)
        val action = plan.actions.single()
        assertEquals(ActionType.OPEN_APP, action.type)
        assertEquals("com.whatsapp", action.parameters["package"])
        assertFalse(action.requiresConfirmation)
    }

    @Test
    fun `app confirmation flag is respected`() {
        val plan = CommandInterpreter.interpret("Open WhatsApp", appConfirm = true)
        assertTrue(plan.actions.single().requiresConfirmation)
        assertTrue(plan.needsConfirmation)
    }

    @Test
    fun `volume commands are recognized in english and arabic`() {
        assertEquals(ActionType.VOLUME_UP, CommandInterpreter.interpret("volume up").actions.single().type)
        assertEquals(ActionType.VOLUME_UP, CommandInterpreter.interpret("increase volume").actions.single().type)
        assertEquals(ActionType.VOLUME_UP, CommandInterpreter.interpret("ارفع الصوت").actions.single().type)
        assertEquals(ActionType.VOLUME_DOWN, CommandInterpreter.interpret("volume down").actions.single().type)
        assertEquals(ActionType.VOLUME_DOWN, CommandInterpreter.interpret("اخفض الصوت").actions.single().type)
        assertEquals(ActionType.VOLUME_MUTE, CommandInterpreter.interpret("mute").actions.single().type)
    }

    @Test
    fun `navigation and settings intents are recognized`() {
        assertEquals(ActionType.GO_HOME, CommandInterpreter.interpret("go home").actions.single().type)
        assertEquals(ActionType.GO_HOME, CommandInterpreter.interpret("الشاشة الرئيسية").actions.single().type)
        assertEquals(ActionType.GO_BACK, CommandInterpreter.interpret("go back").actions.single().type)
        assertEquals(ActionType.GO_BACK, CommandInterpreter.interpret("رجوع").actions.single().type)

        val wifi = CommandInterpreter.interpret("open Wi-Fi settings")
        assertEquals(ActionType.OPEN_SETTINGS, wifi.actions.single().type)
        assertEquals("android.settings.WIFI_SETTINGS", wifi.actions.single().parameters["action"])

        val arSettings = CommandInterpreter.interpret("افتح البلوتوث".replace("البلوتوث", "بلوتوث"))
        assertTrue(arSettings.actions.isNotEmpty())
    }

    @Test
    fun `arabic open whatsapp resolves to package`() {
        val plan = CommandInterpreter.interpret("افتح واتساب")
        assertEquals(CommandInterpreter.Kind.SINGLE_ACTION, plan.kind)
        assertEquals(ActionType.OPEN_APP, plan.actions.single().type)
        assertEquals("com.whatsapp", plan.actions.single().parameters["package"])
    }

    @Test
    fun `web search extracts query in both languages`() {
        val en = CommandInterpreter.interpret("search for Android 15 features").actions.single()
        assertEquals(ActionType.WEB_SEARCH, en.type)
        assertEquals("Android 15 features", en.parameters["query"])

        val ar = CommandInterpreter.interpret("ابحث عن الطقس").actions.single()
        assertEquals(ActionType.WEB_SEARCH, ar.type)
        assertEquals("الطقس", ar.parameters["query"])
    }

    @Test
    fun `http and https urls become OPEN_URL`() {
        val direct = CommandInterpreter.interpret("https://example.com/docs").actions.single()
        assertEquals(ActionType.OPEN_URL, direct.type)
        assertEquals("https://example.com/docs", direct.parameters["url"])
    }

    @Test
    fun `connector words produce multi step sequence`() {
        val plan = CommandInterpreter.interpret("volume up and then open whatsapp")
        assertEquals(CommandInterpreter.Kind.MULTI_STEP, plan.kind)
        assertEquals(listOf(ActionType.VOLUME_UP, ActionType.OPEN_APP), plan.actions.map { it.type })
    }

    @Test
    fun `open ended question routes to AI_QUESTION`() {
        val plan = CommandInterpreter.interpret("What is the capital of France?")
        assertEquals(CommandInterpreter.Kind.AI_QUESTION, plan.kind)
        assertTrue(plan.actions.isEmpty())
    }

    @Test
    fun `screen question routes to SCREEN_HELP`() {
        val plan = CommandInterpreter.interpret("what's on my screen")
        assertEquals(CommandInterpreter.Kind.SCREEN_HELP, plan.kind)
    }

    @Test
    fun `special app sentinels map to execution package keys`() {
        val gallery = CommandInterpreter.interpret("Open gallery").actions.single()
        assertEquals(ActionType.OPEN_APP, gallery.type)
        assertEquals("gallery", gallery.parameters["package"])

        val galleryAr = CommandInterpreter.interpret("افتح معرض").actions.single()
        assertEquals("gallery", galleryAr.parameters["package"])

        val files = CommandInterpreter.interpret("Open files").actions.single()
        assertEquals("files", files.parameters["package"])

        val camera = CommandInterpreter.interpret("Open camera").actions.single()
        assertEquals("android.media.action.IMAGE_CAPTURE", camera.parameters["package"])
    }
}
