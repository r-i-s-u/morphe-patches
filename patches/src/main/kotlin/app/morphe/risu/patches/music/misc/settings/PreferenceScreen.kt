/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.risu.patches.music.misc.settings

import app.morphe.risu.patches.shared.misc.settings.preference.BasePreference
import app.morphe.risu.patches.shared.misc.settings.preference.BasePreferenceScreen

/**
 * Minimal in-memory screen registry used by the MicroG support and Embedded GmsCore patches.
 * See the YouTube variant for the full rationale.
 */
private class RisuSettingsRegistry : BasePreferenceScreen(rootScreenLayout = "") {
    override fun commit(preference: BasePreference) = Unit

    fun screen(key: String): Screen = Screen(key = key)
}

object PreferenceScreen {
    private val registry = RisuSettingsRegistry()

    val MISC: BasePreferenceScreen.Screen =
        registry.screen("morphe_advanced_screen")

    val PRIVACY: BasePreferenceScreen.Screen =
        registry.screen("morphe_privacy_screen")
}
