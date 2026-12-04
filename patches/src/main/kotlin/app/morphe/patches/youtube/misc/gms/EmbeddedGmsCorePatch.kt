/*
 * Experimental embedded GmsCore patch.
 */

package app.morphe.patches.youtube.misc.gms

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourceFile
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.string
import app.morphe.patcher.util.matchAllMethodIndicesForEach
import app.morphe.patcher.util.returnEarly
import app.morphe.patches.all.misc.clone.setOrGetFallbackPackageName
import app.morphe.patches.shared.misc.gms.EXTENSION_CLASS as GMS_SUPPORT_EXTENSION_CLASS
import app.morphe.patches.shared.misc.gms.GMS_CORE_VENDOR_GROUP_ID
import app.morphe.patches.youtube.misc.gms.Constants.MORPHE_YOUTUBE_PACKAGE_NAME
import app.morphe.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE
import app.morphe.util.inputStreamFromBundledResource
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.function.Supplier
import java.util.zip.ZipInputStream
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21c
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableStringReference

private const val EMBEDDED_RESOURCES_PROVIDER =
    "app.morphe.extension.shared.gms.EmbeddedMicroGResources"

private const val C2DM_PREFIX = "app.rixhu.android.c2dm"
private const val GMS_PREFIX = "app.rixhu.android.gms"

