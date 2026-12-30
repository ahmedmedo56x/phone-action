package me.phone.action.core.locale

import java.util.Locale

/**
 * Pure mapping from the user's stored language preference to a JVM/Android Locale.
 * Kept free of Android framework types so it is fully testable on the JVM.
 */
object LocaleResolver {
    const val SYSTEM = "system"
    const val ENGLISH = "en"
    const val ARABIC = "ar"

    fun overrideForTag(languageTag: String?): Locale? {
        return when (languageTag?.trim()?.lowercase(Locale.ROOT)) {
            ENGLISH -> Locale(ENGLISH)
            ARABIC -> Locale(ARABIC)
            else -> null
        }
    }

    fun effectiveLocale(languageTag: String?, systemLocale: Locale): Locale =
        overrideForTag(languageTag) ?: systemLocale

    fun isRtl(languageTag: String?, systemLocale: Locale): Boolean =
        effectiveLocale(languageTag, systemLocale).language == ARABIC

    /**
     * Returns true only when DataStore has emitted a concrete tag that differs from
     * the tag already applied by the current Activity instance. Passing null (the
     * pre-load placeholder) never triggers recreation, and re-checking after mirror
     * sync is idempotent so an Activity recreate cannot loop.
     */
    fun shouldRecreateForLanguageChange(appliedTag: String?, loadedTag: String?): Boolean {
        if (loadedTag.isNullOrBlank()) return false
        return loadedTag != appliedTag
    }
}
