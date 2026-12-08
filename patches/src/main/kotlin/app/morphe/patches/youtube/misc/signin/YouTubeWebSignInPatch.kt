/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.patches.youtube.misc.signin

import app.morphe.patcher.patch.patch
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.methodCall
import app.morphe.patches.shared.misc.settings.preference.NonInteractivePreference
import app.morphe.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.patches.youtube.misc.settings.PreferenceScreen
import app.morphe.patches.youtube.misc.settings.settingsPatch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE
import com.android.tools.smali.dexlib2.Opcode

@Suppress("unused")
val youtubeWebSignInPatch = patch(
    name = "YouTube web sign-in",
    description = "Opens Google's EmbeddedSetup WebView from YouTube's Add account flow."
) {
    dependsOn(
        settingsPatch,
        sharedExtensionPatch
    )

    compatibleWith(COMPATIBILITY_YOUTUBE)

    execute {
        val fingerprint = AddAccountActivityOnCreateFingerprint
        fingerprint.method.addInstructions(
            fingerprint.instructionMatches.first().index + 1,
            """
                invoke-static { p0 }, Lapp/morphe/extension/youtube/settings/preference/YouTubeEmbeddedSetupSignInPreference;->openForAccountAdd(Landroid/content/Context;)V
                return-void
            """
        )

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

private object AddAccountActivityOnCreateFingerprint : Fingerprint(
    definingClass = "Lcom/google/android/libraries/onegoogle/accountmanagement/AddAccountActivity;",
    name = "onCreate",
    returnType = "V",
    parameters = listOf("Landroid/os/Bundle;"),
    filters = listOf(
        methodCall(
            opcode = Opcode.INVOKE_SUPER,
            definingClass = "Landroid/app/Activity;",
            name = "onCreate",
        ),
    ),
)
