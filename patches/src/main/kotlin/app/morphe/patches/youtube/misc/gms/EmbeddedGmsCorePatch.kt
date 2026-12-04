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
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21c
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableStringReference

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

        fun addActivity(name: String, vararg actions: String, process: String? = null, exported: Boolean = true) {
            if (application.elements("activity").any { it.attribute("android:name") == name }) return
            application.appendChild("activity") {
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
        // AccountManager and Google Sign-In resolve these through the manifest; embedding their
        // implementation classes without declarations leaves the sign-in UI unreachable.
        addActivity(
            "org.microg.tools.AccountPickerActivity",
            "$GMS_PREFIX.android.gms.common.account.CHOOSE_ACCOUNT",
            "$GMS_PREFIX.android.gms.common.account.CHOOSE_ACCOUNT_USERTILE",
            process = ":ui",
        )
        addActivity("org.microg.gms.auth.AskPermissionActivity", process = ":ui", exported = false)
        addActivity("org.microg.gms.auth.AskPackageOverrideActivity", process = ":ui", exported = false)
        addActivity("org.microg.gms.auth.TokenActivity", process = ":ui")
        addActivity(
            "org.microg.gms.auth.signin.AuthSignInActivity",
            "$GMS_PREFIX.android.gms.auth.GOOGLE_SIGN_IN",
            process = ":ui",
        )
        addActivity(
            "org.microg.gms.auth.signin.AssistedSignInActivity",
            "$GMS_PREFIX.android.gms.auth.api.credentials.ASSISTED_SIGNIN",
            process = ":ui",
        )
        if (application.elements("provider").none { it.attribute("android:name") == "org.microg.gms.auth.AccountContentProvider" }) {
            application.appendChild("provider") {
                setAttribute("android:name", "org.microg.gms.auth.AccountContentProvider")
                setAttribute("android:authorities", "$GMS_PREFIX.auth.accounts")
                setAttribute("android:exported", "true")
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

/** Register a package-specific decoded resource alias for the patcher's shared PathMap. */
@Suppress("UNCHECKED_CAST")
private fun addResourcePathAlias(coder: Any, alias: String, archivePath: String) {
    val pathMapField = coder.javaClass.getDeclaredField("pathMap").apply { isAccessible = true }
    val pathMap = pathMapField.get(coder)
    val nameToAlias = pathMap.javaClass.getDeclaredField("nameToAlias").apply { isAccessible = true }
        .get(pathMap) as MutableMap<String, String>
    val aliasToName = pathMap.javaClass.getDeclaredField("aliasToName").apply { isAccessible = true }
        .get(pathMap) as MutableMap<String, String>

    val previousArchive = aliasToName[alias]
    if (previousArchive != null && previousArchive != archivePath) {
        throw PatchException("MicroG resource alias conflicts with an existing resource path: $alias")
    }
    val previousAlias = nameToAlias[archivePath]
    if (previousAlias != null && previousAlias != alias) {
        throw PatchException("MicroG resource archive path is already mapped: $archivePath")
    }
    nameToAlias[archivePath] = alias
    aliasToName[alias] = archivePath
}

/**
 * Add MicroG's compiled resource package to the patcher's resource workspace as its own package
 * (resource package id 0x80). The patcher then writes its strings, layouts, XML and files directly
 * into the patched APK's resources.arsc and res/ entries; no runtime ResourcesLoader is needed.
 */
private fun addMicroGResourcesToHostPackageTable() {
    val resourceArchive = inputStreamFromBundledResource("embedded", "microg-resources.zip")
        ?: throw PatchException("Embedded MicroG resource payload is missing from this patch bundle")

    val tempRoot = fileWorkspace.resolve("embedded-microg-resource-merge")
    tempRoot.deleteRecursively()
    if (!tempRoot.mkdirs()) throw PatchException("Could not create MicroG resource merge workspace")
    val resourceApk = tempRoot.resolve("microg-resources.apk")
    resourceArchive.use { input -> resourceApk.outputStream().use { output -> input.copyTo(output) } }

    // Give MicroG's file-backed resources unique APK paths. Keep the decoded alias filename
    // unchanged, since ARSCLib derives the Android resource name from it while encoding.
    val remappedResourceApk = tempRoot.resolve("microg-resources-remapped.apk")
    val resourcePathMap = mutableMapOf<String, String>()
    val reverseResourcePathMap = mutableMapOf<String, String>()
    ZipFile(resourceApk).use { zip ->
        zip.entries().asSequence().filter { !it.isDirectory && it.name.startsWith("res/") }.forEach { entry ->
            val path = entry.name
            val slash = path.lastIndexOf('/')
            val fileName = path.substring(slash + 1)
            val remappedPath = path.substring(0, slash + 1) + "morphe_microg_" + fileName
            if (reverseResourcePathMap.put(remappedPath, path) != null) {
                throw PatchException("Duplicate remapped MicroG resource path: $remappedPath")
            }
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
                        inputZip.getInputStream(entry).use { it.copyTo(outputZip) }
                    }
                    outputZip.closeEntry()
                }
            }
        }
    }

    val decodedRoot = tempRoot.resolve("decoded")
    val microGPackageDirectory: File
    val microGAssetsDirectory: File
    var microGPackageId: Int? = null
    var microGPackageName: String? = null
    loadArsclibModule(remappedResourceApk).use { module ->
        val decoderClass = Class.forName("com.reandroid.apk.ApkModuleXmlDecoder")
        val decoder = decoderClass.constructors.first { it.parameterCount == 1 }.newInstance(module)
        // Keep the remapped APK entry names while decoding. The package files are copied below
        // under unique aliases that retain the original Android resource filenames.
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
        microGPackageId = packageId
        microGPackageName = packageName
        microGAssetsDirectory = decodedRoot.resolve("root/assets")
    }

    // The patcher keeps package workspaces in an internal map. Registering the decoded package
    // here lets its normal ARSCLib encoder preserve package id 0x80 beside YouTube's 0x7f table.
    // The runtime patcher API has no public add-resource-package method yet.
    val resourceContextClass = resourceContext.javaClass
    val coderField = resourceContextClass.getDeclaredField("resourceCoder").apply { isAccessible = true }
    val coder = coderField.get(resourceContext)
    val coderClass = coder.javaClass
    val workingDirectory = coderClass.getDeclaredField("workingDir").apply { isAccessible = true }
        .get(coder) as File

    // Add MicroG's package to the exact table the incremental resource encoder will write. Merely
    // registering its decoded directory is insufficient: without the package block, the encoder
    // falls back to YouTube's package and writes 0x80 resource IDs into the wrong package.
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
        invokeArsclib(inputTableBlock, "merge", microGTableBlock, false)
        invokeArsclib(inputTableBlock, "refresh")
        findArsclibPackage(inputTableBlock, GMS_PREFIX)
    }

    @Suppress("UNCHECKED_CAST")
    val packageDirectories = coderClass.getDeclaredField("packageDirectories").apply { isAccessible = true }
        .get(coder) as MutableMap<String, File>

    if (packageDirectories.containsKey(GMS_PREFIX)) {
        throw PatchException("The patched APK already contains the MicroG resource package $GMS_PREFIX")
    }
    packageDirectories.values.forEach { existingPackageDirectory ->
        val metadataFile = File(existingPackageDirectory, "package.json")
        val existingPackageId = metadataFile.takeIf { it.isFile }?.readText()
            ?.let { Regex("\\\"package_id\\\"\\s*:\\s*(\\d+)").find(it)?.groupValues?.get(1)?.toIntOrNull() }
        if (existingPackageId == 0x80) {
            throw PatchException("The patched APK already uses resource package id 0x80")
        }
    }

    val targetPackageDirectory = workingDirectory.resolve("resources/morphe-microg-package")
    targetPackageDirectory.deleteRecursively()
    targetPackageDirectory.mkdirs()
    Files.walk(microGPackageDirectory.toPath()).use { paths ->
        paths.filter { Files.isRegularFile(it) }.forEach { source ->
            val destination = targetPackageDirectory.toPath().resolve(microGPackageDirectory.toPath().relativize(source))
            Files.createDirectories(destination.parent)
            Files.copy(source, destination, StandardCopyOption.REPLACE_EXISTING)
        }
    }
    // With keepResPath enabled, ARSCLib decodes file-backed resources to a shared res-files tree.
    // Put each file under a package-specific alias. Its filename and final parent directory retain
    // the Android resource name and qualifiers; PathMap directs the encoder to the unique APK path.
    val decodedResourceFiles = decodedRoot.resolve("res-files/res")
    if (decodedResourceFiles.isDirectory) {
        Files.walk(decodedResourceFiles.toPath()).use { paths ->
            paths.filter { Files.isRegularFile(it) }.forEach { source ->
                val remappedPath = "res/" + decodedResourceFiles.toPath().relativize(source)
                    .toString().replace(File.separatorChar, '/')
                val originalPath = reverseResourcePathMap[remappedPath]
                    ?: throw PatchException("No original MicroG resource path for $remappedPath")
                val alias = "res/.morphe_microg/" + originalPath.removePrefix("res/")
                val destination = targetPackageDirectory.toPath().resolve(alias)
                Files.createDirectories(destination.parent)
                Files.copy(source, destination, StandardCopyOption.REPLACE_EXISTING)
                addResourcePathAlias(coder, alias, remappedPath)
            }
        }
    }
    File(targetPackageDirectory, "package.json").writeText(
        "{\"package_id\":${microGPackageId ?: throw PatchException("MicroG resource package ID is missing")}," +
            "\"package_name\":\"${microGPackageName ?: throw PatchException("MicroG resource package name is missing")}\"}"
    )
    packageDirectories[GMS_PREFIX] = targetPackageDirectory

    // The decoder's package catalog is read by the encoder before it chooses which package IDs to
    // preserve. Add MicroG there as well as to packageDirectories, using its stable 0x80 ID.
    val decoder = coderClass.getDeclaredField("onRequestDecoder").apply { isAccessible = true }.get(coder)
        ?: throw PatchException("On-request resource decoder is missing")
    val decoderPackages = decoder.javaClass.getDeclaredField("packages").apply { isAccessible = true }
        .get(decoder) as MutableMap<String, Any>
    val decodablePackageClass = decoderPackages.values.firstOrNull()?.javaClass
        ?: throw PatchException("Resource package catalog is empty")
    val decodablePackageConstructor = decodablePackageClass.declaredConstructors.firstOrNull {
        it.parameterCount == 3 && it.parameterTypes[0] == String::class.java &&
            it.parameterTypes[1] == Int::class.javaPrimitiveType && it.parameterTypes[2] == File::class.java
    } ?: throw PatchException("Resource package constructor was not found")
    decodablePackageConstructor.isAccessible = true
    val decodablePackage = decodablePackageConstructor.newInstance(GMS_PREFIX, 0x80, targetPackageDirectory)
    decoderPackages[GMS_PREFIX] = decodablePackage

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
