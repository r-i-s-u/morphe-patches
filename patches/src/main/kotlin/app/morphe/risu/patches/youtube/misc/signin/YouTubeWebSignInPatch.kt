/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.risu.patches.youtube.misc.signin

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.patch
import app.morphe.risu.patches.all.misc.resources.addAppResources
import app.morphe.risu.patches.all.misc.resources.addResourcesPatch
import app.morphe.risu.patches.all.misc.resources.localesYouTube
import app.morphe.risu.patches.all.misc.resources.setAddResourceLocale
import app.morphe.risu.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.risu.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE
import com.android.tools.smali.dexlib2.Opcode

private const val EXTENSION_CLASS =
    "Lapp/morphe/extension/youtube/settings/preference/YouTubeAccountSignIn;"

@Suppress("unused")
val youtubeWebSignInPatch = patch(
    name = "YouTube web sign-in",
    description = "Opens an in-app Google web sign-in page when Add account or Sign in is selected, " +
            "like the official iOS app. The signed-in account is added to Android and used by YouTube."
) {
    dependsOn(
        sharedExtensionPatch,
        addResourcesPatch,
    )

    compatibleWith(COMPATIBILITY_YOUTUBE)

    execute {
        // The web sign-in error strings are fork-owned add-resource strings.
        setAddResourceLocale(localesYouTube)
        addAppResources("shared")
        addAppResources("shared-youtube")
        addAppResources("youtube")

        // Some YouTube builds open the invisible AddAccountActivity, which then opens the
        // Android add-account screen. Open the in-app web sign-in instead.
        AddAccountActivityOnCreateFingerprint.let { fingerprint ->
            fingerprint.method.addInstructions(
                fingerprint.instructionMatches.first().index + 1,
                """
                    invoke-static { p0 }, $EXTENSION_CLASS->openForAccountAdd(Landroid/content/Context;)V
                    return-void
                """
            )
        }

        // Other builds call AccountManager.addAccount() directly from the account picker.
        // That call reaches MicroG directly and never opens AddAccountActivity.
        AccountManagerAddAccountFingerprint.let { fingerprint ->
            fingerprint.method.addInstructions(
                fingerprint.instructionMatches.first().index,
                """
                    invoke-static/range { p1 .. p1 }, $EXTENSION_CLASS->openForAccountAddFromView(Landroid/view/View;)V
                    return-void
                """
            )
        }

        // Account picker helpers can start the add-account flow from an Activity,
        // without a clicked View or the invisible AddAccountActivity.
        AccountManagerAddAccountActivityFingerprint.let { fingerprint ->
            fingerprint.method.addInstructions(
                0,
                """
                    invoke-static/range { p1 .. p1 }, $EXTENSION_CLASS->openForAccountAddFromActivity(Landroid/app/Activity;)V
                    return-void
                """
            )
        }
    }
}

private object AccountManagerAddAccountFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("Landroid/view/View;"),
    filters = listOf(
        methodCall(
            smali = "Landroid/accounts/AccountManager;->addAccount(" +
                    "Ljava/lang/String;Ljava/lang/String;[Ljava/lang/String;" +
                    "Landroid/os/Bundle;Landroid/app/Activity;" +
                    "Landroid/accounts/AccountManagerCallback;Landroid/os/Handler;)" +
                    "Landroid/accounts/AccountManagerFuture;",
        ),
    ),
)

private object AccountManagerAddAccountActivityFingerprint : Fingerprint(
    returnType = "V",
    filters = listOf(
        methodCall(
            smali = "Landroid/accounts/AccountManager;->addAccount(" +
                    "Ljava/lang/String;Ljava/lang/String;[Ljava/lang/String;" +
                    "Landroid/os/Bundle;Landroid/app/Activity;" +
                    "Landroid/accounts/AccountManagerCallback;Landroid/os/Handler;)" +
                    "Landroid/accounts/AccountManagerFuture;",
        ),
    ),
    custom = { method, _ ->
        method.parameterTypes.firstOrNull() == "Landroid/app/Activity;"
    },
)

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