private fun addEmbeddedRuntimeManifest(appPackage: String) {
    resourceXml("AndroidManifest.xml").use { manifest ->
        val root = manifest.root
        val application = manifest.elements("application").first()

        fun addPermission(name: String, protection: String) {
            if (manifest.elements("permission").none { it.attribute("android:name") == name }) {
                root.insertChild(application.index, "permission") {
                    setAttribute("android:name", name)
                    setAttribute("android:protectionLevel", protection)
                }
            }
            if (manifest.elements("uses-permission").none { it.attribute("android:name") == name }) {
                root.insertChild(application.index, "uses-permission") { setAttribute("android:name", name) }
            }
        }

        addPermission("$C2DM_PREFIX.permission.RECEIVE", "normal")
        addPermission("$C2DM_PREFIX.permission.SEND", "signature")
        listOf(
            "android.permission.INTERNET",
            "android.permission.ACCESS_NETWORK_STATE",
            "android.permission.WAKE_LOCK",
            "android.permission.AUTHENTICATE_ACCOUNTS",
            "android.permission.GET_ACCOUNTS",
            "android.permission.USE_CREDENTIALS",
            "android.permission.RECEIVE_BOOT_COMPLETED",
        ).forEach { permission ->
            if (manifest.elements("uses-permission").none { it.attribute("android:name") == permission }) {
                root.insertChild(application.index, "uses-permission") { setAttribute("android:name", permission) }
            }
        }

        fun addService(name: String, exported: Boolean, process: String? = null, action: String? = null) {
            if (application.elements("service").any { it.attribute("android:name") == name }) return
            application.appendChild("service") {
                setAttribute("android:name", name)
                setAttribute("android:exported", exported.toString())
                process?.let { setAttribute("android:process", it) }
                action?.let { actionName ->
                    appendChild("intent-filter") {
                        appendChild("action") { setAttribute("android:name", actionName) }
                        appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
                    }
                }
            }
        }

        fun addReceiver(name: String, exported: Boolean, process: String? = null, vararg actions: String) {
            if (application.elements("receiver").any { it.attribute("android:name") == name }) return
            application.appendChild("receiver") {
                setAttribute("android:name", name)
                setAttribute("android:exported", exported.toString())
                process?.let { setAttribute("android:process", it) }
                if (actions.isNotEmpty()) {
                    appendChild("intent-filter") {
                        actions.forEach { actionName ->
                            appendChild("action") { setAttribute("android:name", actionName) }
                        }
                        appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
                    }
                }
            }
        }

        addService("org.microg.gms.checkin.CheckinService", true, action = "$GMS_PREFIX.checkin.BIND_TO_SERVICE")
        addService("org.microg.gms.gcm.PushRegisterService", true, ":persistent")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.gcm.PushRegisterService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "$C2DM_PREFIX.intent.REGISTER") }
                appendChild("action") { setAttribute("android:name", "$C2DM_PREFIX.intent.UNREGISTER") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
            }
        addService("org.microg.gms.gcm.McsService", false, ":persistent")
        addService("org.microg.gms.gcm.GcmInGmsService", false, ":persistent")
        addReceiver("org.microg.gms.gcm.PushRegisterReceiver", true, ":persistent", "app.rixhu.iid.TOKEN_REQUEST", "com.google.android.iid.TOKEN_REQUEST")
        addReceiver(
            "org.microg.gms.gcm.GcmRegistrationReceiver", false, ":persistent",
            "app.rixhu.gms.gcm.CONNECTED", "app.rixhu.gms.gcm.REGISTER_ACCOUNT",
            "app.rixhu.gms.gcm.REGISTER_ALL_ACCOUNTS", "$C2DM_PREFIX.intent.RECEIVE",
        )
        addReceiver("org.microg.gms.checkin.TriggerReceiver", true, null, "android.intent.action.BOOT_COMPLETED")
        addService("org.microg.gms.auth.loginservice.GoogleLoginService", false)
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.auth.loginservice.GoogleLoginService" }.apply {
            appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "android.accounts.AccountAuthenticator") }
            }
            appendChild("meta-data") {
                setAttribute("android:name", "android.accounts.AccountAuthenticator")
                setAttribute("android:resource", "@xml/morphe_embedded_authenticator")
            }
            appendChild("meta-data") {
                setAttribute("android:name", "android.accounts.AccountAuthenticator.customTokens")
                setAttribute("android:value", "true")
            }
        }

        addService("org.microg.gms.auth.GetToken", true)
        addReceiver("org.microg.gms.auth.gcm.GcmReceiver", false, ":persistent", "app.rixhu.gms.gcm.MESSAGE_RECEIVE", "app.rixhu.gms.gcm.NOTIFY_COMPLETE")
        addService("org.microg.gms.auth.gcm.GcmReceiverService", false, ":persistent")

        if (application.elements("activity").none { it.attribute("android:name") == "org.microg.gms.ui.MainSettingsActivity" }) {
            application.appendChild("activity") {
                setAttribute("android:name", "org.microg.gms.ui.MainSettingsActivity")
                setAttribute("android:exported", "true")
                setAttribute("android:process", ":ui")
            }
        }
        if (application.elements("activity-alias").none { it.attribute("android:name") == "org.microg.gms.ui.SettingsActivity" }) {
            application.appendChild("activity-alias") {
                setAttribute("android:name", "org.microg.gms.ui.SettingsActivity")
                setAttribute("android:targetActivity", "org.microg.gms.ui.MainSettingsActivity")
                setAttribute("android:exported", "true")
            }
        }

        if (application.elements("provider").none { it.attribute("android:name") == "org.microg.gms.gservices.GServicesProvider" }) {
            application.appendChild("provider") {
                setAttribute("android:name", "org.microg.gms.gservices.GServicesProvider")
                setAttribute("android:authorities", "app.rixhu.android.gsf.gservices")
                setAttribute("android:exported", "true")
            }
        }

        fun addActivity(name: String, vararg actions: String, process: String? = null) {
            if (application.elements("activity").any { it.attribute("android:name") == name }) return
            application.appendChild("activity") {
                setAttribute("android:name", name)
                setAttribute("android:exported", "true")
                process?.let { setAttribute("android:process", it) }
                if (actions.isNotEmpty()) {
                    appendChild("intent-filter") {
                        actions.forEach { actionName ->
                            appendChild("action") { setAttribute("android:name", actionName) }
                        }
                        appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
                    }
                }
            }
        }
        addActivity("org.microg.gms.auth.login.LoginActivity", "$GMS_PREFIX.auth.login.LOGIN", process = ":ui")
        addActivity(
            "org.microg.gms.accountsettings.ui.MainActivity",
            "$GMS_PREFIX.accountsettings.MY_ACCOUNT",
            "$GMS_PREFIX.accountsettings.ACCOUNT_PREFERENCES_SETTINGS",
            "$GMS_PREFIX.accountsettings.PRIVACY_SETTINGS",
            "$GMS_PREFIX.accountsettings.SECURITY_SETTINGS",
            process = ":ui",
        )
        addActivity(
            "org.microg.gms.accountsettings.ui.LoaderActivity",
            "$GMS_PREFIX.accountsettings.action.VIEW_SETTINGS",
            "$GMS_PREFIX.accountsettings.action.BROWSE_SETTINGS",
            process = ":ui",
        )
        addActivity("com.google.android.gms.family.v2.manage.FamilyManagementActivity", "$GMS_PREFIX.family.v2.MANAGE", process = ":ui")
        addActivity("com.google.android.gms.family.v2.manage.DeleteMemberActivity", "$GMS_PREFIX.family.v2.DELETE_MEMBER", process = ":ui")

        fun addResourceProvider(name: String, authoritySuffix: String, process: String? = null) {
            if (application.elements("provider").any { it.attribute("android:name") == name }) return
            application.appendChild("provider") {
                setAttribute("android:name", name)
                setAttribute("android:authorities", "$appPackage.morphe.embedded.microg.$authoritySuffix")
                setAttribute("android:exported", "false")
                setAttribute("android:initOrder", "2147483647")
                process?.let { setAttribute("android:process", it) }
            }
        }
        addResourceProvider(EMBEDDED_RESOURCES_PROVIDER, "resources")
        addResourceProvider(
            "app.morphe.extension.shared.gms.EmbeddedMicroGResourcesPersistent",
            "resources.persistent", ":persistent",
        )
        addResourceProvider(
            "app.morphe.extension.shared.gms.EmbeddedMicroGResourcesUi",
            "resources.ui", ":ui",
        )
    }

    val authenticator = resourceFile("res/xml/morphe_embedded_authenticator.xml", false)
    authenticator.parentFile.mkdirs()
    authenticator.writeText("""<?xml version="1.0" encoding="utf-8"?>
<account-authenticator xmlns:android="http://schemas.android.com/apk/res/android"
    android:accountType="app.rixhu" android:customTokens="true"
    android:icon="@android:drawable/ic_dialog_info" android:smallIcon="@android:drawable/ic_dialog_info"
    android:label="@string/morphe_embedded_account_label" />
""")
    resourceXml("res/values/strings.xml").use { strings ->
        if (strings.resourceOrNull("morphe_embedded_account_label") == null) {
            strings.root.appendChild("string") {
                setAttribute("name", "morphe_embedded_account_label")
                text = "Google account"
            }
        }
    }
}

