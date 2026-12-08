/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.patches.youtube.misc.signin

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patches.shared.misc.settings.preference.NonInteractivePreference
import app.morphe.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.patches.youtube.misc.settings.PreferenceScreen
import app.morphe.patches.youtube.misc.settings.settingsPatch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction

@Suppress("unused")
val youtubeWebSignInPatch = patch(
    name = "YouTube web sign-in",
    description = "Opens the in-app YouTube web sign-in when Add account is selected. This does not add an Android account."
) {
    dependsOn(
        settingsPatch,
        sharedExtensionPatch
    )

    compatibleWith(COMPATIBILITY_YOUTUBE)

    execute {
        var addAccountHooked = false

        DirectAccountManagerAddFingerprints.firstNotNullOfOrNull { it.matchOrNull() }?.let { fingerprint ->
            val match = fingerprint.instructionMatches.first()
            val instruction = fingerprint.method.implementation!!.instructions.elementAt(match.index)
            val activityRegister = when (instruction) {
                is RegisterRangeInstruction -> instruction.startRegister + 5
                is FiveRegisterInstruction -> instruction.registerG
                else -> error("Could not resolve the Add account Activity register")
            }

            fingerprint.method.addInstructions(
                match.index,
                """
                    invoke-static { v$activityRegister }, Lapp/morphe/extension/youtube/settings/preference/YouTubeWebsiteSignInPreference;->openForAccountAdd(Landroid/content/Context;)V
                    return-void
                """
            )
            addAccountHooked = true
        }

        AddAccountActivityOnCreateFingerprint.matchOrNull()?.let { fingerprint ->
            fingerprint.method.addInstructions(
                fingerprint.instructionMatches.first().index + 1,
                """
                    invoke-static { p0 }, Lapp/morphe/extension/youtube/settings/preference/YouTubeWebsiteSignInPreference;->openForAccountAdd(Landroid/content/Context;)V
                    return-void
                """
            )
            addAccountHooked = true
        }

        check(addAccountHooked) { "Could not find a YouTube Add account entry point" }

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

private val DirectAccountManagerAddFingerprints = listOf(
    Opcode.INVOKE_VIRTUAL,
    Opcode.INVOKE_VIRTUAL_RANGE,
).map { opcode -> Fingerprint(
        name = "onClick",
        returnType = "V",
        parameters = listOf("Landroid/view/View;"),
        strings = listOf("app.revanced"),
        filters = listOf(
            methodCall(
                opcode = opcode,
                definingClass = "Landroid/accounts/AccountManager;",
                name = "addAccount",
            ),
        ),
    )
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
