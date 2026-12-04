/*
 * Experimental embedded GmsCore patch.
 */

package app.morphe.patches.youtube.misc.gms

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.fileWorkspace
import app.morphe.patcher.patch.listApkEntries
import app.morphe.patcher.patch.resourceFile
import app.morphe.patcher.patch.resourceContext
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
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.function.Supplier
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21c
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.rewriter.DexRewriter
import com.android.tools.smali.dexlib2.rewriter.Rewriter
import com.android.tools.smali.dexlib2.rewriter.RewriterModule
import com.android.tools.smali.dexlib2.rewriter.Rewriters
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableStringReference
import com.android.tools.smali.dexlib2.writer.pool.DexPool

private const val C2DM_PREFIX = "app.rixhu.android.c2dm"
private const val GMS_PREFIX = "app.rixhu.android.gms"

private fun invokeArsclib(target: Any, name: String, vararg arguments: Any?): Any? {
    fun accepts(parameter: Class<*>, argument: Any?): Boolean {
        if (argument == null) return !parameter.isPrimitive
        if (!parameter.isPrimitive) return parameter.isAssignableFrom(argument.javaClass)
        return when (parameter) {
            java.lang.Boolean.TYPE -> argument is Boolean
            java.lang.Byte.TYPE -> argument is Byte
            java.lang.Character.TYPE -> argument is Char
            java.lang.Short.TYPE -> argument is Short
            java.lang.Integer.TYPE -> argument is Int
            java.lang.Long.TYPE -> argument is Long
            java.lang.Float.TYPE -> argument is Float
            java.lang.Double.TYPE -> argument is Double
            else -> false
        }
    }
    val method = target.javaClass.methods.firstOrNull { candidate ->
        candidate.name == name && candidate.parameterCount == arguments.size &&
            candidate.parameterTypes.indices.all { index -> accepts(candidate.parameterTypes[index], arguments[index]) }
    } ?: throw PatchException("ARSCLib method ${target.javaClass.name}.$name was not found")
    return method.invoke(target, *arguments)
}

private fun invokeResourceCoder(target: Any, name: String): Any? {
    val method = target.javaClass.declaredMethods.firstOrNull {
        it.name == name && it.parameterCount == 0
    } ?: throw PatchException("Resource coder method ${target.javaClass.name}.$name was not found")
    method.isAccessible = true
    return method.invoke(target)
}

private fun invokeResourceCoder(target: Any, name: String, vararg arguments: Any?): Any? {
    val method = target.javaClass.declaredMethods.firstOrNull { candidate ->
        candidate.name == name && candidate.parameterCount == arguments.size &&
            candidate.parameterTypes.indices.all { index ->
                val argument = arguments[index]
                argument == null || candidate.parameterTypes[index].isAssignableFrom(argument.javaClass)
            }
    } ?: throw PatchException("Resource coder method ${target.javaClass.name}.$name was not found")
    method.isAccessible = true
    return method.invoke(target, *arguments)
}

private fun loadArsclibModule(apk: File): AutoCloseable {
    val moduleClass = Class.forName("com.reandroid.apk.ApkModule")
    return moduleClass.getMethod("loadApkFile", File::class.java).invoke(null, apk) as AutoCloseable
}

private fun findArsclibPackage(tableBlock: Any, packageName: String): Any {
    val packages = try {
        invokeArsclib(tableBlock, "getPackages") as Iterator<*>
    } catch (_: PatchException) {
        val packageArray = invokeArsclib(tableBlock, "getPackageArray")!!
        invokeArsclib(packageArray, "iterator") as Iterator<*>
    }
    while (packages.hasNext()) {
        val candidate = packages.next() ?: continue
        if (invokeArsclib(candidate, "getName") == packageName) return candidate
    }
    throw PatchException("Embedded MicroG resource table package $packageName is missing")
}

/**
 * Restore the AndroidX/Material parent themes that MicroG's standalone app manifest normally
 * supplies through its application theme. The host application cannot use that theme globally,
 * so embedded activities need these base styles to inherit the Material theme directly.
 */
