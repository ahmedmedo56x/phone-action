package me.phone.action

import me.phone.action.core.locale.LocaleResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class LocaleResolverTest {

    @Test
    fun `english tag maps to english locale`() {
        val locale = LocaleResolver.overrideForTag("en")
        assertEquals("en", locale?.language)
    }

    @Test
    fun `arabic tag maps to arabic locale and rtl`() {
        val locale = LocaleResolver.overrideForTag("ar")
        assertEquals("ar", locale?.language)
        assertTrue(LocaleResolver.isRtl("ar", Locale.ENGLISH))
    }

    @Test
    fun `system and unknown tags return null override and keep system locale`() {
        assertNull(LocaleResolver.overrideForTag("system"))
        assertNull(LocaleResolver.overrideForTag(null))
        assertNull(LocaleResolver.overrideForTag("fr"))
        assertEquals(Locale("ar", "SA"), LocaleResolver.effectiveLocale("system", Locale("ar", "SA")))
    }

    @Test
    fun `tag matching trims and ignores case`() {
        assertEquals("ar", LocaleResolver.overrideForTag(" AR ")?.language)
        assertEquals("en", LocaleResolver.overrideForTag("EN")?.language)
    }

    @Test
    fun `non arabic system locale stays ltr`() {
        assertFalse(LocaleResolver.isRtl("system", Locale.ENGLISH))
        assertFalse(LocaleResolver.isRtl("en", Locale("ar")))
    }

    @Test
    fun `null placeholder before DataStore loads never triggers recreate`() {
        assertFalse(LocaleResolver.shouldRecreateForLanguageChange("ar", null))
        assertFalse(LocaleResolver.shouldRecreateForLanguageChange(null, null))
        assertFalse(LocaleResolver.shouldRecreateForLanguageChange("ar", ""))
    }

    @Test
    fun `recreate converges after mirror tag sync without looping`() {
        var mirrorTag = "ar"
        var attachedTag = mirrorTag
        // Initial DataStore emission is placeholder null, then real tag "ar" or stale mirror mismatch.
        assertFalse(LocaleResolver.shouldRecreateForLanguageChange(attachedTag, null))
        val loaded = "ar"
        if (LocaleResolver.shouldRecreateForLanguageChange(attachedTag, loaded)) {
            mirrorTag = loaded
            attachedTag = mirrorTag
        }
        // Simulate Activity recreation re-reading mirror tag in attachBaseContext.
        attachedTag = mirrorTag
        assertFalse(LocaleResolver.shouldRecreateForLanguageChange(attachedTag, loaded))
    }

    @Test
    fun `user language switch triggers exactly one recreate`() {
        val attached = "en"
        val requested = "ar"
        assertTrue(LocaleResolver.shouldRecreateForLanguageChange(attached, requested))
        val mirrorAfterSync = requested
        assertFalse(LocaleResolver.shouldRecreateForLanguageChange(mirrorAfterSync, requested))
    }
}
