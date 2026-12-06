/*
 * Experimental embedded GmsCore patch.
 */

package app.morphe.patches.youtube.misc.gms

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.fileWorkspace
import app.morphe.patcher.patch.listApkEntries
import app.morphe.patcher.patch.resourceFile
import app.morphe.patcher.patch.resourceContext
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.xml.XmlElement
import app.morphe.patcher.string
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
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
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.ReferenceType
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11x
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction31c
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21c
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableStringReference
import com.android.tools.smali.dexlib2.rewriter.DexRewriter
import com.android.tools.smali.dexlib2.rewriter.Rewriter
import com.android.tools.smali.dexlib2.rewriter.RewriterModule
import com.android.tools.smali.dexlib2.rewriter.Rewriters
import com.android.tools.smali.dexlib2.writer.pool.DexPool

private const val C2DM_PREFIX = "app.rixhu.android.c2dm"
private const val MICROG_BASE_PACKAGE_NAME = "app.rixhu"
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

/** Give MicroG's Material alert-dialog overlay the Material 3 attributes its layouts require. */
private fun fixEmbeddedMicroGAlertDialogTheme(tableBlock: Any) {
    val microGPackage = findArsclibPackage(tableBlock, GMS_PREFIX)
    val dialogTheme = invokeArsclib(
        microGPackage,
        "getResource",
        "style",
        "Theme.Component.Material.AlertDialog",
    ) ?: throw PatchException("Embedded MicroG Material alert dialog theme is missing")
    val material3AlertTheme = invokeArsclib(
        microGPackage,
        "getResource",
        "style",
        "Theme.Material3.DayNight.Dialog.Alert",
    ) ?: throw PatchException("Embedded MicroG Material 3 alert dialog theme is missing")
    val parentId = invokeArsclib(material3AlertTheme, "getResourceId") as Int
    val entries = invokeArsclib(dialogTheme, "iterator") as Iterator<*>
    while (entries.hasNext()) {
        val entry = entries.next() ?: continue
        val styleEntry = invokeArsclib(entry, "getResTableMapEntry") ?: continue
        invokeArsclib(styleEntry, "setParentId", parentId)
    }
}