private fun fixEmbeddedMicroGThemeInheritance(tableBlock: Any) {
    val microGPackage = findArsclibPackage(tableBlock, GMS_PREFIX)
    val parents = mapOf(
        // Theme.App's Material 3 base in this MicroG build is not an AppCompat descendant.
        // MaterialToolbar enforces the AppCompat parent at construction time, so make the
        // embedded app theme inherit the Material Components bridge while retaining Theme.App's
        // MicroG color items. Its login and settings themes inherit from Theme.App.
        "Theme.App" to "Theme.MaterialComponents.DayNight.NoActionBar",
        "Theme.App.DayNight.Dialog.Alert.NoActionBar" to "Theme.MaterialComponents.DayNight.Dialog.Alert",
    )

    parents.forEach { (styleName, parentName) ->
        val styleResource = invokeArsclib(microGPackage, "getResource", "style", styleName)
            ?: throw PatchException("Embedded MicroG theme $styleName is missing")
        val parentResource = invokeArsclib(microGPackage, "getResource", "style", parentName)
            ?: throw PatchException("Embedded MicroG parent theme $parentName is missing")
        val parentId = invokeArsclib(parentResource, "getResourceId") as Int
        val entries = invokeArsclib(styleResource, "iterator") as Iterator<*>
        while (entries.hasNext()) {
            val entry = entries.next() ?: continue
            val styleEntry = invokeArsclib(entry, "getResTableMapEntry") ?: continue
            invokeArsclib(styleEntry, "setParentId", parentId)
        }
    }
}

/** Relocate custom view tags in MicroG layouts to match the shaded dependency classes. */
private fun rewriteEmbeddedToolbarLayout(bytes: ByteArray): ByteArray {
    val documentClass = Class.forName("com.reandroid.arsc.chunk.xml.ResXmlDocument")
    val document = documentClass.getDeclaredConstructor().newInstance()
    invokeArsclib(document, "readBytes", ByteArrayInputStream(bytes))

    var changed = false
    val elements = invokeArsclib(document, "recursiveElements") as Iterator<*>
    while (elements.hasNext()) {
        val element = elements.next() ?: continue
        val name = invokeArsclib(element, "getName") as? String ?: continue
        val targetName = if (name == "com.google.android.material.appbar.MaterialToolbar") {
            "androidx.appcompat.widget.Toolbar"
        } else name
        val relocated = relocateEmbeddedClassName(targetName)
        if (relocated != name) {
            invokeArsclib(element, "setName", relocated)
            changed = true
        }
        if (name == "com.google.android.material.appbar.MaterialToolbar") {
            // Drop the Material overlay that would replace the Activity's AppCompat context.
            invokeArsclib(element, "removeAttributesWithId", 0x01010000)
            changed = true
        }
    }

    if (!changed) return bytes
    invokeArsclib(document, "refreshFull")
    return invokeArsclib(document, "getBytes") as ByteArray
}

private const val EMBEDDED_SHADED_PREFIX = "org.microg.gms.embedded.shaded."

/** Keep platform and MicroG's externally addressed API classes stable; isolate bundled libraries. */
private fun shouldRelocateEmbeddedClass(className: String): Boolean {
    val name = className.removePrefix("L").removeSuffix(";").replace('/', '.')
    return name.isNotEmpty() && !name.startsWith("[") &&
        !name.startsWith("android.") && !name.startsWith("java.") &&
        !name.startsWith("javax.") && !name.startsWith("dalvik.") &&
        !name.startsWith("sun.") && !name.startsWith("libcore.") &&
        !name.startsWith("org.xmlpull.") && !name.startsWith("org.xml.sax.") &&
        !name.startsWith("org.w3c.") && !name.startsWith("org.chromium.support_lib_boundary.") &&
        !name.startsWith("org.microg.") && !name.startsWith("app.rixhu.") &&
        !name.startsWith("com.google.android.gms.")
}

private fun relocateEmbeddedClassName(className: String): String {
    val normalized = className.removePrefix("L").removeSuffix(";").replace('/', '.')
    // Keep Android drawable/layout tags such as vector, selector, and shape unchanged.
    if (!normalized.contains('.')) return className
    if (!shouldRelocateEmbeddedClass(normalized)) return className
    return EMBEDDED_SHADED_PREFIX + normalized
}