private fun embeddedMicroGDexStreams(): Iterable<Supplier<InputStream>> {
    val dexArchive = inputStreamFromBundledResource("embedded", "microg-runtime-dex.zip")
        ?: throw PatchException("Embedded MicroG DEX payload is missing from this patch bundle")

    val dexFiles = mutableListOf<Pair<Int, ByteArray>>()
    ZipInputStream(dexArchive).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            val index = when {
                entry.name == "classes.dex" -> 1
                entry.name.matches(Regex("classes[0-9]+\\.dex")) ->
                    entry.name.removePrefix("classes").removeSuffix(".dex").toIntOrNull()
                        ?.takeIf { it >= 2 } ?: continue
                else -> continue
            }

            val bytes = zip.readBytes()
            if (bytes.size > 64 * 1024 * 1024) {
                throw PatchException("Embedded MicroG DEX file is too large: ${entry.name}")
            }
            dexFiles += index to bytes
            zip.closeEntry()
        }
    }

    if (dexFiles.isEmpty()) throw PatchException("Embedded MicroG runtime APK contains no DEX files")

    return dexFiles.sortedBy { it.first }.map { (_, bytes) ->
        Supplier { ByteArrayInputStream(bytes) }
    }
}

private object GmsCorePresenceCheckFingerprint : Fingerprint(
    definingClass = GMS_SUPPORT_EXTENSION_CLASS,
    name = "checkGmsCore",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = "V",
    parameters = listOf("Landroid/app/Activity;")
)

