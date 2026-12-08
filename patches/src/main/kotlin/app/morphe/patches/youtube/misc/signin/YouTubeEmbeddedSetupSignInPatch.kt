/*
 * Copyright 2026 Morphe.
 * https://github.com/r-i-s-u/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.patches.youtube.misc.signin

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.patch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE
import com.android.tools.smali.dexlib2.Opcode

@Suppress("unused")
val youtubeEmbeddedSetupSignInPatch = patch(
    name = "YouTube EmbeddedSetup sign-in",
    description = "Opens Google's EmbeddedSetup WebView when YouTube's Add account flow is selected."
) {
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
