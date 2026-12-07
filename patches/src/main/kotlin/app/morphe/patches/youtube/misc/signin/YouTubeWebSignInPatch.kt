/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.patches.youtube.misc.signin

import app.morphe.patcher.patch.patch
import app.morphe.patches.shared.misc.settings.preference.NonInteractivePreference
import app.morphe.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.patches.youtube.misc.settings.PreferenceScreen
import app.morphe.patches.youtube.misc.settings.settingsPatch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE

@Suppress("unused")
val youtubeWebSignInPatch = patch(
    name = "YouTube web sign-in",
    description = "Adds an in-app WebView sign-in for a YouTube website session. This does not add an Android account."
) {
    dependsOn(
        settingsPatch,
        sharedExtensionPatch
    )

    compatibleWith(COMPATIBILITY_YOUTUBE)

    execute {
        PreferenceScreen.MORPHE_SETTINGS.addPreferences(
            NonInteractivePreference(
                key = "morphe_youtube_web_sign_in",
                titleKey = "morphe_youtube_web_sign_in_title",
                summaryKey = "morphe_youtube_web_sign_in_summary",
                tag = "app.morphe.extension.youtube.settings.preference.YouTubeWebsiteSignInPreference",
                selectable = true
            )
        )
    }
}
