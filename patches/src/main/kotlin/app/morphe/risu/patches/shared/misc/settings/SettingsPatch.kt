/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.risu.patches.shared.misc.settings

/**
 * Intent data used by the Morphe activity hooks to open the Morphe settings fragment.
 *
 * The settings screen itself is created by the official Morphe settings patch. This add-on only
 * contributes preferences through [ADD_ON_PREFERENCES_FILE_PATH].
 */
const val MORPHE_SETTINGS_INTENT = "morphe_settings_intent"

/**
 * Path of the plain XML declaration the official settings patch merges into its preference files.
 *
 * The official patch reads this file in its finalize block, merges every declared screen into
 * `res/xml/morphe_prefs*.xml`, and then deletes the declaration.
 */
const val ADD_ON_PREFERENCES_FILE_PATH = "morphe_addon_prefs.xml"
