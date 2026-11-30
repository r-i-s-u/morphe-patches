/*
 * Experimental: built-in GmsCore for YouTube.
 *
 * Phase 1 only: redirects the app's GCM/FCM register intents to a service inside the patched app
 * instead of a separately installed GmsCore app. The service currently only logs what it receives.
 * Actual registration (checkin + MCS connection) and Google login are not implemented yet.
 *
 * Built on top of the existing "GmsCore support" patch, which this patch depends on.
 */

package app.morphe.patches.youtube.misc.gms

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.string
import app.morphe.patcher.util.matchAllMethodIndicesForEach
import app.morphe.patcher.util.returnEarly
import app.morphe.patches.all.misc.clone.setOrGetFallbackPackageName
import app.morphe.patches.shared.misc.gms.EXTENSION_CLASS as GMS_SUPPORT_EXTENSION_CLASS
import app.morphe.patches.shared.misc.gms.GMS_CORE_VENDOR_GROUP_ID
import app.morphe.patches.youtube.misc.gms.Constants.MORPHE_YOUTUBE_PACKAGE_NAME
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21c
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableStringReference

private const val BUILT_IN_GCM_SERVICE_CLASS = "app.morphe.extension.shared.gms.BuiltInGcmService"

/**
 * The extension method that shows the "GmsCore is not installed" dialog.
 * It is skipped, since the built-in service lives inside the app.
 */
private object BuiltInGmsCoreCheckFingerprint : Fingerprint(
    definingClass = GMS_SUPPORT_EXTENSION_CLASS,
    name = "checkGmsCore",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = "V",
    parameters = listOf("Landroid/app/Activity;")
)

private val builtInGmsCoreResourcePatch = resourcePatch {
    execute {
        // Same action names as produced by the "GmsCore support" patch (com.google -> vendor group id).
        val actions = listOf(
            "$GMS_CORE_VENDOR_GROUP_ID.android.c2dm.intent.REGISTER",
            "$GMS_CORE_VENDOR_GROUP_ID.android.c2dm.intent.UNREGISTER",
        )

        document("AndroidManifest.xml").use { document ->
            val application = document.getElementsByTagName("application").item(0)

            val service = document.createElement("service")
            service.setAttribute("android:name", BUILT_IN_GCM_SERVICE_CLASS)
            service.setAttribute("android:exported", "false")

            val intentFilter = document.createElement("intent-filter")
            actions.forEach { action ->
                val actionElement = document.createElement("action")
                actionElement.setAttribute("android:name", action)
                intentFilter.appendChild(actionElement)
            }
            service.appendChild(intentFilter)

            application.appendChild(service)
        }
    }
}

@Suppress("unused")
val builtInGmsCorePatch = bytecodePatch(
    name = "Built-in GmsCore",
    description = "Experimental. Redirects GCM/FCM register requests to a service inside the app " +
            "instead of a separately installed GmsCore. Do not use yet, registration and login are not implemented.",
    default = false
) {
    dependsOn(
        gmsCoreSupportPatch,
        builtInGmsCoreResourcePatch,
    )

    compatibleWith(COMPATIBILITY_YOUTUBE)

    execute {
        val ownPackageName = setOrGetFallbackPackageName(MORPHE_YOUTUBE_PACKAGE_NAME)

        // The app no longer needs a separately installed GmsCore, so skip the missing GmsCore dialog.
        BuiltInGmsCoreCheckFingerprint.method.returnEarly()

        // "GmsCore support" already changed com.google.android.gms to the GmsCore package.
        // Point that package to this app, so register intents are delivered to the built-in service.
        val gmsCorePackageName = "$GMS_CORE_VENDOR_GROUP_ID.android.gms"
        string(gmsCorePackageName).matchAllMethodIndicesForEach(requireMatches = false) { index ->
            val register = getInstruction<OneRegisterInstruction>(index).registerA
            replaceInstruction(
                index,
                BuilderInstruction21c(
                    Opcode.CONST_STRING,
                    register,
                    ImmutableStringReference(ownPackageName),
                )
            )
        }
    }
}