private fun relocateEmbeddedDex(bytes: ByteArray, output: File): ByteArray {
    val input = DexBackedDexFile.fromInputStream(Opcodes.getDefault(), ByteArrayInputStream(bytes))
    val rewriter = DexRewriter(object : RewriterModule() {
        override fun getTypeRewriter(rewriters: Rewriters): Rewriter<String> = Rewriter { type ->
            val arrayPrefix = type.takeWhile { it == '[' }
            val descriptor = type.substring(arrayPrefix.length)
            if (!descriptor.startsWith("L") || !descriptor.endsWith(";")) type
            else {
                val internalName = descriptor.substring(1, descriptor.length - 1)
                if (shouldRelocateEmbeddedClass(internalName)) {
                    "$arrayPrefix L${EMBEDDED_SHADED_PREFIX.replace('.', '/')}$internalName;".replace(" ", "")
                } else type
            }
        }
    })
    val rewritten = rewriter.dexFileRewriter.rewrite(input)
    output.parentFile.mkdirs()
    DexPool.writeTo(output.absolutePath, rewritten)
    return output.readBytes()
}

private fun addEmbeddedRuntimeManifest() {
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
        addReceiver("org.microg.gms.gcm.SendReceiver", true, ":persistent", "$GMS_PREFIX.android.gcm.intent.SEND")
        addReceiver("org.microg.gms.gcm.ServiceInfoReceiver", false, ":persistent")
        addReceiver(
            "org.microg.gms.gcm.TriggerReceiver", true, ":persistent",
            "android.intent.action.BOOT_COMPLETED",
            "android.intent.action.AIRPLANE_MODE",
            "android.net.conn.CONNECTIVITY_CHANGE",
            "android.net.conn.BACKGROUND_DATA_SETTING_CHANGED",
            "$GMS_PREFIX.gms.gcm.RECONNECT",
            "android.intent.action.MY_PACKAGE_REPLACED",
            "android.intent.action.PACKAGE_RESTARTED",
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
        addService("org.microg.gms.signin.SignInService", true, action = "$GMS_PREFIX.signin.service.START")
        addService("org.microg.gms.auth.signin.AuthSignInService", true, action = "$GMS_PREFIX.auth.api.signin.service.START")
        addService("org.microg.gms.auth.signin.SignInConfigurationService", false)
        addReceiver("org.microg.gms.auth.gcm.GcmReceiver", false, ":persistent", "app.rixhu.gms.gcm.MESSAGE_RECEIVE", "app.rixhu.gms.gcm.NOTIFY_COMPLETE")
        addService("org.microg.gms.auth.gcm.GcmReceiverService", false, ":persistent")

        if (application.elements("activity").none { it.attribute("android:name") == "org.microg.gms.ui.MainSettingsActivity" }) {
            application.appendChild("activity") {
                setAttribute("android:name", "org.microg.gms.ui.MainSettingsActivity")
                setAttribute("android:exported", "true")
                setAttribute("android:theme", "@style/Theme.App")
                setAttribute("android:taskAffinity", "org.microg.gms.settings")
                appendChild("intent-filter") {
                    appendChild("action") { setAttribute("android:name", "android.intent.action.VIEW") }
                    appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
                    appendChild("data") { setAttribute("android:scheme", "x-gms-settings") }
                }
                appendChild("intent-filter") {
                    appendChild("action") { setAttribute("android:name", "android.intent.action.MAIN") }
                    appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
                    appendChild("category") { setAttribute("android:name", "android.intent.category.INFO") }
                }
                appendChild("intent-filter") {
                    appendChild("action") { setAttribute("android:name", "android.intent.action.APPLICATION_PREFERENCES") }
                    appendChild("action") { setAttribute("android:name", "$GMS_PREFIX.gms.settings.CHECKIN_SETTINGS") }
                    appendChild("action") { setAttribute("android:name", "$GMS_PREFIX.gms.settings.GCM_SETTINGS") }
                    appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
                }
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
        if (application.elements("provider").none { it.attribute("android:name") == "org.microg.gms.settings.SettingsProvider" }) {
            application.appendChild("provider") {
                setAttribute("android:name", "org.microg.gms.settings.SettingsProvider")
                setAttribute("android:authorities", "$MORPHE_YOUTUBE_PACKAGE_NAME.microg.settings")
                setAttribute("android:exported", "true")
                setAttribute("android:grantUriPermissions", "true")
            }
        }

        fun addActivity(
            name: String,
            vararg actions: String,
            exported: Boolean = true,
            theme: String? = null,
            excludeFromRecents: Boolean = false,
            launchMode: String? = null,
            configChanges: String? = null,
            windowSoftInputMode: String? = null,
        ) {
            if (application.elements("activity").any { it.attribute("android:name") == name }) return
            application.appendChild("activity") {
                setAttribute("android:name", name)
                setAttribute("android:exported", exported.toString())
                theme?.let { setAttribute("android:theme", it) }
                if (excludeFromRecents) setAttribute("android:excludeFromRecents", "true")
                launchMode?.let { setAttribute("android:launchMode", it) }
                configChanges?.let { setAttribute("android:configChanges", it) }
                windowSoftInputMode?.let { setAttribute("android:windowSoftInputMode", it) }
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
        // AccountManager and Google Sign-In resolve these through the manifest; embedding their
        // implementation classes without declarations leaves the sign-in UI unreachable.
        addActivity(
            "org.microg.tools.AccountPickerActivity",
            "$GMS_PREFIX.android.gms.common.account.CHOOSE_ACCOUNT",
            "$GMS_PREFIX.android.gms.common.account.CHOOSE_ACCOUNT_USERTILE",
            theme = "@style/Theme.App.DayNight.Dialog.Alert.NoActionBar",
            excludeFromRecents = true,
        )
        addActivity(
            "org.microg.gms.auth.AskPermissionActivity", exported = false,
            theme = "@style/Theme.AppCompat.DayNight.Dialog", excludeFromRecents = true,
        )
        addActivity(
            "org.microg.gms.auth.AskPackageOverrideActivity", exported = false,
            theme = "@style/Theme.App.Translucent", excludeFromRecents = true,
        )
        addActivity("org.microg.gms.auth.TokenActivity")
        addActivity(
            "org.microg.gms.auth.signin.AuthSignInActivity",
            "$GMS_PREFIX.android.gms.auth.GOOGLE_SIGN_IN",
            theme = "@style/Theme.App.DayNight.Dialog.Alert.NoActionBar",
            configChanges = "keyboardHidden|keyboard|orientation|screenSize",
        )
        addActivity(
            "org.microg.gms.auth.signin.AssistedSignInActivity",
            "$GMS_PREFIX.android.gms.auth.api.credentials.ASSISTED_SIGNIN",
            theme = "@style/Theme.App",
            launchMode = "singleTask",
            configChanges = "keyboardHidden|keyboard|orientation|screenSize|smallestScreenSize|layoutDirection",
        )
        if (application.elements("provider").none { it.attribute("android:name") == "org.microg.gms.auth.AccountContentProvider" }) {
            application.appendChild("provider") {
                setAttribute("android:name", "org.microg.gms.auth.AccountContentProvider")
                setAttribute("android:authorities", "$GMS_PREFIX.auth.accounts")
                setAttribute("android:exported", "true")
            }
        }
        addActivity(
            "org.microg.gms.auth.login.LoginActivity", "$GMS_PREFIX.auth.login.LOGIN",
            theme = "@style/Theme.App.Login", launchMode = "singleTask",
            configChanges = "uiMode|orientation|keyboardHidden|keyboard|screenSize",
            windowSoftInputMode = "adjustResize",
        )
        addActivity(
            "org.microg.gms.accountsettings.ui.MainActivity",
            "$GMS_PREFIX.accountsettings.MY_ACCOUNT",
            "$GMS_PREFIX.accountsettings.ACCOUNT_PREFERENCES_SETTINGS",
            "$GMS_PREFIX.accountsettings.PRIVACY_SETTINGS",
            "$GMS_PREFIX.accountsettings.SECURITY_SETTINGS",
            theme = "@style/Theme.App",
        )
        addActivity(
            "org.microg.gms.accountsettings.ui.LoaderActivity",
            "$GMS_PREFIX.accountsettings.action.VIEW_SETTINGS",
            "$GMS_PREFIX.accountsettings.action.BROWSE_SETTINGS",
            theme = "@style/Theme.App.DayNight.Dialog.Alert.NoActionBar",
            excludeFromRecents = true,
        )
        addActivity("com.google.android.gms.family.v2.manage.FamilyManagementActivity", "$GMS_PREFIX.family.v2.MANAGE")
        addActivity("com.google.android.gms.family.v2.manage.DeleteMemberActivity", "$GMS_PREFIX.family.v2.DELETE_MEMBER")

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

    val relocatedDirectory = fileWorkspace.resolve("embedded-microg-relocated-dex")
    relocatedDirectory.deleteRecursively()
    if (!relocatedDirectory.mkdirs()) throw PatchException("Could not create relocated MicroG DEX workspace")

    return dexFiles.sortedBy { it.first }.map { (index, bytes) ->
        val relocated = relocateEmbeddedDex(bytes, relocatedDirectory.resolve("classes$index.dex"))
        Supplier { ByteArrayInputStream(relocated) }
    }
}

private object GmsCorePresenceCheckFingerprint : Fingerprint(
    definingClass = GMS_SUPPORT_EXTENSION_CLASS,
    name = "checkGmsCore",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = "V",
    parameters = listOf("Landroid/app/Activity;")
)

/**
 * Merge MicroG's compiled resource package into the host table and archive. Keeping the package
 * out of the decoded resource workspace lets the patcher preserve it untouched while it encodes
 * YouTube's own changed resources.
 */
private fun addMicroGResourcesToHostPackageTable() {
    val resourceArchive = inputStreamFromBundledResource("embedded", "microg-resources.zip")
        ?: throw PatchException("Embedded MicroG resource payload is missing from this patch bundle")

    val tempRoot = fileWorkspace.resolve("embedded-microg-resource-merge")
    tempRoot.deleteRecursively()
    if (!tempRoot.mkdirs()) throw PatchException("Could not create MicroG resource merge workspace")
    val resourceApk = tempRoot.resolve("microg-resources.apk")
    resourceArchive.use { input -> resourceApk.outputStream().use { output -> input.copyTo(output) } }

    // Give MicroG's file-backed resources unique APK paths. They are copied directly into the
    // host archive below, so their Android resource names remain solely in the merged table.
    val remappedResourceApk = tempRoot.resolve("microg-resources-remapped.apk")
    val resourcePathMap = mutableMapOf<String, String>()
    val occupiedArchivePaths = listApkEntries("res/").toMutableSet()
    ZipFile(resourceApk).use { zip ->
        zip.entries().asSequence().filter { !it.isDirectory && it.name.startsWith("res/") }.forEach { entry ->
            val path = entry.name
            val slash = path.lastIndexOf('/')
            val directory = path.substring(0, slash + 1)
            val fileName = "morphe_microg_" + path.substring(slash + 1)
            var remappedPath = directory + fileName
            var suffix = 1
            while (remappedPath in occupiedArchivePaths) {
                remappedPath = directory + "morphe_microg_${suffix}_" + path.substring(slash + 1)
                suffix++
            }
            occupiedArchivePaths += remappedPath
            resourcePathMap[path] = remappedPath
        }
    }
    loadArsclibModule(resourceApk).use { module ->
        val tableBlock = invokeArsclib(module, "getTableBlock")!!
        invokeArsclib(invokeArsclib(tableBlock, "getStringPool")!!, "setKeepStringOrder", true)
        for (packageBlock in tableBlock as Iterable<*>) {
            if (packageBlock != null) {
                invokeArsclib(invokeArsclib(packageBlock, "getSpecStringPool")!!, "setKeepStringOrder", true)
            }
        }
        val microGPackage = findArsclibPackage(tableBlock, GMS_PREFIX)
        val specTypePairs = invokeArsclib(microGPackage, "listSpecTypePairs") as Iterable<*>
        for (specTypePair in specTypePairs) {
            if (specTypePair == null) continue
            val configurations = (invokeArsclib(specTypePair, "uniqueConfigs") as Iterator<*>).asSequence().toList()
            val resources = invokeArsclib(specTypePair, "getResources") as Iterator<*>
            while (resources.hasNext()) {
                val resource = resources.next() ?: continue
                for (configuration in configurations) {
                    val value = invokeArsclib(resource, "get", configuration) ?: continue
                    val oldPath = invokeArsclib(value, "getDataAsString") as? String
                    val newPath = resourcePathMap[oldPath]
                    if (newPath != null) invokeArsclib(value, "setDataAsString", newPath)
                }
            }
        }
        // Resource paths are length-prefixed strings in the table's global string pool.
        // Updating them changes chunk offsets, so rebuild the table before serializing it.
        invokeArsclib(tableBlock, "refresh")
        ZipFile(resourceApk).use { inputZip ->
            ZipOutputStream(remappedResourceApk.outputStream()).use { outputZip ->
                inputZip.entries().asSequence().filterNot { it.isDirectory }.forEach { entry ->
                    val newName = resourcePathMap[entry.name] ?: entry.name
                    outputZip.putNextEntry(ZipEntry(newName))
                    if (entry.name == "resources.arsc") {
                        outputZip.write(invokeArsclib(tableBlock, "getBytes") as ByteArray)
                    } else {
                        inputZip.getInputStream(entry).use { input ->
                            val bytes = input.readBytes()
                            outputZip.write(
                                // AAPT2 resource archives use flattened names such as res/-1.xml,
                                // so checking for res/layout misses dependency layouts entirely.
                                if (entry.name.startsWith("res/") && entry.name.endsWith(".xml")) {
                                    rewriteEmbeddedToolbarLayout(bytes)
                                } else bytes
                            )
                        }
                    }
                    outputZip.closeEntry()
                }
            }
        }
    }

    val decodedRoot = tempRoot.resolve("decoded")
    val microGPackageDirectory: File
    val microGAssetsDirectory: File
    loadArsclibModule(remappedResourceApk).use { module ->
        val decoderClass = Class.forName("com.reandroid.apk.ApkModuleXmlDecoder")
        val decoder = decoderClass.constructors.first { it.parameterCount == 1 }.newInstance(module)
        // Decode values/public.xml for the resource package catalog. File-backed resources are
        // kept in the APK archive rather than staged in the patcher's res/ workspace.
        invokeArsclib(decoder, "setKeepResPath", true)
        invokeArsclib(decoder, "decode", decodedRoot)

        val resourcePackages = decodedRoot.resolve("resources").listFiles()?.filter { directory ->
            File(directory, "res/values/public.xml").isFile
        }.orEmpty()
        if (resourcePackages.size != 1) {
            throw PatchException("Expected one embedded MicroG resource package, found ${resourcePackages.size}")
        }
        microGPackageDirectory = resourcePackages.single()
        val publicXml = File(microGPackageDirectory, "res/values/public.xml").readText()
        val packageId = Regex("\\bid\\s*=\\s*\"0x([0-9a-fA-F]+)\"").find(publicXml)
            ?.groupValues?.get(1)?.toIntOrNull(16)
        val packageName = Regex("\\bpackage\\s*=\\s*\"([^\"]+)\"").find(publicXml)
            ?.groupValues?.get(1)
        if (packageId != 0x80 || packageName != GMS_PREFIX) {
            throw PatchException("Unexpected MicroG resource package: $packageName (0x${packageId?.toString(16) ?: "?"})")
        }
        microGAssetsDirectory = decodedRoot.resolve("root/assets")
    }

    val resourceContextClass = resourceContext.javaClass
    val coderField = resourceContextClass.getDeclaredField("resourceCoder").apply { isAccessible = true }
    val coder = coderField.get(resourceContext)

    // Merge MicroG's package into the exact table the resource encoder will write. It stays out of
    // the patcher's decoded package catalog so only YouTube's changed resource files are encoded.
    val inputModule = invokeResourceCoder(coder, "inputModule")!!
    val inputTableBlock = invokeArsclib(inputModule, "getTableBlock")!!
    loadArsclibModule(remappedResourceApk).use { module ->
        val microGTableBlock = invokeArsclib(module, "getTableBlock")!!
        invokeArsclib(invokeArsclib(inputTableBlock, "getStringPool")!!, "setKeepStringOrder", true)
        for (packageBlock in inputTableBlock as Iterable<*>) {
            if (packageBlock != null) {
                invokeArsclib(invokeArsclib(packageBlock, "getSpecStringPool")!!, "setKeepStringOrder", true)
            }
        }
        invokeArsclib(invokeArsclib(microGTableBlock, "getStringPool")!!, "setKeepStringOrder", true)
        for (packageBlock in microGTableBlock as Iterable<*>) {
            if (packageBlock != null) {
                invokeArsclib(invokeArsclib(packageBlock, "getSpecStringPool")!!, "setKeepStringOrder", true)
            }
        }
        val alreadyContainsMicroG = try {
            findArsclibPackage(inputTableBlock, GMS_PREFIX)
            true
        } catch (_: PatchException) {
            false
        }
        if (alreadyContainsMicroG) {
            throw PatchException("The patched APK already contains the MicroG resource package $GMS_PREFIX")
        }
        fixEmbeddedMicroGThemeInheritance(microGTableBlock)
        invokeArsclib(inputTableBlock, "merge", microGTableBlock, false)
        invokeArsclib(inputTableBlock, "refresh")
        findArsclibPackage(inputTableBlock, GMS_PREFIX)
    }

    // The merged table already points to these unique paths. Add the compiled files directly to
    // the host module so the incremental encoder never tries to infer their resource names from
    // archive filenames or treats a synthetic directory as an Android resource type.
    val resourceFilesDirectory = tempRoot.resolve("host-resource-files")
    ZipFile(remappedResourceApk).use { zip ->
        zip.entries().asSequence().filter { entry ->
            !entry.isDirectory && entry.name.startsWith("res/") &&
                !entry.name.substringAfter("res/").substringBefore('/').startsWith("values")
        }.forEach { entry ->
            val file = resourceFilesDirectory.resolve(entry.name)
            file.parentFile.mkdirs()
            zip.getInputStream(entry).use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            val sourceClass = Class.forName("com.reandroid.archive.FileInputSource")
            val source = sourceClass.getConstructor(File::class.java, String::class.java)
                .newInstance(file, entry.name)
            invokeArsclib(inputModule, "add", source)
        }
    }

    if (microGAssetsDirectory.isDirectory) {
        Files.walk(microGAssetsDirectory.toPath()).use { paths ->
            paths.filter { Files.isRegularFile(it) }.forEach { source ->
                val relativePath = microGAssetsDirectory.toPath().relativize(source).toString().replace(File.separatorChar, '/')
                // These ART optimization profiles describe MicroG as a standalone APK and do not
                // apply after its DEX is merged into YouTube. YouTube also ships its own profile.
                if (relativePath.startsWith("dexopt/")) return@forEach
                val archivePath = "assets/$relativePath"
                val target = resourceFile(archivePath, copy = false)
                if (listApkEntries(archivePath).isNotEmpty()) {
                    val existing = resourceFile(archivePath).readBytes()
                    if (!existing.contentEquals(Files.readAllBytes(source))) {
                        throw PatchException("MicroG asset conflicts with a YouTube asset: $archivePath")
                    }
                } else {
                    target.parentFile.mkdirs()
                    Files.copy(source, target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            }
        }
    }
}

private val embeddedGmsCoreResourcePatch = resourcePatch {
    execute {
        addMicroGResourcesToHostPackageTable()

        setOrGetFallbackPackageName(MORPHE_YOUTUBE_PACKAGE_NAME)
        addEmbeddedRuntimeManifest()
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