private val embeddedGmsCoreResourcePatch = resourcePatch {
    execute {
        val resources = inputStreamFromBundledResource("embedded", "microg-resources.zip")
            ?: throw PatchException("Embedded MicroG resource payload is missing from this patch bundle")

        resources.use { input ->
            val index = mutableListOf<String>()
            ZipInputStream(input).use { resourcePack ->
                while (true) {
                    val entry = resourcePack.nextEntry ?: break
                    val allowed = entry.name == "resources.arsc" ||
                        entry.name.startsWith("res/") || entry.name.startsWith("assets/")
                    if (allowed && !entry.isDirectory) {
                        val output = resourceFile("assets/morphe/microg-resources/${entry.name}", copy = false)
                        output.parentFile.mkdirs()
                        output.outputStream().use { resourcePack.copyTo(it) }
                        index += entry.name
                    }
                    resourcePack.closeEntry()
                }
            }
            resourceFile("assets/morphe/microg-resources/index.txt", copy = false).apply {
                parentFile.mkdirs()
                writeText(index.joinToString(separator = "\n", postfix = "\n"))
            }
        }

        val appPackage = setOrGetFallbackPackageName(MORPHE_YOUTUBE_PACKAGE_NAME)
        addEmbeddedRuntimeManifest(appPackage)
    }
}

@Suppress("unused")
val embeddedGmsCorePatch = bytecodePatch(
    name = "Embedded GmsCore",
    description = "Embeds MicroG sign-in and push services in patched YouTube.",
    default = false
) {
    dependsOn(
        gmsCoreSupportPatch,
        sharedExtensionPatch,
        embeddedGmsCoreResourcePatch,
    )

    // Add the MicroG implementation classes from the bundled runtime APK to YouTube's DEX.
    extendWithAll { embeddedMicroGDexStreams() }

    compatibleWith(COMPATIBILITY_YOUTUBE)

    execute {
        val appPackage = setOrGetFallbackPackageName(MORPHE_YOUTUBE_PACKAGE_NAME)

        // The shared GmsCore patch normally targets an installed companion app. In embedded
        // mode route its MicroG settings preference back into this patched YouTube package.
        listOf("res/xml/morphe_prefs.xml", "res/xml/morphe_prefs_icons_bold.xml").forEach { path ->
            resourceXml(path).use { preferences ->
                preferences.elements().filter { it.attribute("android:key") == "microg_settings" }
                    .forEach { preference ->
                        preference.elements("intent").forEach {
                            it.setAttribute("android:targetPackage", appPackage)
                        }
                    }
            }
        }

        // The GmsCore support patch's external-install dialog does not apply to the embedded runtime.
        GmsCorePresenceCheckFingerprint.method.returnEarly()

        // Redirect explicit package-scoped GMS intents to the host package that contains the runtime.
        val gmsCorePackage = "$GMS_CORE_VENDOR_GROUP_ID.android.gms"
        string(gmsCorePackage).matchAllMethodIndicesForEach(requireMatches = false) { index ->
            val register = getInstruction<OneRegisterInstruction>(index).registerA
            replaceInstruction(
                index,
                BuilderInstruction21c(
                    Opcode.CONST_STRING,
                    register,
                    ImmutableStringReference(appPackage),
                )
            )
        }
    }
}