/** Rewrite a string resource that names a dependency class before resources are merged. */
private fun rewriteEmbeddedClassNameString(packageBlock: Any, resourceName: String) {
    val resource = invokeArsclib(packageBlock, "getResource", "string", resourceName)
        ?: throw PatchException("Embedded MicroG string resource $resourceName is missing")
    val entries = invokeArsclib(resource, "iterator") as Iterator<*>
    while (entries.hasNext()) {
        val entry = entries.next() ?: continue
        val value = invokeArsclib(entry, "getResValue") ?: continue
        val className = invokeArsclib(value, "getDataAsString") as? String ?: continue
        val relocatedName = relocateEmbeddedClassName(className)
        if (relocatedName != className) invokeArsclib(entry, "setDataAsString", relocatedName)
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
        // FragmentContainerView and navigation graph destinations name classes through XML
        // attributes rather than custom element tags. Keep those names in the same shaded
        // namespace as the relocated DEX classes (for example NavHostFragment).
        val attributes = invokeArsclib(element, "getAttributes") as Iterator<*>
        while (attributes.hasNext()) {
            val attribute = attributes.next() ?: continue
            val attributeName = invokeArsclib(attribute, "getName") as? String ?: continue
            if (attributeName != "name" && attributeName != "class") continue
            val value = invokeArsclib(attribute, "getDataAsString") as? String ?: continue
            val relocatedValue = relocateEmbeddedClassName(value)
            if (relocatedValue != value) {
                invokeArsclib(attribute, "setDataAsString", relocatedValue)
                changed = true
            }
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

/** Keep platform and MicroG entry points stable; isolate bundled libraries and GMS API models. */
private fun shouldRelocateEmbeddedClass(className: String): Boolean {
    val name = className.removePrefix("L").removeSuffix(";").replace('/', '.')
    return name.isNotEmpty() && !name.startsWith("[") &&
        !name.startsWith("android.") && !name.startsWith("java.") &&
        !name.startsWith("javax.") && !name.startsWith("dalvik.") &&
        !name.startsWith("sun.") && !name.startsWith("libcore.") &&
        !name.startsWith("org.xmlpull.") && !name.startsWith("org.xml.sax.") &&
        !name.startsWith("org.w3c.") && !name.startsWith("org.chromium.support_lib_boundary.") &&
        !name.startsWith("org.json.") &&
        !name.startsWith("org.microg.") && !name.startsWith("app.rixhu.") &&
        // YouTube ships classes under this namespace too. Leaving MicroG's SafeParcelable
        // models here makes its GetServiceRequest CREATOR resolve YouTube's Scope.CREATOR,
        // whose type is incompatible with MicroG's SafeParcelableCreatorAndWriter contract.
        (!name.startsWith("com.google.android.gms.") || name.startsWith("com.google.android.gms.common."))
}

private fun relocateEmbeddedClassName(className: String): String {
    val normalized = className.removePrefix("L").removeSuffix(";").replace('/', '.')
    // Keep Android drawable/layout tags such as vector, selector, and shape unchanged.
    if (!normalized.contains('.')) return className
    if (!shouldRelocateEmbeddedClass(normalized)) return className
    return EMBEDDED_SHADED_PREFIX + normalized
}

/** Import every activity and alias declared by the bundled MicroG runtime manifest. */
private fun mergeEmbeddedActivities(application: XmlElement) {
    val manifestStream = inputStreamFromBundledResource("embedded", "microg-runtime-components.xml")
        ?: throw PatchException("Embedded MicroG activity manifest is missing")

    val factory = DocumentBuilderFactory.newInstance().apply {
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        setFeature("http://xml.org/sax/features/external-general-entities", false)
        setFeature("http://xml.org/sax/features/external-parameter-entities", false)
    }
    val componentRoot = manifestStream.use { factory.newDocumentBuilder().parse(it).documentElement }

    fun normalizedValue(name: String, value: String): String {
        var normalized = value
            .replace("\${basePackageName}", MICROG_BASE_PACKAGE_NAME)
            // Match the standard MicroG build flavor, which keeps the launcher alias enabled.
            .replace("\${launcherIconEnabled}", "true")
        if (name == "android:name" || name == "android:targetActivity") {
            normalized = when {
                normalized.startsWith(".") -> "com.google.android.gms$normalized"
                !normalized.contains(".") -> "com.google.android.gms.$normalized"
                else -> normalized
            }
        }
        return normalized
    }

    fun copyAttributes(target: XmlElement, source: Element) {
        val attributes = source.attributes
        for (index in 0 until attributes.length) {
            val attribute = attributes.item(index)
            val name = attribute.nodeName
            if (name.startsWith("android:")) {
                target.setAttribute(name, normalizedValue(name, attribute.nodeValue))
            }
        }
    }

    fun copyChildren(target: XmlElement, source: Element) {
        var child: Node? = source.firstChild
        while (child != null) {
            if (child.nodeType == Node.ELEMENT_NODE) {
                val sourceChild = child as Element
                val targetChild = target.appendChild(sourceChild.tagName) { }
                copyAttributes(targetChild, sourceChild)
                copyChildren(targetChild, sourceChild)
            }
            child = child.nextSibling
        }
    }

    fun copyElement(parent: XmlElement, source: Element) {
        val tagName = source.tagName
        if (tagName != "activity" && tagName != "activity-alias") return
        val componentName = normalizedValue("android:name", source.getAttribute("android:name"))
        if (parent.elements(tagName).any { it.attribute("android:name") == componentName }) return

        val target = parent.appendChild(tagName) { }
        copyAttributes(target, source)
        copyChildren(target, source)
    }

    var component: Node? = componentRoot.firstChild
    while (component != null) {
        if (component.nodeType == Node.ELEMENT_NODE) copyElement(application, component as Element)
        component = component.nextSibling
    }
}

private fun relocateEmbeddedDex(bytes: ByteArray, output: File): ByteArray {
    val input = DexBackedDexFile.fromInputStream(Opcodes.getDefault(), ByteArrayInputStream(bytes))
    val rewriter = DexRewriter(object : RewriterModule() {
        override fun getInstructionRewriter(rewriters: Rewriters): Rewriter<Instruction> {
            val defaultRewriter = super.getInstructionRewriter(rewriters)
            return Rewriter { instruction ->
                val oldString = if (instruction is ReferenceInstruction && instruction.referenceType == ReferenceType.STRING) {
                    (instruction.reference as StringReference).string
                } else null
                val newString = when (oldString) {
                    // WorkManager otherwise opens the host YouTube database, which may use a
                    // different schema version. Keep MicroG's scheduler state in its own DB.
                    "androidx.work.workdb" -> "androidx.work.workdc"
                    // GmsCoreSupportPatch rewrites the host's account type to app.rixhu. Keep
                    // MicroG's inlined AuthConstants.DEFAULT_ACCOUNT_TYPE in sync with it.
                    "com.google" -> MICROG_BASE_PACKAGE_NAME
                    else -> null
                }
                if (newString != null && instruction is OneRegisterInstruction) {
                    // Preserve the original instruction width so branch and try offsets remain valid.
                    val newName = ImmutableStringReference(newString)
                    if (instruction.opcode == Opcode.CONST_STRING_JUMBO) {
                        BuilderInstruction31c(Opcode.CONST_STRING_JUMBO, instruction.registerA, newName)
                    } else {
                        BuilderInstruction21c(Opcode.CONST_STRING, instruction.registerA, newName)
                    }
                } else defaultRewriter.rewrite(instruction)
            }
        }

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

        // Keep all upstream MicroG activities and aliases available in the host. The curated
        // snapshot is generated from the bundled MicroG 7.4.0 manifest and retains their intent
        // filters, process, theme, export, and task settings.
        mergeEmbeddedActivities(application)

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
        addPermission("$MICROG_BASE_PACKAGE_NAME.android.gtalkservice.permission.GTALK_SERVICE", "signature")
        addPermission("$MICROG_BASE_PACKAGE_NAME.gms.STATUS_BROADCAST", "normal")
        addPermission("$GMS_PREFIX.auth.permission.GOOGLE_ACCOUNT_CHANGE", "signature")
        addPermission("$MORPHE_YOUTUBE_PACKAGE_NAME.permission.READ_SETTINGS", "signature")
        addPermission("$MORPHE_YOUTUBE_PACKAGE_NAME.permission.WRITE_SETTINGS", "signature")
        listOf(
            "android.permission.INTERNET",
            "android.permission.ACCESS_NETWORK_STATE",
            "android.permission.WAKE_LOCK",
            "android.permission.AUTHENTICATE_ACCOUNTS",
            "android.permission.GET_ACCOUNTS",
            "android.permission.USE_CREDENTIALS",
            "android.permission.PROVIDE_REMOTE_CREDENTIALS",
            "android.permission.PROVIDE_DEFAULT_ENABLED_CREDENTIAL_SERVICE",
            "android.permission.MANAGE_ACCOUNTS",
            "android.permission.READ_SYNC_SETTINGS",
            "android.permission.WRITE_SYNC_SETTINGS",
            "android.permission.READ_SYNC_STATS",
            "android.permission.RECEIVE_BOOT_COMPLETED",
            "android.permission.POST_NOTIFICATIONS",
            "android.permission.ACCESS_WIFI_STATE",
            "android.permission.FOREGROUND_SERVICE",
            "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK",
            "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
            "$MICROG_BASE_PACKAGE_NAME.android.gtalkservice.permission.GTALK_SERVICE",
            "$MICROG_BASE_PACKAGE_NAME.gms.STATUS_BROADCAST",
            "$GMS_PREFIX.auth.permission.GOOGLE_ACCOUNT_CHANGE",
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
        addReceiver("org.microg.gms.gcm.PushRegisterReceiver", true, ":persistent", "$MICROG_BASE_PACKAGE_NAME.iid.TOKEN_REQUEST")
        addReceiver(
            "org.microg.gms.gcm.GcmRegistrationReceiver", false, ":persistent",
            "$MICROG_BASE_PACKAGE_NAME.gms.gcm.CONNECTED", "$MICROG_BASE_PACKAGE_NAME.gms.gcm.REGISTER_ACCOUNT",
            "$MICROG_BASE_PACKAGE_NAME.gms.gcm.REGISTER_ALL_ACCOUNTS", "$C2DM_PREFIX.intent.RECEIVE",
        )
        addReceiver("org.microg.gms.gcm.SendReceiver", true, ":persistent", "$MICROG_BASE_PACKAGE_NAME.android.gcm.intent.SEND")
        addReceiver("org.microg.gms.gcm.ServiceInfoReceiver", false, ":persistent")
        addReceiver(
            "org.microg.gms.gcm.TriggerReceiver", true, ":persistent",
            "android.intent.action.BOOT_COMPLETED",
            "android.intent.action.AIRPLANE_MODE",
            "android.net.conn.CONNECTIVITY_CHANGE",
            "android.net.conn.BACKGROUND_DATA_SETTING_CHANGED",
            "$MICROG_BASE_PACKAGE_NAME.gms.gcm.RECONNECT",
            "android.intent.action.MY_PACKAGE_REPLACED",
            "android.intent.action.PACKAGE_RESTARTED",
        )
        addReceiver("org.microg.gms.checkin.TriggerReceiver", true, null,
            "android.intent.action.BOOT_COMPLETED", "android.intent.action.AIRPLANE_MODE",
            "android.server.checkin.CHECKIN", "android.intent.action.MY_PACKAGE_REPLACED",
            "android.intent.action.PACKAGE_RESTARTED",
        )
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
                setAttribute("android:value", "1")
            }
        }

        addService("com.google.android.gms.auth.GetToken", true)
        addService("org.microg.gms.signin.SignInService", true, action = "$GMS_PREFIX.signin.service.START")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.signin.SignInService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.signin.service.START") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
            }
        addService("org.microg.gms.auth.signin.AuthSignInService", true, action = "$GMS_PREFIX.auth.api.signin.service.START")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.auth.signin.AuthSignInService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.auth.api.signin.service.START") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
            }
        addService("org.microg.gms.auth.signin.SignInConfigurationService", false)
        addService("org.microg.gms.auth.credentials.CredentialsService", true)
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.auth.credentials.CredentialsService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "$GMS_PREFIX.auth.api.credentials.service.START") }
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.auth.api.credentials.service.START") }
            }
        addService("org.microg.gms.auth.proxy.AuthProxyService", true)
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.auth.proxy.AuthProxyService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "$GMS_PREFIX.auth.service.START") }
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.auth.service.START") }
            }
        addService("org.microg.gms.auth.appcert.AppCertService", true, action = "$GMS_PREFIX.auth.be.appcert.AppCertService")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.auth.appcert.AppCertService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.auth.be.appcert.AppCertService") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
            }
        addService("org.microg.gms.credential.CredentialManagerService", true, action = "$GMS_PREFIX.credential.manager.service.firstparty.START")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.credential.CredentialManagerService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.credential.manager.service.firstparty.START") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
            }
        addService("org.microg.gms.auth.credentials.identity.AuthorizationService", true, action = "$GMS_PREFIX.auth.api.identity.service.authorization.START")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.auth.credentials.identity.AuthorizationService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.auth.api.identity.service.authorization.START") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
            }
        addService("org.microg.gms.auth.credentials.identity.IdentitySignInService", true, action = "$GMS_PREFIX.auth.api.identity.service.signin.START")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.auth.credentials.identity.IdentitySignInService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.auth.api.identity.service.signin.START") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
            }
        addService("org.microg.gms.auth.folsom.KeyRetrievalService", true, action = "$GMS_PREFIX.auth.key.retrieval.service.START")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.auth.folsom.KeyRetrievalService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.auth.key.retrieval.service.START") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
            }
        addService("org.microg.gms.auth.account.data.AccountDataService", true, action = "$GMS_PREFIX.auth.account.data.service.START")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.auth.account.data.AccountDataService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.auth.account.data.service.START") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
            }
        addService("org.microg.gms.potokens.PoTokensService", true, action = "$GMS_PREFIX.potokens.service.START")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.potokens.PoTokensService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.potokens.service.START") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
            }
        addService("org.microg.gms.people.PeopleService", true, action = "$GMS_PREFIX.people.service.START")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.people.PeopleService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.people.service.START") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
            }
        addService("org.microg.gms.DummyService", true)
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.DummyService" }
            .appendChild("intent-filter") {
                listOf(
                    "com.google.android.gms.accounts.ACCOUNT_SERVICE",
                    "$GMS_PREFIX.accounts.ACCOUNT_SERVICE",
                    "$GMS_PREFIX.auth.account.authapi.START",
                    "$GMS_PREFIX.auth.account.authenticator.auto.service.START",
                    "$GMS_PREFIX.auth.account.authenticator.chromeos.START",
                    "$GMS_PREFIX.auth.account.authenticator.tv.service.START",
                    "$GMS_PREFIX.auth.api.identity.service.credentialsaving.START",
                    "$GMS_PREFIX.auth.api.phone.service.InternalService.START",
                    "$GMS_PREFIX.auth.config.service.START",
                    "$GMS_PREFIX.auth.cryptauth.cryptauthservice.START",
                    "$GMS_PREFIX.auth.proximity.START",
                    "$GMS_PREFIX.auth.proximity.devicesyncservice.START",
                    "$GMS_PREFIX.auth.proximity.securechannelservice.START",
                    "$GMS_PREFIX.carrierauth.service.START",
                    "$GMS_PREFIX.clearcut.service.START",
                    "$GMS_PREFIX.facs.internal.service.START",
                    "$GMS_PREFIX.people.contactssync.service.START",
                    "$GMS_PREFIX.plus.service.START",
                    "$GMS_PREFIX.plus.service.internal.START",
                    "$GMS_PREFIX.plus.service.default.INTENT",
                    "$GMS_PREFIX.plus.service.image.INTENT",
                    "$GMS_PREFIX.pseudonymous.service.START",
                    "$GMS_PREFIX.setup.auth.SecondDeviceAuth.START",
                    "$GMS_PREFIX.smartdevice.setup.accounts.AccountsService.START",
                    "$GMS_PREFIX.usagereporting.service.START",
                ).forEach { actionName ->
                    appendChild("action") { setAttribute("android:name", actionName) }
                }
            }
        listOf(
            "PasswordAndPasskeyService" to "@xml/credentials_provider_passkey",
            "RemoteService" to "@xml/credentials_provider_remote",
            "GoogleIdService" to "@xml/credentials_provider_google_id",
        ).forEach { (serviceName, providerMetadata) ->
            val componentName = "com.google.android.gms.auth.api.credentials.credman.service.$serviceName"
            if (application.elements("service").none { it.attribute("android:name") == componentName }) {
                application.appendChild("service") {
                    setAttribute("android:name", componentName)
                    setAttribute("android:permission", "android.permission.BIND_CREDENTIAL_PROVIDER_SERVICE")
                    setAttribute("android:exported", "true")
                    appendChild("intent-filter") {
                        appendChild("action") { setAttribute("android:name", "android.service.credentials.CredentialProviderService") }
                    }
                    appendChild("meta-data") {
                        setAttribute("android:name", "android.credentials.provider")
                        setAttribute("android:resource", providerMetadata)
                    }
                }
            }
        }
        addReceiver("org.microg.gms.auth.gcm.GcmReceiver", false, ":persistent", "app.rixhu.gms.gcm.MESSAGE_RECEIVE", "app.rixhu.gms.gcm.NOTIFY_COMPLETE")
        addService("org.microg.gms.auth.gcm.GcmReceiverService", false, ":persistent")

        if (application.elements("activity").none { it.attribute("android:name") == "org.microg.gms.ui.MainSettingsActivity" }) {
            application.appendChild("activity") {
                setAttribute("android:name", "org.microg.gms.ui.MainSettingsActivity")
                setAttribute("android:exported", "true")
                setAttribute("android:theme", "@style/Theme.App")
                setAttribute("android:taskAffinity", "org.microg.gms.settings")
                setAttribute("android:process", ":ui")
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
                    appendChild("action") { setAttribute("android:name", "$MICROG_BASE_PACKAGE_NAME.gms.settings.CHECKIN_SETTINGS") }
                    appendChild("action") { setAttribute("android:name", "$MICROG_BASE_PACKAGE_NAME.gms.settings.GCM_SETTINGS") }
                    appendChild("action") { setAttribute("android:name", "$MICROG_BASE_PACKAGE_NAME.gms.settings.MICROG_APP_GCM_SETTINGS") }
                    appendChild("action") { setAttribute("android:name", "$GMS_PREFIX.settings.EXPOSURE_NOTIFICATION_SETTINGS") }
                    appendChild("action") { setAttribute("android:name", "$GMS_PREFIX.settings.ADM_SETTINGS") }
                    appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
                }
            }
        }
        // The embedded source manifest already declares this activity without an activity
        // theme. Since its application now belongs to YouTube, it would otherwise inherit
        // YouTube's theme instead of MicroG's UI theme.
        application.elements("activity")
            .first { it.attribute("android:name") == "org.microg.gms.ui.MainSettingsActivity" }
            .apply {
                setAttribute("android:theme", "@style/Theme.App")
                setAttribute("android:process", ":ui")
                val settingsActions = listOf(
                    "$MICROG_BASE_PACKAGE_NAME.gms.settings.CHECKIN_SETTINGS",
                    "$MICROG_BASE_PACKAGE_NAME.gms.settings.GCM_SETTINGS",
                    "$MICROG_BASE_PACKAGE_NAME.gms.settings.MICROG_APP_GCM_SETTINGS",
                    "$GMS_PREFIX.settings.EXPOSURE_NOTIFICATION_SETTINGS",
                    "$GMS_PREFIX.settings.ADM_SETTINGS",
                )
                val existingActions = elements("intent-filter")
                    .flatMap { it.elements("action") }
                    .mapNotNull { it.attribute("android:name") }
                    .toSet()
                val missingActions = settingsActions.filterNot(existingActions::contains)
                if (missingActions.isNotEmpty()) {
                    appendChild("intent-filter") {
                        missingActions.forEach { actionName ->
                            appendChild("action") { setAttribute("android:name", actionName) }
                        }
                        appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
                    }
                }
            }
        val settingsAlias = application.elements("activity-alias")
            .firstOrNull { it.attribute("android:name") == "org.microg.gms.ui.SettingsActivity" }
            ?: application.appendChild("activity-alias") {
                setAttribute("android:name", "org.microg.gms.ui.SettingsActivity")
                appendChild("intent-filter") {
                    appendChild("action") { setAttribute("android:name", "android.intent.action.APPLICATION_PREFERENCES") }
                    appendChild("action") { setAttribute("android:name", "android.intent.action.MAIN") }
                    appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
                    appendChild("category") { setAttribute("android:name", "android.intent.category.INFO") }
                }
            }
        settingsAlias.apply {
            // The shared settings preference explicitly targets this upstream MicroG alias.
            // Normalize an existing embedded declaration too, instead of only adding an alias
            // when absent; source manifests can already contain a stale target or export flag.
            setAttribute("android:targetActivity", "org.microg.gms.ui.MainSettingsActivity")
            setAttribute("android:exported", "true")
            setAttribute("android:theme", "@style/Theme.App")
            setAttribute("android:process", ":ui")
            setAttribute("android:taskAffinity", "org.microg.gms.settings")
        }
        if (application.elements("activity-alias").none { it.attribute("android:name") == "com.google.android.gms.app.settings.GoogleSettingsLink" }) {
            application.appendChild("activity-alias") {
                setAttribute("android:name", "com.google.android.gms.app.settings.GoogleSettingsLink")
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
        val settingsProvider = application.elements("provider")
            .firstOrNull { it.attribute("android:name") == "org.microg.gms.settings.SettingsProvider" }
            ?: application.appendChild("provider") {
                setAttribute("android:name", "org.microg.gms.settings.SettingsProvider")
                setAttribute("android:exported", "true")
                setAttribute("android:grantUriPermissions", "true")
            }
        // The merged MicroG manifest still carries its standalone applicationId in this
        // authority. SettingsContract derives it from the host package at runtime, so rewrite
        // the existing provider too, or login's first check-in preference query returns null.
        settingsProvider.setAttribute("android:authorities", "$MORPHE_YOUTUBE_PACKAGE_NAME.microg.settings")
        settingsProvider.setAttribute("android:exported", "true")
        settingsProvider.setAttribute("android:grantUriPermissions", "true")
        settingsProvider.setAttribute("android:readPermission", "$MORPHE_YOUTUBE_PACKAGE_NAME.permission.READ_SETTINGS")
        settingsProvider.setAttribute("android:writePermission", "$MORPHE_YOUTUBE_PACKAGE_NAME.permission.WRITE_SETTINGS")
        fun addProvider(name: String, authority: String, exported: Boolean, grantUriPermissions: Boolean = false, process: String? = null) {
            if (application.elements("provider").any { it.attribute("android:name") == name }) return
            application.appendChild("provider") {
                setAttribute("android:name", name)
                setAttribute("android:authorities", authority)
                setAttribute("android:exported", exported.toString())
                if (grantUriPermissions) setAttribute("android:grantUriPermissions", "true")
                process?.let { setAttribute("android:process", it) }
            }
        }
        addProvider("org.microg.gms.feeds.SubscribedFeedsProvider", "app.rixhu.android.gsf.subscribedfeeds", true)
        addProvider("org.microg.gms.phenotype.ConfigurationProvider", "app.rixhu.android.gms.phenotype", true)
        addProvider("org.microg.gms.settings.GmsFileProvider", "app.rixhu.android.gms.fileprovider", false, grantUriPermissions = true)
        addProvider("org.microg.gms.chimera.ServiceProvider", "app.rixhu.android.gms.chimera", true)
        application.elements("provider").first { it.attribute("android:name") == "org.microg.gms.settings.GmsFileProvider" }
            .appendChild("meta-data") {
                setAttribute("android:name", "android.support.FILE_PROVIDER_PATHS")
                setAttribute("android:resource", "@xml/file_provider_paths")
            }
        addProvider("org.microg.gms.embedded.shaded.androidx.startup.InitializationProvider", "$MORPHE_YOUTUBE_PACKAGE_NAME.androidx-startup", false)
        application.elements("provider").firstOrNull { it.attribute("android:name") == "org.microg.gms.embedded.shaded.androidx.startup.InitializationProvider" }
            ?.apply {
                listOf(
                    "org.microg.gms.phenotype.PhenotypeInitializer",
                    "org.microg.gms.embedded.shaded.androidx.work.WorkManagerInitializer",
                    "org.microg.gms.embedded.shaded.androidx.emoji2.text.EmojiCompatInitializer",
                    "org.microg.gms.embedded.shaded.androidx.lifecycle.ProcessLifecycleInitializer",
                    "org.microg.gms.embedded.shaded.okhttp3.internal.platform.PlatformInitializer",
                    "org.microg.gms.embedded.shaded.androidx.profileinstaller.ProfileInstallerInitializer",
                ).forEach { initializer ->
                    appendChild("meta-data") {
                        setAttribute("android:name", initializer)
                        setAttribute("android:value", "androidx.startup")
                    }
                }
            }
        addReceiver("org.microg.gms.phenotype.PhenotypePackageReceiver", false, null,
            "android.intent.action.BOOT_COMPLETED", "android.intent.action.MY_PACKAGE_REPLACED",
        )
        application.elements("receiver").first { it.attribute("android:name") == "org.microg.gms.phenotype.PhenotypePackageReceiver" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "android.intent.action.PACKAGE_FULLY_REMOVED") }
                appendChild("action") { setAttribute("android:name", "android.intent.action.PACKAGE_DATA_CLEARED") }
                appendChild("data") { setAttribute("android:scheme", "package") }
            }
        addService("org.microg.gms.phenotype.PhenotypeService", true, action = "$GMS_PREFIX.phenotype.service.START")

        fun addActivity(
            name: String,
            vararg actions: String,
            exported: Boolean = true,
            theme: String? = "@style/Theme.App",
            excludeFromRecents: Boolean = false,
            launchMode: String? = null,
            configChanges: String? = null,
            windowSoftInputMode: String? = null,
            process: String? = null,
        ) {
            val activity = application.elements("activity")
                .firstOrNull { it.attribute("android:name") == name }
                ?: application.appendChild("activity") { setAttribute("android:name", name) }
            activity.apply {
                setAttribute("android:name", name)
                setAttribute("android:exported", exported.toString())
                theme?.let { setAttribute("android:theme", it) }
                if (excludeFromRecents) setAttribute("android:excludeFromRecents", "true")
                launchMode?.let { setAttribute("android:launchMode", it) }
                configChanges?.let { setAttribute("android:configChanges", it) }
                windowSoftInputMode?.let { setAttribute("android:windowSoftInputMode", it) }
                process?.let { setAttribute("android:process", it) }
                val existingActions = elements("intent-filter")
                    .flatMap { it.elements("action") }
                    .mapNotNull { it.attribute("android:name") }
                    .toSet()
                val missingActions = actions.filterNot(existingActions::contains)
                if (missingActions.isNotEmpty()) {
                    appendChild("intent-filter") {
                        missingActions.forEach { actionName ->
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
            "com.google.android.gms.common.account.CHOOSE_ACCOUNT",
            "com.google.android.gms.common.account.CHOOSE_ACCOUNT_USERTILE",
            theme = "@style/Theme.App.DayNight.Dialog.Alert.NoActionBar",
            excludeFromRecents = true,
            process = ":ui",
        )
        addActivity(
            "org.microg.gms.auth.AskPermissionActivity", exported = false,
            theme = "@style/Theme.AppCompat.DayNight.Dialog", excludeFromRecents = true, process = ":ui",
        )
        addActivity(
            "org.microg.gms.auth.AskPackageOverrideActivity", exported = false,
            theme = "@style/Theme.App.Translucent", excludeFromRecents = true, process = ":ui",
        )
        addActivity("com.google.android.gms.auth.TokenActivity", process = ":ui")
        addActivity(
            "org.microg.gms.auth.signin.AuthSignInActivity",
            "$GMS_PREFIX.android.gms.auth.GOOGLE_SIGN_IN",
            "com.google.android.gms.auth.GOOGLE_SIGN_IN",
            theme = "@style/Theme.App.DayNight.Dialog.Alert.NoActionBar",
            configChanges = "keyboardHidden|keyboard|orientation|screenSize",
            process = ":ui",
        )
        addActivity(
            "org.microg.gms.auth.signin.AssistedSignInActivity",
            "$GMS_PREFIX.android.gms.auth.api.credentials.ASSISTED_SIGNIN",
            "com.google.android.gms.auth.api.credentials.ASSISTED_SIGNIN",
            theme = "@style/Theme.App",
            launchMode = "singleTask",
            configChanges = "keyboardHidden|keyboard|orientation|screenSize|smallestScreenSize|layoutDirection",
            process = ":ui",
        )
        addActivity("org.microg.gms.auth.credentials.CredentialPickerActivity", "$GMS_PREFIX.android.gms.auth.api.credentials.PICKER", "com.google.android.gms.auth.api.credentials.PICKER", process = ":ui")
        addActivity("org.microg.gms.ui.UnpackingRedirectActivity", "com.google.android.gms.ui.UNPACKING_REDIRECT", theme = "@style/Theme.App.Translucent", excludeFromRecents = true, process = ":ui")
        addActivity("org.microg.gms.auth.credentials.identity.IdentityFidoProxyActivity", exported = false, theme = "@style/Theme.App.Translucent", excludeFromRecents = true, process = ":ui")
        addActivity("org.microg.gms.auth.credentials.identity.IdentityCredentialChooserActivity", exported = false, theme = "@style/Theme.App.Translucent", excludeFromRecents = true, process = ":ui")
        addActivity("org.microg.gms.auth.credentials.provider.PublicKeyProxyActivity", exported = false, theme = "@style/Theme.App.Translucent", excludeFromRecents = true, process = ":ui")
        addActivity("org.microg.gms.auth.credentials.provider.SignInProxyActivity", "org.microg.gms.auth.credentials.GOOGLE_ID_PROXY_INTENT", exported = false, theme = "@style/Theme.App.Translucent", excludeFromRecents = true, process = ":ui")
        addActivity("org.microg.gms.auth.folsom.ui.GenericActivity", exported = false, process = ":ui")
        addActivity("org.microg.gms.auth.consent.ConsentSignInActivity", exported = false, theme = "@style/Theme.AppCompat.DayNight.Dialog", excludeFromRecents = true, configChanges = "keyboardHidden|keyboard|orientation|screenSize", process = ":ui")
        addActivity("org.microg.gms.accountaction.AccountActionActivity", theme = "@style/Theme.App.Login")
        addActivity("org.microg.gms.ui.AskPushPermission", exported = false, theme = "@style/Theme.App.Translucent", excludeFromRecents = true, configChanges = "keyboardHidden|keyboard|orientation|screenSize", process = ":ui")
        addActivity("org.microg.gms.ui.GoogleMoreFragment\$AsActivity", exported = false, process = ":ui")
        addActivity("org.microg.gms.ui.SelfCheckFragment\$AsActivity", exported = false, process = ":ui")
        addActivity("org.microg.gms.ui.SettingsDashboardActivity", exported = false, theme = "@style/Theme.App", process = ":ui")
        if (application.elements("provider").none { it.attribute("android:name") == "org.microg.gms.auth.AccountContentProvider" }) {
            application.appendChild("provider") {
                setAttribute("android:name", "org.microg.gms.auth.AccountContentProvider")
                setAttribute("android:authorities", "$GMS_PREFIX.auth.accounts")
                setAttribute("android:exported", "true")
            }
        }
        addActivity(
            "org.microg.gms.auth.login.LoginActivity", "$GMS_PREFIX.auth.login.LOGIN", "com.google.android.gms.auth.login.LOGIN",
            theme = "@style/Theme.App.Login", launchMode = "singleTask",
            configChanges = "uiMode|orientation|keyboardHidden|keyboard|screenSize",
            windowSoftInputMode = "adjustResize",
            process = ":ui",
        )
        addActivity(
            "org.microg.gms.accountsettings.ui.MainActivity",
            "$GMS_PREFIX.accountsettings.MY_ACCOUNT",
            "$GMS_PREFIX.accountsettings.ACCOUNT_PREFERENCES_SETTINGS",
            "$GMS_PREFIX.accountsettings.PRIVACY_SETTINGS",
            "$GMS_PREFIX.accountsettings.SECURITY_SETTINGS",
            "com.google.android.gms.accountsettings.MY_ACCOUNT",
            "com.google.android.gms.accountsettings.ACCOUNT_PREFERENCES_SETTINGS",
            "com.google.android.gms.accountsettings.PRIVACY_SETTINGS",
            "com.google.android.gms.accountsettings.SECURITY_SETTINGS",
            exported = false, theme = "@style/Theme.App", process = ":ui",
        )
        addActivity(
            "org.microg.gms.accountsettings.ui.LoaderActivity",
            "$GMS_PREFIX.accountsettings.action.VIEW_SETTINGS",
            "$GMS_PREFIX.accountsettings.action.BROWSE_SETTINGS",
            "com.google.android.gms.accountsettings.action.VIEW_SETTINGS",
            "com.google.android.gms.accountsettings.action.BROWSE_SETTINGS",
            theme = "@style/Theme.App.DayNight.Dialog.Alert.NoActionBar",
            excludeFromRecents = true,
            process = ":ui",
        )
        application.elements("activity").first { it.attribute("android:name") == "org.microg.gms.accountsettings.ui.LoaderActivity" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "$GMS_PREFIX.accountsettings.action.BROWSE_SETTINGS") }
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.accountsettings.action.BROWSE_SETTINGS") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.BROWSABLE") }
            }
        addActivity("com.google.android.gms.family.v2.manage.FamilyManagementActivity", "$GMS_PREFIX.family.v2.MANAGE")
        addActivity("com.google.android.gms.family.v2.manage.DeleteMemberActivity", "$GMS_PREFIX.family.v2.DELETE_MEMBER")

    }

    val authenticator = resourceFile("res/xml/morphe_embedded_authenticator.xml", false)
    authenticator.parentFile.mkdirs()
    // GmsCoreSupportPatch rewrites the host's com.google account type to app.rixhu.
    // The embedded authenticator must advertise the same type so AccountManager.addAccount
    // can resolve it from the patched host.
    authenticator.writeText("""<?xml version="1.0" encoding="utf-8"?>
<account-authenticator xmlns:android="http://schemas.android.com/apk/res/android"
    android:accountType="$MICROG_BASE_PACKAGE_NAME" android:customTokens="true"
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
        // CoordinatorLayout reflectively loads this behavior name from a string resource.
        // Relocate it with the DEX classes or the unshaded Material behavior is not a subclass
        // of MicroG's shaded CoordinatorLayout.Behavior and settings inflation crashes.
        rewriteEmbeddedClassNameString(microGPackage, "appbar_scrolling_view_behavior")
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
        fixEmbeddedMicroGAlertDialogTheme(microGTableBlock)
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

        // The settings preference is nested inside a category, so searching only the XML
        // document's direct children leaves its explicit targetPackage pointing at the
        // standalone companion package. Include every settings layout variant.
        fun findPreference(element: XmlElement, key: String): XmlElement? {
            if (element.attribute("android:key") == key) return element
            return element.children.firstNotNullOfOrNull { findPreference(it, key) }
        }
        listOf(
            "res/xml/morphe_prefs.xml",
            "res/xml/morphe_prefs_icons.xml",
            "res/xml/morphe_prefs_icons_bold.xml",
        ).forEach { path ->
            resourceXml(path).use { preferences ->
                val preferenceRoot = preferences.elements("PreferenceScreen").first()
                findPreference(preferenceRoot, "microg_settings")
                    ?.elements("intent")
                    ?.forEach {
                        it.setAttribute("android:targetPackage", appPackage)
                        it.setAttribute("android:targetClass", "org.microg.gms.ui.SettingsActivity")
                    }
            }
        }

        // Redirect explicit package-scoped GMS intents in embedded MicroG DEX to the host.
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

        // MicroG settings run in their own :ui process, so YouTube's normal crash reporter is
        // not installed there. Install it at the beginning of the settings activity so startup
        // crashes are saved as the same shareable crash_*.txt report as host-process crashes.
        val settingsActivity = mutableClassDefBy("Lorg/microg/gms/ui/MainSettingsActivity;")
        val settingsOnCreate = settingsActivity.methods.firstOrNull {
            it.name == "onCreate" && it.parameterTypes == listOf("Landroid/os/Bundle;")
        } ?: throw PatchException("MicroG MainSettingsActivity.onCreate(Bundle) was not found")
        settingsOnCreate.addInstruction(
            0,
            "invoke-static { p0 }, Lapp/morphe/extension/shared/patches/CrashLogPatch;->setUncaughtExceptionHandler(Landroid/app/Activity;)V"
        )

        // Route the embedded settings queries directly to their handlers. In the merged host,
        // ContentResolver returns null for these authority paths even though the provider exists.
        val settingsProvider = mutableClassDefBy("Lorg/microg/gms/settings/SettingsProvider;")
        val settingsQuery = settingsProvider.methods.firstOrNull {
            it.name == "query" && it.parameterTypes == listOf(
                "Landroid/net/Uri;",
                "[Ljava/lang/String;",
                "Ljava/lang/String;",
                "[Ljava/lang/String;",
                "Ljava/lang/String;",
            ) && it.returnType == "Landroid/database/Cursor;"
        } ?: throw PatchException("MicroG SettingsProvider.query() was not found")
        val mutableSettingsQuery = settingsQuery.implementation as? MutableMethodImplementation
            ?: throw PatchException("MicroG SettingsProvider.query() has no mutable implementation")
        if (mutableSettingsQuery.registerCount > 16) {
            throw PatchException("MicroG SettingsProvider.query() uses too many registers for settings route hooks")
        }
        val settingsQueryRoutes = listOf(
            "check-in" to "queryCheckIn",
            "gcm" to "queryGcm",
            "auth" to "queryAuth",
        )
        settingsQueryRoutes.forEach { (_, queryMethodName) ->
            if (settingsProvider.methods.none {
                    it.name == queryMethodName && it.parameterTypes == listOf("[Ljava/lang/String;") &&
                        it.returnType == "Landroid/database/Cursor;"
                }
            ) {
                throw PatchException("MicroG SettingsProvider.$queryMethodName() was not found")
            }
        }
        val settingsQueryRouteInstructions = buildString {
            appendLine("if-eqz p2, :original")
            appendLine("invoke-virtual {p1}, Landroid/net/Uri;->getLastPathSegment()Ljava/lang/String;")
            appendLine("move-result-object p5")
            settingsQueryRoutes.forEachIndexed { index, (path, queryMethodName) ->
                appendLine("const-string p4, \"$path\"")
                appendLine("invoke-virtual {p5, p4}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z")
                appendLine("move-result p3")
                appendLine("if-eqz p3, :next$index")
                appendLine("invoke-direct {p0, p2}, ${settingsProvider.type}->$queryMethodName([Ljava/lang/String;)Landroid/database/Cursor;")
                appendLine("move-result-object p5")
                appendLine("return-object p5")
                appendLine(":next$index")
            }
            appendLine(":original")
            appendLine("nop")
        }
        settingsQuery.addInstructionsWithLabels(
            0,
            settingsQueryRouteInstructions.trimIndent(),
        )

        // SettingsFragment.onResume() reads both summary flags through SettingsContract. On
        // the affected merged build, the SettingsProvider returns null for the GCM query before
        // the screen can finish resuming. Read only these display summaries from the same
        // default preferences file; the settings controls still use the provider for writes.
        val settingsFragment = mutableClassDefBy("Lorg/microg/gms/ui/SettingsFragment;")
        val settingsOnResume = settingsFragment.methods.firstOrNull {
            it.name == "onResume" && it.parameterTypes.isEmpty() && it.returnType == "V"
        } ?: throw PatchException("MicroG SettingsFragment.onResume() was not found")
        val mutableSettingsOnResume = settingsOnResume.implementation as? MutableMethodImplementation
            ?: throw PatchException("MicroG SettingsFragment.onResume() has no mutable implementation")

        fun invocationContextRegister(index: Int): Int {
            return when (val instruction = mutableSettingsOnResume.instructions[index]) {
                is FiveRegisterInstruction -> instruction.registerC
                is RegisterRangeInstruction -> instruction.startRegister
                else -> throw PatchException("Unsupported MicroG settings preference invocation")
            }
        }

        val gcmPrefsGetIndex = mutableSettingsOnResume.instructions.indexOfFirst { instruction ->
            val reference = (instruction as? ReferenceInstruction)?.reference as? MethodReference
            reference != null && reference.name == "get" &&
                reference.definingClass in setOf(
                    "Lorg/microg/gms/gcm/GcmPrefs;",
                    "Lorg/microg/gms/gcm/GcmPrefs\$Companion;",
                ) &&
                reference.parameterTypes == listOf("Landroid/content/Context;") &&
                reference.returnType == "Lorg/microg/gms/gcm/GcmPrefs;"
        }
        if (gcmPrefsGetIndex < 0) {
            throw PatchException("MicroG SettingsFragment GcmPrefs.get() call was not found")
        }
        val gcmPrefsGetReference = (mutableSettingsOnResume.instructions[gcmPrefsGetIndex] as ReferenceInstruction)
            .reference as MethodReference
        val gcmContextRegister = when (val instruction = mutableSettingsOnResume.instructions[gcmPrefsGetIndex]) {
            is FiveRegisterInstruction -> if (gcmPrefsGetReference.definingClass.endsWith("\$Companion;")) {
                instruction.registerD
            } else {
                instruction.registerC
            }
            is RegisterRangeInstruction -> instruction.startRegister +
                if (gcmPrefsGetReference.definingClass.endsWith("\$Companion;")) 1 else 0
            else -> throw PatchException("Unsupported MicroG GcmPrefs.get() invocation")
        }
        val gcmObjectResultIndex = gcmPrefsGetIndex + 1
        val gcmObjectResult = mutableSettingsOnResume.instructions.getOrNull(gcmObjectResultIndex)
            ?: throw PatchException("MicroG GcmPrefs.get() result was not found")
        if (gcmObjectResult.opcode != Opcode.MOVE_RESULT_OBJECT || gcmObjectResult !is OneRegisterInstruction) {
            throw PatchException("MicroG GcmPrefs.get() result was not a move-result-object")
        }
        val gcmEnabledInvocationIndex = gcmObjectResultIndex + 1
        val gcmEnabledInvocation = mutableSettingsOnResume.instructions.getOrNull(gcmEnabledInvocationIndex)
        val gcmEnabledReference = (gcmEnabledInvocation as? ReferenceInstruction)?.reference as? MethodReference
        if (gcmEnabledReference == null || gcmEnabledReference.definingClass != "Lorg/microg/gms/gcm/GcmPrefs;" ||
            gcmEnabledReference.name !in setOf("getIsEnabled", "isEnabled") ||
            gcmEnabledReference.parameterTypes.isNotEmpty() ||
            gcmEnabledReference.returnType != "Z"
        ) {
            throw PatchException("MicroG SettingsFragment GcmPrefs enabled getter was not found")
        }
        val gcmEnabledResultIndex = gcmEnabledInvocationIndex + 1
        val gcmEnabledResult = mutableSettingsOnResume.instructions.getOrNull(gcmEnabledResultIndex)
            ?: throw PatchException("MicroG GcmPrefs.isEnabled() result was not found")
        if (gcmEnabledResult.opcode != Opcode.MOVE_RESULT || gcmEnabledResult !is OneRegisterInstruction) {
            throw PatchException("MicroG GcmPrefs.isEnabled() result was not a move-result")
        }
        val gcmEnabledRegister = gcmEnabledResult.registerA
        if (gcmContextRegister > 15 || gcmEnabledRegister > 15) {
            throw PatchException("MicroG SettingsFragment preference call uses registers outside invoke-static's encoding range")
        }
        mutableSettingsOnResume.replaceInstruction(
            gcmPrefsGetIndex,
            BuilderInstruction35c(
                Opcode.INVOKE_STATIC,
                1,
                gcmContextRegister,
                0,
                0,
                0,
                0,
                ImmutableMethodReference(
                    "Lapp/morphe/extension/shared/EmbeddedMicroGSettingsBridge;",
                    "isGcmEnabled",
                    listOf("Landroid/content/Context;"),
                    "Z",
                ),
            ),
        )
        mutableSettingsOnResume.replaceInstruction(
            gcmObjectResultIndex,
            BuilderInstruction11x(Opcode.MOVE_RESULT, gcmEnabledRegister),
        )
        mutableSettingsOnResume.replaceInstruction(gcmEnabledInvocationIndex, BuilderInstruction10x(Opcode.NOP))
        mutableSettingsOnResume.replaceInstruction(gcmEnabledResultIndex, BuilderInstruction10x(Opcode.NOP))

        val checkinEnabledIndex = mutableSettingsOnResume.instructions.indexOfFirst { instruction ->
            val reference = (instruction as? ReferenceInstruction)?.reference as? MethodReference
            reference != null && reference.definingClass == "Lorg/microg/gms/checkin/CheckinPreferences;" &&
                reference.name == "isEnabled" &&
                reference.parameterTypes == listOf("Landroid/content/Context;") && reference.returnType == "Z"
        }
        if (checkinEnabledIndex < 0) {
            throw PatchException("MicroG SettingsFragment CheckinPreferences.isEnabled() call was not found")
        }
        val checkinContextRegister = invocationContextRegister(checkinEnabledIndex)
        if (checkinContextRegister > 15) {
            throw PatchException("MicroG check-in preference call uses registers outside invoke-static's encoding range")
        }
        mutableSettingsOnResume.replaceInstruction(
            checkinEnabledIndex,
            BuilderInstruction35c(
                Opcode.INVOKE_STATIC,
                1,
                checkinContextRegister,
                0,
                0,
                0,
                0,
                ImmutableMethodReference(
                    "Lapp/morphe/extension/shared/EmbeddedMicroGSettingsBridge;",
                    "isCheckinEnabled",
                    listOf("Landroid/content/Context;"),
                    "Z",
                ),
            ),
        )

        val accountProvider = mutableClassDefBy("Lorg/microg/gms/auth/AccountContentProvider;")
        val mutableAccountQuery = accountProvider.methods.firstOrNull {
            it.name == "call" && it.parameterTypes == listOf(
                "Ljava/lang/String;",
                "Ljava/lang/String;",
                "Landroid/os/Bundle;",
            )
        } ?: throw PatchException("MicroG AccountContentProvider.call(String, String, Bundle) was not found")

        // PackageUtils applies Morphe's Google package spoof. Correct the validated package only
        // for same-UID calls so MicroG queries visibility for the real merged host package.
        val mutableImplementation = mutableAccountQuery.implementation as? MutableMethodImplementation
            ?: throw PatchException("MicroG AccountContentProvider.call() has no mutable implementation")
        val packageCheckIndex = mutableImplementation.instructions.indexOfFirst { instruction ->
            val reference = (instruction as? ReferenceInstruction)?.reference as? MethodReference
            reference != null && reference.definingClass == "Lorg/microg/gms/common/PackageUtils;" &&
                reference.name == "getAndCheckCallingPackage" &&
                reference.parameterTypes == listOf("Landroid/content/Context;", "Ljava/lang/String;") &&
                reference.returnType == "Ljava/lang/String;"
        }
        if (packageCheckIndex < 0) {
            throw PatchException("MicroG AccountContentProvider.call() package-check invocation was not found")
        }
        val packageCheckInstruction = mutableImplementation.instructions[packageCheckIndex]
        val contextRegister = when (packageCheckInstruction) {
            is FiveRegisterInstruction -> packageCheckInstruction.registerC
            is RegisterRangeInstruction -> packageCheckInstruction.startRegister
            else -> throw PatchException("Unsupported MicroG account provider package-check instruction")
        }
        val packageNameResultIndex = packageCheckIndex + 1
        val packageNameResult = mutableImplementation.instructions.getOrNull(packageNameResultIndex)
            ?: throw PatchException("MicroG AccountContentProvider.call() package-check result was not found")
        if (packageNameResult.opcode != Opcode.MOVE_RESULT_OBJECT || packageNameResult !is OneRegisterInstruction) {
            throw PatchException("MicroG AccountContentProvider.call() package-check result was not a move-result-object")
        }
        val packageNameRegister = packageNameResult.registerA
        if (contextRegister > 15 || packageNameRegister > 15) {
            throw PatchException("MicroG AccountContentProvider.call() uses registers outside invoke-static's encoding range")
        }
        val resolveAccountPackage = ImmutableMethodReference(
            "Lapp/morphe/extension/shared/EmbeddedMicroGAccountProvider;",
            "resolveAccountProviderPackage",
            listOf("Landroid/content/Context;", "Ljava/lang/String;"),
            "Ljava/lang/String;",
        )
        val insertIndex = packageNameResultIndex + 1
        mutableImplementation.addInstruction(
            insertIndex,
            BuilderInstruction35c(
                Opcode.INVOKE_STATIC,
                2,
                contextRegister,
                packageNameRegister,
                0,
                0,
                0,
                resolveAccountPackage,
            ),
        )
        mutableImplementation.addInstruction(
            insertIndex + 1,
            BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, packageNameRegister),
        )

        // Mirror MicroG-RE's fallback when Android returns no package-scoped account rows.
        val packageScopedAccountQueryIndex = mutableImplementation.instructions.indexOfFirst { instruction ->
            val reference = (instruction as? ReferenceInstruction)?.reference as? MethodReference
            reference != null && reference.definingClass == "Landroid/accounts/AccountManager;" &&
                reference.name == "getAccountsByTypeForPackage" &&
                reference.parameterTypes == listOf("Ljava/lang/String;", "Ljava/lang/String;") &&
                reference.returnType == "[Landroid/accounts/Account;"
        }
        if (packageScopedAccountQueryIndex < 0) {
            throw PatchException("MicroG AccountContentProvider.call() package-scoped account query was not found")
        }
        val packageScopedQueryResultIndex = packageScopedAccountQueryIndex + 1
        val packageScopedQueryResult = mutableImplementation.instructions.getOrNull(packageScopedQueryResultIndex)
        if (packageScopedQueryResult?.opcode != Opcode.MOVE_RESULT_OBJECT || packageScopedQueryResult !is OneRegisterInstruction) {
            throw PatchException("MicroG AccountContentProvider.call() package-scoped account query result was not found")
        }
        if (packageScopedQueryResult.registerA > 15) {
            throw PatchException("MicroG package-scoped account result uses registers outside invoke-static's encoding range")
        }
        mutableImplementation.addInstruction(
            packageScopedQueryResultIndex + 1,
            BuilderInstruction35c(
                Opcode.INVOKE_STATIC,
                3,
                contextRegister,
                packageNameRegister,
                packageScopedQueryResult.registerA,
                0,
                0,
                ImmutableMethodReference(
                    "Lapp/morphe/extension/shared/EmbeddedMicroGAccountProvider;",
                    "queryEmbeddedAccounts",
                    listOf("Landroid/content/Context;", "Ljava/lang/String;", "[Landroid/accounts/Account;"),
                    "[Landroid/accounts/Account;",
                ),
            ),
        )
        mutableImplementation.addInstruction(
            packageScopedQueryResultIndex + 2,
            BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, packageScopedQueryResult.registerA),
        )

        // In the merged APK the provider and YouTube have the same UID, but Android may not
        // grant the host's runtime GET_ACCOUNTS permission. MicroG otherwise throws before it
        // can return accounts to the host, leaving YouTube's account picker loading forever.
        // Grant this check only for same-UID calls, without changing MicroG's separate
        // Google-package permission flag (which also controls its visibility policy).
        val getAccountsPermissionCheckIndex = mutableImplementation.instructions.indexOfFirst { instruction ->
            val reference = (instruction as? ReferenceInstruction)?.reference as? MethodReference
            reference != null && reference.name == "checkCallingPermission" &&
                reference.parameterTypes == listOf("Ljava/lang/String;") &&
                reference.returnType == "I" &&
                reference.definingClass == "Landroid/content/Context;"
        }
        if (getAccountsPermissionCheckIndex < 0) {
            throw PatchException("MicroG AccountContentProvider.call() GET_ACCOUNTS permission check was not found")
        }
        val permissionCheckInstruction = mutableImplementation.instructions[getAccountsPermissionCheckIndex]
        val permissionContextRegister = when (permissionCheckInstruction) {
            is FiveRegisterInstruction -> permissionCheckInstruction.registerC
            is RegisterRangeInstruction -> permissionCheckInstruction.startRegister
            else -> throw PatchException("Unsupported MicroG GET_ACCOUNTS permission-check instruction")
        }
        val permissionResultIndex = getAccountsPermissionCheckIndex + 1
        val permissionResultInstruction = mutableImplementation.instructions.getOrNull(permissionResultIndex)
            ?: throw PatchException("MicroG AccountContentProvider.call() GET_ACCOUNTS result was not found")
        if (permissionResultInstruction.opcode != Opcode.MOVE_RESULT ||
            permissionResultInstruction !is OneRegisterInstruction
        ) {
            throw PatchException("MicroG AccountContentProvider.call() GET_ACCOUNTS result was not a move-result")
        }
        val permissionResultRegister = permissionResultInstruction.registerA
        if (permissionContextRegister > 15 || permissionResultRegister > 15) {
            throw PatchException("MicroG GET_ACCOUNTS permission check uses registers outside invoke-static's encoding range")
        }
        mutableImplementation.addInstruction(
            permissionResultIndex + 1,
            BuilderInstruction35c(
                Opcode.INVOKE_STATIC,
                2,
                permissionContextRegister,
                permissionResultRegister,
                0,
                0,
                0,
                ImmutableMethodReference(
                    "Lapp/morphe/extension/shared/EmbeddedMicroGAccountProvider;",
                    "allowEmbeddedHostGetAccounts",
                    listOf("Landroid/content/Context;", "I"),
                    "I",
                ),
            ),
        )
        mutableImplementation.addInstruction(
            permissionResultIndex + 2,
            BuilderInstruction11x(Opcode.MOVE_RESULT, permissionResultRegister),
        )
    }
}
