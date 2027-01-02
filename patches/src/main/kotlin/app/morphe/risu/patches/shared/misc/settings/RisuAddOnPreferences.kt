/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * This file is part of the Morphe project and is licensed under
 * the GNU General Public License v3.0, with additional GPL section 7 terms.
 */

package app.morphe.risu.patches.shared.misc.settings

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.resourceFile
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.xml.XmlElement
import app.morphe.risu.patches.shared.misc.settings.preference.BasePreference
import app.morphe.risu.patches.shared.misc.settings.preference.PreferenceCategory
import app.morphe.risu.patches.shared.misc.settings.preference.PreferenceScreenPreference

/**
 * Key of the official Morphe Advanced screen.
 * Mirrors `PreferenceScreen.MISC.key` in the official YouTube/Music settings patch.
 */
const val MORPHE_ADVANCED_SCREEN_KEY = "morphe_advanced_screen"

/**
 * Key of the official Morphe Privacy & links screen.
 * Mirrors `PreferenceScreen.PRIVACY.key` in the official YouTube/Music settings patch.
 */
const val MORPHE_PRIVACY_SCREEN_KEY = "morphe_privacy_screen"

/**
 * Writes preferences into the add-on declaration consumed by the official Morphe settings patch.
 *
 * The declaration is a plain XML file in the patch workspace. It is intentionally not placed under
 * `res/`, so a leftover file cannot break resource linking. The official settings patch merges every
 * `<screen key="...">` into `morphe_prefs*.xml` during its finalize block and then deletes the file.
 *
 * This function is safe to call from multiple execute blocks: each call reads the current document,
 * preserves the other screens and replaces only the top-level preferences with the same key.
 */
internal fun writeAddOnPreferences(
    screenKey: String,
    preferences: Collection<BasePreference>,
    afterKey: String? = null,
) {
    if (preferences.isEmpty()) return

    val declaration = resourceFile(ADD_ON_PREFERENCES_FILE_PATH)
    if (!declaration.exists()) {
        declaration.parentFile?.mkdirs()
        declaration.writeText("<morphe-add-on-preferences/>")
    }

    resourceXml(ADD_ON_PREFERENCES_FILE_PATH).use { xml ->
        val root = xml.root
        if (root.tag != "morphe-add-on-preferences") {
            throw PatchException(
                "Invalid add-on preference declaration: $ADD_ON_PREFERENCES_FILE_PATH"
            )
        }

        val screen = root.children.firstOrNull { element ->
            element.tag == "screen" && element.attribute("key") == screenKey
        } ?: root.appendChild("screen") {
            setAttribute("key", screenKey)
        }

        // The official merger first looks for "after", then falls back to the screen key.
        // Keeping both lets an older/newer official build append to the screen if the anchor moves.
        if (!afterKey.isNullOrBlank()) {
            screen.setAttribute("after", afterKey)
        }

        val incomingKeys = preferences.flatMapTo(mutableSetOf()) { it.allPreferenceKeys() }

        // Remove old copies of whole categories/screens too, not only direct preference children.
        screen.children.toList().forEach { existing ->
            if (existing.allPreferenceKeysDeep().any { it in incomingKeys }) {
                existing.remove()
            }
        }

        preferences.forEach { preference ->
            preference.serialize(screen, screen.children.size)
        }
    }
}

private fun BasePreference.allPreferenceKeys(): Set<String> = buildSet {
    key?.let(::add)
    when (this@allPreferenceKeys) {
        is PreferenceCategory -> preferences.forEach { addAll(it.allPreferenceKeys()) }
        is PreferenceScreenPreference -> preferences.forEach { addAll(it.allPreferenceKeys()) }
    }
}

private fun XmlElement.allPreferenceKeysDeep(): Set<String> = buildSet {
    attribute("android:key")?.let(::add)
    children.forEach { addAll(it.allPreferenceKeysDeep()) }
}

/**
 * Serializes the MicroG settings tree collected on the in-memory Advanced screen.
 *
 * The Embedded GmsCore patch builds the complete MicroG preference tree and adds it under
 * `microg_settings`. The minimal add-on registry does not create a settings screen itself; this
 * writes that tree for the official Morphe settings patch to merge.
 */
internal fun writeMicroGAddOnPreferences(advancedScreenPreferences: Set<BasePreference>) {
    val microGSettings = advancedScreenPreferences.firstOrNull { it.key == "microg_settings" }
        ?: return

    writeAddOnPreferences(
        screenKey = MORPHE_ADVANCED_SCREEN_KEY,
        preferences = listOf(microGSettings),
    )
}
