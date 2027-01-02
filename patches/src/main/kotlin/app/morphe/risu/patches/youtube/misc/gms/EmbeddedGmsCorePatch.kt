/*
 * Experimental embedded GmsCore patch.
 */

package app.morphe.risu.patches.youtube.misc.gms

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.StringComparisonType
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.InstallerType
import app.morphe.patcher.patch.PatchAvailability
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.fileWorkspace
import app.morphe.patcher.patch.listApkEntries
import app.morphe.patcher.patch.resourceFile
import app.morphe.patcher.patch.resourceContext
import app.morphe.patcher.patch.replaceStrings
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.patch.resourceIds
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.xml.XmlElement
import app.morphe.patcher.string
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.removeInstruction
import app.morphe.patcher.util.addMethod
import app.morphe.patcher.util.matchAllMethodIndicesForEach
import app.morphe.patcher.util.returnEarly
import app.morphe.risu.patches.all.misc.clone.BASE_GMS_CORE_VENDOR_IDS
import app.morphe.risu.patches.all.misc.clone.resolveGmsCoreVendorId
import app.morphe.risu.patches.all.misc.clone.rewriteGmsCoreVendorOccurrences
import app.morphe.risu.patches.shared.misc.gms.PO_TOKEN_SERVICE_ACTION
import app.morphe.risu.patches.all.misc.clone.setOrGetFallbackPackageName
import app.morphe.risu.patches.shared.misc.gms.EXTENSION_CLASS as GMS_SUPPORT_EXTENSION_CLASS
import app.morphe.risu.patches.shared.misc.settings.writeMicroGAddOnPreferences
import app.morphe.risu.patches.shared.misc.settings.preference.BasePreference
import app.morphe.risu.patches.shared.misc.settings.preference.PreferenceCategory
import app.morphe.risu.patches.shared.misc.settings.preference.PreferenceScreenPreference
import app.morphe.risu.patches.shared.misc.settings.preference.SwitchPreference
import app.morphe.risu.patches.youtube.misc.gms.Constants.MORPHE_YOUTUBE_PACKAGE_NAME
import app.morphe.risu.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.risu.patches.youtube.misc.settings.PreferenceScreen
import app.morphe.risu.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE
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
import com.android.tools.smali.dexlib2.builder.instruction.BuilderArrayPayload
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11x
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction31c
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction31i
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21c
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction22c
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.Field
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.ArrayPayload
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction31i
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.iface.value.ArrayEncodedValue
import com.android.tools.smali.dexlib2.iface.value.EncodedValue
import com.android.tools.smali.dexlib2.iface.value.IntEncodedValue
import com.android.tools.smali.dexlib2.immutable.ImmutableField
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableStringReference
import com.android.tools.smali.dexlib2.immutable.value.ImmutableArrayEncodedValue
import com.android.tools.smali.dexlib2.immutable.value.ImmutableIntEncodedValue
import com.android.tools.smali.dexlib2.rewriter.DexRewriter
import com.android.tools.smali.dexlib2.rewriter.Rewriter
import com.android.tools.smali.dexlib2.rewriter.RewriterModule
import com.android.tools.smali.dexlib2.rewriter.Rewriters
import com.android.tools.smali.dexlib2.writer.pool.DexPool

private const val BASE_MICROG_VENDOR = "app.play"
private const val EMBEDDED_ACCOUNT_LABEL = "YouTube"

private data class EmbeddedVendor(
    val baseVendor: String,
    val vendor: String,
) {
    val gmsPrefix: String = "$vendor.android.gms"
    val c2dmPrefix: String = "$vendor.android.c2dm"
}

private fun resolveEmbeddedVendor(): EmbeddedVendor {
    val resolvedPackage = setOrGetFallbackPackageName(MORPHE_YOUTUBE_PACKAGE_NAME)
    val vendor = resolveGmsCoreVendorId(BASE_MICROG_VENDOR, MORPHE_YOUTUBE_PACKAGE_NAME, resolvedPackage)
    return EmbeddedVendor(BASE_MICROG_VENDOR, vendor)
}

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

private fun findEmbeddedArsclibPackage(tableBlock: Any, vendor: EmbeddedVendor): Any {
    val names = linkedSetOf(
        vendor.gmsPrefix,
        "${vendor.baseVendor}.android.gms",
    ).apply {
        BASE_GMS_CORE_VENDOR_IDS.forEach { add("$it.android.gms") }
    }
    var last: PatchException? = null
    for (name in names) {
        try {
            return findArsclibPackage(tableBlock, name)
        } catch (e: PatchException) {
            last = e
        }
    }
    throw last ?: PatchException("Embedded MicroG resource table package ${vendor.gmsPrefix} is missing")
}

/** Rewrite a string resource that names a dependency class before resources are merged. */
private fun rewriteEmbeddedClassNameString(packageBlock: Any, resourceName: String, resolvedVendor: String) {
    val resource = invokeArsclib(packageBlock, "getResource", "string", resourceName)
        ?: throw PatchException("Embedded MicroG string resource $resourceName is missing")
    val entries = invokeArsclib(resource, "iterator") as Iterator<*>
    while (entries.hasNext()) {
        val entry = entries.next() ?: continue
        val value = invokeArsclib(entry, "getResValue") ?: continue
        val className = invokeArsclib(value, "getDataAsString") as? String ?: continue
        val relocatedName = relocateEmbeddedClassName(className, resolvedVendor)
        if (relocatedName != className) invokeArsclib(entry, "setDataAsString", relocatedName)
    }
}

/** Relocate custom view tags in MicroG layouts to match the shaded dependency classes. */
private fun rewriteEmbeddedToolbarLayout(bytes: ByteArray, resolvedVendor: String): ByteArray {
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
        val relocated = relocateEmbeddedClassName(targetName, resolvedVendor)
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
            val relocatedValue = relocateEmbeddedClassName(value, resolvedVendor)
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

private class EmbeddedAccountLabelRewrite(
    val path: String,
    val sourceId: Int,
    val targetId: Int,
)

private fun configureEmbeddedAccountLabel(packageBlock: Any, appName: String): EmbeddedAccountLabelRewrite {
    fun resource(type: String, name: String): Any =
        invokeArsclib(packageBlock, "getResource", type, name)
            ?: throw PatchException("Embedded MicroG resource $type/$name is missing")

    fun resourceId(resource: Any): Int =
        (invokeArsclib(resource, "getResourceId") as Number).toInt()

    val googleAccountLabel = resource("string", "google_account_label")
    val labelEntries = invokeArsclib(googleAccountLabel, "iterator") as Iterator<*>
    var updatedEntries = 0
    while (labelEntries.hasNext()) {
        val entry = labelEntries.next() ?: continue
        invokeArsclib(entry, "setDataAsString", appName)
        updatedEntries++
    }
    if (updatedEntries == 0) {
        throw PatchException("Embedded MicroG string/google_account_label has no values")
    }

    val authenticator = resource("xml", "authenticator")
    val authenticatorEntry = invokeArsclib(authenticator, "get")
        ?: throw PatchException("Embedded MicroG xml/authenticator has no default value")
    val authenticatorPath = invokeArsclib(authenticatorEntry, "getDataAsString") as? String
        ?: throw PatchException("Embedded MicroG xml/authenticator has no file path")
    val gmsAppNameId = resourceId(resource("string", "gms_app_name"))
    val googleAccountLabelId = resourceId(googleAccountLabel)
    return EmbeddedAccountLabelRewrite(authenticatorPath, gmsAppNameId, googleAccountLabelId)
}

private fun rewriteEmbeddedXmlVendorStrings(bytes: ByteArray, resolvedVendor: String): ByteArray {
    val documentClass = Class.forName("com.reandroid.arsc.chunk.xml.ResXmlDocument")
    val document = documentClass.getDeclaredConstructor().newInstance()
    invokeArsclib(document, "readBytes", ByteArrayInputStream(bytes))
    val pool = invokeArsclib(document, "getStringPool") ?: return bytes
    val items = invokeArsclib(pool, "iterator") as Iterator<*>
    var changed = false
    while (items.hasNext()) {
        val item = items.next() ?: continue
        val value = invokeArsclib(item, "get") as? String ?: continue
        val rewritten = rewriteGmsCoreVendorOccurrences(value, resolvedVendor)
        if (rewritten != value) {
            invokeArsclib(item, "set", rewritten)
            changed = true
        }
    }
    if (!changed) return bytes
    invokeArsclib(document, "refreshFull")
    return invokeArsclib(document, "getBytes") as ByteArray
}

private fun rewriteEmbeddedAuthenticatorLabelReference(
    bytes: ByteArray,
    rewrite: EmbeddedAccountLabelRewrite,
): ByteArray {
    fun pattern(id: Int) = byteArrayOf(
        id.toByte(),
        (id ushr 8).toByte(),
        (id ushr 16).toByte(),
        (id ushr 24).toByte(),
    )

    fun matchesAt(data: ByteArray, pattern: ByteArray, offset: Int): Boolean {
        for (index in pattern.indices) {
            if (data[offset + index] != pattern[index]) return false
        }
        return true
    }

    fun count(data: ByteArray, pattern: ByteArray): Int {
        var matches = 0
        for (offset in 0..(data.size - pattern.size)) {
            if (matchesAt(data, pattern, offset)) matches++
        }
        return matches
    }

    val source = pattern(rewrite.sourceId)
    val target = pattern(rewrite.targetId)
    val sourceCount = count(bytes, source)
    val targetCount = count(bytes, target)
    if (sourceCount == 0 && targetCount == 1) return bytes
    if (sourceCount != 1) {
        throw PatchException(
            "Expected one embedded authenticator label reference to 0x${rewrite.sourceId.toString(16)}, found $sourceCount",
        )
    }
    val out = bytes.copyOf()
    for (offset in 0..(out.size - source.size)) {
        if (matchesAt(out, source, offset)) {
            target.copyInto(out, offset)
            break
        }
    }
    return out
}

private const val EMBEDDED_SHADED_PREFIX = "org.microg.gms.embedded.shaded."

/** Keep platform and MicroG entry points stable; isolate bundled libraries and GMS API models. */
private fun shouldRelocateEmbeddedClass(className: String, resolvedVendor: String): Boolean {
    val name = className.removePrefix("L").removeSuffix(";").replace('/', '.')
    return name.isNotEmpty() && !name.startsWith("[") &&
        !name.startsWith("android.") && !name.startsWith("java.") &&
        !name.startsWith("javax.") && !name.startsWith("dalvik.") &&
        !name.startsWith("sun.") && !name.startsWith("libcore.") &&
        !name.startsWith("org.xmlpull.") && !name.startsWith("org.xml.sax.") &&
        !name.startsWith("org.w3c.") && !name.startsWith("org.chromium.support_lib_boundary.") &&
        !name.startsWith("org.json.") &&
        !name.startsWith("org.microg.") &&
        !BASE_GMS_CORE_VENDOR_IDS.any { name.startsWith("$it.") || name == it } &&
        !name.startsWith("$resolvedVendor.") && name != resolvedVendor &&
        // YouTube ships classes under this namespace too. Leaving MicroG's SafeParcelable
        // models here makes its GetServiceRequest CREATOR resolve YouTube's Scope.CREATOR,
        // whose type is incompatible with MicroG's SafeParcelableCreatorAndWriter contract.
        (!name.startsWith("com.google.android.gms.") || name.startsWith("com.google.android.gms.common."))
}

private fun relocateEmbeddedClassName(className: String, resolvedVendor: String): String {
    val normalized = className.removePrefix("L").removeSuffix(";").replace('/', '.')
    // Keep Android drawable/layout tags such as vector, selector, and shape unchanged.
    if (!normalized.contains('.')) return className
    // Resource XML also contains ordinary text with dots (such as profile names with versions).
    // Only relocate values that are syntactically valid Java class names.
    if (!Regex("""[A-Za-z_$][A-Za-z0-9_$]*(?:\.[A-Za-z_$][A-Za-z0-9_$]*)+""").matches(normalized)) {
        return className
    }
    if (!shouldRelocateEmbeddedClass(normalized, resolvedVendor)) return className
    return EMBEDDED_SHADED_PREFIX + normalized
}

/** Use a bullet between a device-profile mode and its selected profile name. */
private fun updateEmbeddedDeviceProfileLabels(packageBlock: Any) {
    listOf("profile_name_auto", "profile_name_user", "profile_name_system").forEach { name ->
        val resource = invokeArsclib(packageBlock, "getResource", "string", name) ?: return@forEach
        val entries = invokeArsclib(resource, "iterator") as? Iterator<*> ?: return@forEach
        while (entries.hasNext()) {
            val entry = entries.next() ?: continue
            val value = invokeArsclib(entry, "getResValue") ?: continue
            val text = invokeArsclib(value, "getDataAsString") as? String ?: continue
            val updated = text.replace(Regex("""\s*[:：]\s*(?=%(?:\d+\$)?s)"""), " • ")
            if (updated != text) invokeArsclib(entry, "setDataAsString", updated)
        }
    }
}


private fun openBundledResource(group: String, name: String): InputStream {
    val path = "$group/$name"
    val url = Thread.currentThread().contextClassLoader?.getResource(path)
        ?: object {}.javaClass.classLoader?.getResource(path)
        ?: return inputStreamFromBundledResource(group, name)
            ?: throw PatchException("Embedded MicroG resource payload is missing from this patch bundle: $path")
    val connection = url.openConnection()
    if (connection is java.net.JarURLConnection) {
        val jarFile = java.util.jar.JarFile(java.io.File(connection.jarFileURL.toURI()))
        val entry = jarFile.getJarEntry(connection.entryName)
            ?: run {
                jarFile.close()
                throw PatchException("Embedded MicroG resource payload is missing from this patch bundle: $path")
            }
        val input = jarFile.getInputStream(entry)
        return object : java.io.FilterInputStream(input) {
            override fun close() {
                try {
                    super.close()
                } finally {
                    jarFile.close()
                }
            }
        }
    }
    return connection.inputStream
}
/** Import every activity and alias declared by the bundled MicroG runtime manifest. */
private fun mergeEmbeddedActivities(
    application: XmlElement,
    resolvedVendor: String,
    resolveEmbeddedResource: (String) -> String,
) {
    val manifestStream = openBundledResource("embedded", "microg-runtime-components.xml")

    val factory = DocumentBuilderFactory.newInstance().apply {
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        setFeature("http://xml.org/sax/features/external-general-entities", false)
        setFeature("http://xml.org/sax/features/external-parameter-entities", false)
    }
    val componentRoot = manifestStream.use { factory.newDocumentBuilder().parse(it).documentElement }

    fun normalizedValue(name: String, value: String): String {
        var normalized = value
            .replace("\${basePackageName}", resolvedVendor)
        if (name == "android:name" || name == "android:targetActivity") {
            normalized = when {
                normalized.startsWith(".") -> "com.google.android.gms$normalized"
                !normalized.contains(".") -> "com.google.android.gms.$normalized"
                else -> normalized
            }
        }
        return rewriteGmsCoreVendorOccurrences(normalized, resolvedVendor)
    }

    fun copyAttributes(target: XmlElement, source: Element) {
        val attributes = source.attributes
        for (index in 0 until attributes.length) {
            val attribute = attributes.item(index)
            val name = attribute.nodeName
            if (name.startsWith("android:")) {
                target.setAttribute(name, resolveEmbeddedResource(normalizedValue(name, attribute.nodeValue)))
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

/**
 * The bundled MicroG DEX was assembled against a resource table that stored `id` resources at
 * `0x7f80xxxx`; the merged table stores the same entries at `0x8009xxxx`. Without translating
 * those values, `findViewById()` lookups return null and AppCompat/Material widgets abort while
 * inflating MicroG screens. Only 32-bit `const` literals are translated: `const/high16` values
 * such as `0x7f800000` are float infinities, not resource ids.
 */
private fun remapEmbeddedResourceId(value: Int): Int =
    if ((value ushr 16) == 0x7f80) (0x80 shl 24) or (0x09 shl 16) or (value and 0xffff) else value

/**
 * Compiled XML resources (layouts/drawables/menus/etc.) in the embedded bundle also carry the
 * pre-merge 0x7f80xxxx IDs. Remap them to 0x8009xxxx so inflated views resolve to the merged table.
 */
private fun remapEmbeddedBinaryResourceIds(bytes: ByteArray): ByteArray {
    val out = bytes.copyOf()
    var i = 0
    var changed = false
    while (i <= out.size - 4) {
        val v = (out[i].toInt() and 0xff) or
            ((out[i + 1].toInt() and 0xff) shl 8) or
            ((out[i + 2].toInt() and 0xff) shl 16) or
            ((out[i + 3].toInt() and 0xff) shl 24)
        if ((v ushr 16) == 0x7f80) {
            val remapped = (0x80 shl 24) or (0x09 shl 16) or (v and 0xffff)
            out[i] = (remapped and 0xff).toByte()
            out[i + 1] = ((remapped ushr 8) and 0xff).toByte()
            out[i + 2] = ((remapped ushr 16) and 0xff).toByte()
            out[i + 3] = ((remapped ushr 24) and 0xff).toByte()
            changed = true
            i += 4
        } else {
            i += 1
        }
    }
    return if (changed) out else bytes
}

private fun remapEmbeddedResourceValue(value: EncodedValue): EncodedValue = when (value) {
    is IntEncodedValue -> {
        val remapped = remapEmbeddedResourceId(value.value)
        if (remapped == value.value) value else ImmutableIntEncodedValue(remapped)
    }
    is ArrayEncodedValue -> {
        val remapped = value.value.map(::remapEmbeddedResourceValue)
        if (remapped == value.value) value else ImmutableArrayEncodedValue(remapped)
    }
    else -> value
}

private fun relocateEmbeddedDex(bytes: ByteArray, output: File, vendor: EmbeddedVendor): ByteArray {
    val input = DexBackedDexFile.fromInputStream(Opcodes.getDefault(), ByteArrayInputStream(bytes))
    val rewriter = DexRewriter(object : RewriterModule() {
        fun rewriteVendorString(value: String): String {
            var rewritten = when (value) {
                "androidx.work.workdb" -> "androidx.work.workdc"
                "com.google" -> vendor.vendor
                else -> value
            }
            rewritten = rewriteGmsCoreVendorOccurrences(rewritten, vendor.vendor)
            return rewritten
        }

        override fun getEncodedValueRewriter(rewriters: Rewriters): Rewriter<EncodedValue> {
            val defaultRewriter = super.getEncodedValueRewriter(rewriters)
            return Rewriter { value ->
                when (value) {
                    is com.android.tools.smali.dexlib2.iface.value.StringEncodedValue -> {
                        val remapped = remapEmbeddedResourceValue(value)
                        val original = (remapped as? com.android.tools.smali.dexlib2.iface.value.StringEncodedValue)?.value
                        val rewritten = original?.let(::rewriteVendorString)
                        if (rewritten != null && rewritten != original) {
                            com.android.tools.smali.dexlib2.immutable.value.ImmutableStringEncodedValue(rewritten)
                        } else remapped
                    }
                    else -> {
                        val remapped = remapEmbeddedResourceValue(value)
                        defaultRewriter.rewrite(remapped)
                    }
                }
            }
        }

        override fun getInstructionRewriter(rewriters: Rewriters): Rewriter<Instruction> {
            val defaultRewriter = super.getInstructionRewriter(rewriters)
            return Rewriter { instruction ->
                val oldString = if (instruction is ReferenceInstruction && instruction.referenceType == ReferenceType.STRING) {
                    (instruction.reference as StringReference).string
                } else null
                val newString = oldString?.let(::rewriteVendorString)
                when {
                    newString != null && newString != oldString && instruction is OneRegisterInstruction -> {
                        // Preserve the original instruction width so branch and try offsets remain valid.
                        val newName = ImmutableStringReference(newString)
                        if (instruction.opcode == Opcode.CONST_STRING_JUMBO) {
                            BuilderInstruction31c(Opcode.CONST_STRING_JUMBO, instruction.registerA, newName)
                        } else {
                            BuilderInstruction21c(Opcode.CONST_STRING, instruction.registerA, newName)
                        }
                    }
                    instruction is Instruction31i -> {
                        val remapped = remapEmbeddedResourceId(instruction.narrowLiteral)
                        if (remapped == instruction.narrowLiteral) defaultRewriter.rewrite(instruction)
                        else BuilderInstruction31i(instruction.opcode, instruction.registerA, remapped)
                    }
                    instruction is ArrayPayload && instruction.elementWidth == 4 -> {
                        val elements = instruction.arrayElements
                        val remapped = elements.map { remapEmbeddedResourceId(it.toInt()) as Number }
                        val changed = elements.indices.any { remapped[it].toInt() != elements[it].toInt() }
                        if (changed) BuilderArrayPayload(instruction.elementWidth, remapped)
                        else defaultRewriter.rewrite(instruction)
                    }
                    else -> defaultRewriter.rewrite(instruction)
                }
            }
        }

        override fun getFieldRewriter(rewriters: Rewriters): Rewriter<Field> {
            val defaultRewriter = super.getFieldRewriter(rewriters)
            return Rewriter { field ->
                val rewritten = defaultRewriter.rewrite(field)
                val initialValue = rewritten.initialValue
                val remapped = if (initialValue == null) null else remapEmbeddedResourceValue(initialValue)
                val remappedString = (remapped as? com.android.tools.smali.dexlib2.iface.value.StringEncodedValue)?.value
                    ?.let(::rewriteVendorString)
                val finalValue = if (remappedString != null && remapped is com.android.tools.smali.dexlib2.iface.value.StringEncodedValue && remappedString != remapped.value) {
                    com.android.tools.smali.dexlib2.immutable.value.ImmutableStringEncodedValue(remappedString)
                } else remapped
                if (finalValue === initialValue) rewritten
                else ImmutableField(
                    rewritten.definingClass,
                    rewritten.name,
                    rewritten.type,
                    rewritten.accessFlags,
                    finalValue,
                    rewritten.annotations,
                    rewritten.hiddenApiRestrictions,
                )
            }
        }

        override fun getTypeRewriter(rewriters: Rewriters): Rewriter<String> = Rewriter { type ->
            val arrayPrefix = type.takeWhile { it == '[' }
            val descriptor = type.substring(arrayPrefix.length)
            if (!descriptor.startsWith("L") || !descriptor.endsWith(";")) type
            else {
                val internalName = descriptor.substring(1, descriptor.length - 1)
                if (shouldRelocateEmbeddedClass(internalName, vendor.vendor)) {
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

private fun addEmbeddedRuntimeManifest(
    appPackage: String,
    accountsAuthority: String,
    exportAccountsProvider: Boolean,
    vendor: EmbeddedVendor,
    resolveEmbeddedResource: (String) -> String,
) {
    val c2dmPrefix = vendor.c2dmPrefix
    val microgBasePackageName = vendor.vendor
    val gmsPrefix = vendor.gmsPrefix
    resourceXml("AndroidManifest.xml").use { manifest ->
        val root = manifest.root
        val application = manifest.elements("application").first()

        // Keep all upstream MicroG activities and aliases available in the host. The curated
        // snapshot is generated from the bundled MicroG 7.4.0 manifest and retains their intent
        // filters, process, theme, export, and task settings.
        mergeEmbeddedActivities(application, vendor.vendor, resolveEmbeddedResource)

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

        addPermission("$c2dmPrefix.permission.RECEIVE", "normal")
        addPermission("$c2dmPrefix.permission.SEND", "signature")
        addPermission("$microgBasePackageName.android.gtalkservice.permission.GTALK_SERVICE", "signature")
        addPermission("$microgBasePackageName.gms.STATUS_BROADCAST", "normal")
        addPermission("$gmsPrefix.auth.permission.GOOGLE_ACCOUNT_CHANGE", "signature")
        addPermission("$appPackage.permission.READ_SETTINGS", "signature")
        addPermission("$appPackage.permission.WRITE_SETTINGS", "signature")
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
            "android.permission.FOREGROUND_SERVICE_DATA_SYNC",
            "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK",
            "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
            "$microgBasePackageName.android.gtalkservice.permission.GTALK_SERVICE",
            "$microgBasePackageName.gms.STATUS_BROADCAST",
            "$gmsPrefix.auth.permission.GOOGLE_ACCOUNT_CHANGE",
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

        addService("org.microg.gms.checkin.CheckinService", true, action = "$gmsPrefix.checkin.BIND_TO_SERVICE")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.checkin.CheckinService" }
            .setAttribute("android:foregroundServiceType", "dataSync")
        addService("org.microg.gms.gcm.PushRegisterService", true, ":persistent")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.gcm.PushRegisterService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "$c2dmPrefix.intent.REGISTER") }
                appendChild("action") { setAttribute("android:name", "$c2dmPrefix.intent.UNREGISTER") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
            }
        addService("org.microg.gms.gcm.McsService", false, ":persistent")
        addService("org.microg.gms.gcm.GcmInGmsService", false, ":persistent")
        addReceiver("org.microg.gms.gcm.PushRegisterReceiver", true, ":persistent", "$microgBasePackageName.iid.TOKEN_REQUEST")
        addReceiver(
            "org.microg.gms.gcm.GcmRegistrationReceiver", false, ":persistent",
            "$microgBasePackageName.gms.gcm.CONNECTED", "$microgBasePackageName.gms.gcm.REGISTER_ACCOUNT",
            "$microgBasePackageName.gms.gcm.REGISTER_ALL_ACCOUNTS", "$c2dmPrefix.intent.RECEIVE",
        )
        addReceiver("org.microg.gms.gcm.SendReceiver", true, ":persistent", "$microgBasePackageName.android.gcm.intent.SEND")
        addReceiver("org.microg.gms.gcm.ServiceInfoReceiver", false, ":persistent")
        addReceiver(
            "org.microg.gms.gcm.TriggerReceiver", true, ":persistent",
            "android.intent.action.BOOT_COMPLETED",
            "android.intent.action.AIRPLANE_MODE",
            "android.net.conn.CONNECTIVITY_CHANGE",
            "android.net.conn.BACKGROUND_DATA_SETTING_CHANGED",
            "$microgBasePackageName.gms.gcm.RECONNECT",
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
                setAttribute("android:resource", "@xml/authenticator")
            }
            appendChild("meta-data") {
                setAttribute("android:name", "android.accounts.AccountAuthenticator.customTokens")
                setAttribute("android:value", "1")
            }
        }

        addService("com.google.android.gms.auth.GetToken", true)
        addService("org.microg.gms.signin.SignInService", true, action = "$gmsPrefix.signin.service.START")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.signin.SignInService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.signin.service.START") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
            }
        addService("org.microg.gms.auth.signin.AuthSignInService", true, action = "$gmsPrefix.auth.api.signin.service.START")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.auth.signin.AuthSignInService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.auth.api.signin.service.START") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
            }
        addService("org.microg.gms.auth.signin.SignInConfigurationService", false)
        addService("org.microg.gms.auth.credentials.CredentialsService", true)
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.auth.credentials.CredentialsService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "$gmsPrefix.auth.api.credentials.service.START") }
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.auth.api.credentials.service.START") }
            }
        addService("org.microg.gms.auth.proxy.AuthProxyService", true)
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.auth.proxy.AuthProxyService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "$gmsPrefix.auth.service.START") }
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.auth.service.START") }
            }
        addService("org.microg.gms.auth.appcert.AppCertService", true, action = "$gmsPrefix.auth.be.appcert.AppCertService")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.auth.appcert.AppCertService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.auth.be.appcert.AppCertService") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
            }
        addService("org.microg.gms.credential.CredentialManagerService", true, action = "$gmsPrefix.credential.manager.service.firstparty.START")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.credential.CredentialManagerService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.credential.manager.service.firstparty.START") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
            }
        addService("org.microg.gms.auth.credentials.identity.AuthorizationService", true, action = "$gmsPrefix.auth.api.identity.service.authorization.START")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.auth.credentials.identity.AuthorizationService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.auth.api.identity.service.authorization.START") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
            }
        addService("org.microg.gms.auth.credentials.identity.IdentitySignInService", true, action = "$gmsPrefix.auth.api.identity.service.signin.START")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.auth.credentials.identity.IdentitySignInService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.auth.api.identity.service.signin.START") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
            }
        addService("org.microg.gms.auth.folsom.KeyRetrievalService", true, action = "$gmsPrefix.auth.key.retrieval.service.START")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.auth.folsom.KeyRetrievalService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.auth.key.retrieval.service.START") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
            }
        addService("org.microg.gms.auth.account.data.AccountDataService", true, action = "$gmsPrefix.auth.account.data.service.START")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.auth.account.data.AccountDataService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.auth.account.data.service.START") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
            }
        addService("org.microg.gms.potokens.PoTokensService", true, action = "$gmsPrefix.potokens.service.START")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.potokens.PoTokensService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.potokens.service.START") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
            }
        // These actions stay independent of the MicroG package name and are resolved by the
        // embedded stream-spoofing patch to request API or locally generated Morphe tokens.
        addService(
            "org.microg.gms.potokens.MorpheApiPoTokensService",
            true,
            action = "app.morphe.microg.api.potokens.service.START",
        )
        addService(
            "org.microg.gms.potokens.MorpheLocalPoTokensService",
            true,
            action = "app.morphe.microg.local.potokens.service.START",
        )
        addService("org.microg.gms.googlehelp.GoogleHelpService", true, action = "$gmsPrefix.googlehelp.service.GoogleHelpService.START")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.googlehelp.GoogleHelpService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.googlehelp.service.GoogleHelpService.START") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
            }
        addService("org.microg.gms.feedback.FeedbackService", true, action = "$gmsPrefix.feedback.internal.IFeedbackService")
        application.elements("service").first { it.attribute("android:name") == "org.microg.gms.feedback.FeedbackService" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.feedback.internal.IFeedbackService") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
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
        addReceiver("org.microg.gms.auth.gcm.GcmReceiver", false, ":persistent", "$microgBasePackageName.gms.gcm.MESSAGE_RECEIVE", "$microgBasePackageName.gms.gcm.NOTIFY_COMPLETE")
        addService("org.microg.gms.auth.gcm.GcmReceiverService", false, ":persistent")

        if (application.elements("provider").none { it.attribute("android:name") == "org.microg.gms.gservices.GServicesProvider" }) {
            application.appendChild("provider") {
                setAttribute("android:name", "org.microg.gms.gservices.GServicesProvider")
                setAttribute("android:authorities", "$microgBasePackageName.android.gsf.gservices")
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
        settingsProvider.setAttribute("android:authorities", "$appPackage.microg.settings")
        settingsProvider.setAttribute("android:exported", "true")
        settingsProvider.setAttribute("android:grantUriPermissions", "true")
        settingsProvider.setAttribute("android:readPermission", "$appPackage.permission.READ_SETTINGS")
        settingsProvider.setAttribute("android:writePermission", "$appPackage.permission.WRITE_SETTINGS")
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
        addProvider("org.microg.gms.feeds.SubscribedFeedsProvider", "$microgBasePackageName.android.gsf.subscribedfeeds", true)
        addProvider("org.microg.gms.phenotype.ConfigurationProvider", "$gmsPrefix.phenotype", true)
        addProvider("org.microg.gms.settings.GmsFileProvider", "$gmsPrefix.fileprovider", false, grantUriPermissions = true)
        addProvider("org.microg.gms.chimera.ServiceProvider", "$gmsPrefix.chimera", true)
        application.elements("provider").first { it.attribute("android:name") == "org.microg.gms.settings.GmsFileProvider" }
            .appendChild("meta-data") {
                setAttribute("android:name", "android.support.FILE_PROVIDER_PATHS")
                setAttribute("android:resource", "@xml/file_provider_paths")
            }
        addProvider("org.microg.gms.embedded.shaded.androidx.startup.InitializationProvider", "$appPackage.androidx-startup", false)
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
        addService("org.microg.gms.phenotype.PhenotypeService", true, action = "$gmsPrefix.phenotype.service.START")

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
            taskAffinity: String? = null,
        ) {
            val activity = application.elements("activity")
                .firstOrNull { it.attribute("android:name") == name }
                ?: application.appendChild("activity") { setAttribute("android:name", name) }
            activity.apply {
                setAttribute("android:name", name)
                setAttribute("android:exported", exported.toString())
                theme?.let { setAttribute("android:theme", resolveEmbeddedResource(it)) }
                if (excludeFromRecents) setAttribute("android:excludeFromRecents", "true")
                launchMode?.let { setAttribute("android:launchMode", it) }
                configChanges?.let { setAttribute("android:configChanges", it) }
                windowSoftInputMode?.let { setAttribute("android:windowSoftInputMode", it) }
                process?.let { setAttribute("android:process", it) }
                taskAffinity?.let { setAttribute("android:taskAffinity", it) }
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
            "$gmsPrefix.android.gms.common.account.CHOOSE_ACCOUNT",
            "$gmsPrefix.android.gms.common.account.CHOOSE_ACCOUNT_USERTILE",
            "com.google.android.gms.common.account.CHOOSE_ACCOUNT",
            "com.google.android.gms.common.account.CHOOSE_ACCOUNT_USERTILE",
            theme = "@style/Theme.AppCompat.DayNight.Dialog",
            excludeFromRecents = true,
        )
        addActivity(
            "org.microg.gms.auth.AskPermissionActivity", exported = false,
            theme = "@style/Theme.AppCompat.DayNight.Dialog", excludeFromRecents = true,
        )
        addActivity(
            "org.microg.gms.auth.AskPackageOverrideActivity", exported = false,
            theme = "@style/Theme.App", excludeFromRecents = true,
        )
        addActivity("com.google.android.gms.auth.TokenActivity")
        addActivity(
            "org.microg.gms.auth.signin.AuthSignInActivity",
            "$gmsPrefix.android.gms.auth.GOOGLE_SIGN_IN",
            "com.google.android.gms.auth.GOOGLE_SIGN_IN",
            theme = "@style/Theme.AppCompat.DayNight.Dialog",
            configChanges = "keyboardHidden|keyboard|orientation|screenSize",
        )
        addActivity(
            "org.microg.gms.auth.signin.AssistedSignInActivity",
            "$gmsPrefix.android.gms.auth.api.credentials.ASSISTED_SIGNIN",
            "com.google.android.gms.auth.api.credentials.ASSISTED_SIGNIN",
            theme = "@style/Theme.App",
            launchMode = "singleTask",
            configChanges = "keyboardHidden|keyboard|orientation|screenSize|smallestScreenSize|layoutDirection",
        )
        addActivity("org.microg.gms.ui.UnpackingRedirectActivity", "com.google.android.gms.ui.UNPACKING_REDIRECT", theme = "@style/Theme.App", excludeFromRecents = true)
        addActivity("org.microg.gms.auth.folsom.ui.GenericActivity", exported = false)
        addActivity("org.microg.gms.auth.consent.ConsentSignInActivity", exported = false, theme = "@style/Theme.AppCompat.DayNight.Dialog", excludeFromRecents = true, configChanges = "keyboardHidden|keyboard|orientation|screenSize")
        addActivity("org.microg.gms.accountaction.AccountActionActivity", theme = "@style/Theme.App")
        addActivity("org.microg.gms.ui.AskPushPermission", exported = false, theme = "@style/Theme.App", excludeFromRecents = true, configChanges = "keyboardHidden|keyboard|orientation|screenSize")
        addActivity("org.microg.gms.ui.GoogleMoreFragment\$AsActivity", exported = false)
        if (application.elements("provider").none { it.attribute("android:name") == "org.microg.gms.auth.AccountContentProvider" }) {
            application.appendChild("provider") {
                setAttribute("android:name", "org.microg.gms.auth.AccountContentProvider")
                setAttribute("android:authorities", accountsAuthority)
                setAttribute("android:exported", exportAccountsProvider.toString())
            }
        }
        addActivity(
            "org.microg.gms.auth.login.LoginActivity", "$gmsPrefix.auth.login.LOGIN", "com.google.android.gms.auth.login.LOGIN",
            theme = "@style/Theme.App.Login", launchMode = "singleTop",
            configChanges = "uiMode|orientation|keyboardHidden|keyboard|screenSize",
            windowSoftInputMode = "adjustResize",
        )
        addActivity(
            "org.microg.gms.accountsettings.ui.MainActivity",
            "$gmsPrefix.accountsettings.MY_ACCOUNT",
            "$gmsPrefix.accountsettings.ACCOUNT_PREFERENCES_SETTINGS",
            "$gmsPrefix.accountsettings.PRIVACY_SETTINGS",
            "$gmsPrefix.accountsettings.SECURITY_SETTINGS",
            "com.google.android.gms.accountsettings.MY_ACCOUNT",
            "com.google.android.gms.accountsettings.ACCOUNT_PREFERENCES_SETTINGS",
            "com.google.android.gms.accountsettings.PRIVACY_SETTINGS",
            "com.google.android.gms.accountsettings.SECURITY_SETTINGS",
            exported = false, theme = "@style/Theme.App",
        )
        addActivity(
            "org.microg.gms.accountsettings.ui.LoaderActivity",
            "$gmsPrefix.accountsettings.action.VIEW_SETTINGS",
            "$gmsPrefix.accountsettings.action.BROWSE_SETTINGS",
            "com.google.android.gms.accountsettings.action.VIEW_SETTINGS",
            "com.google.android.gms.accountsettings.action.BROWSE_SETTINGS",
            theme = "@style/Theme.AppCompat.DayNight.Dialog",
            excludeFromRecents = true,
        )
        application.elements("activity").first { it.attribute("android:name") == "org.microg.gms.accountsettings.ui.LoaderActivity" }
            .appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "$gmsPrefix.accountsettings.action.BROWSE_SETTINGS") }
                appendChild("action") { setAttribute("android:name", "com.google.android.gms.accountsettings.action.BROWSE_SETTINGS") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.DEFAULT") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.BROWSABLE") }
            }
        addActivity("com.google.android.gms.family.v2.manage.FamilyManagementActivity", "$gmsPrefix.family.v2.MANAGE")
        addActivity("com.google.android.gms.family.v2.manage.DeleteMemberActivity", "$gmsPrefix.family.v2.DELETE_MEMBER")
        // These AppCompat activities inherit a framework or host theme from the bundled manifest,
        // which lacks the embedded AppCompat attributes and crashes in AppCompatDelegate.

    }
}

private fun embeddedMicroGDexStreams(vendor: EmbeddedVendor = resolveEmbeddedVendor()): Iterable<Supplier<InputStream>> {
    val dexArchive = inputStreamFromBundledResource("embedded", "microg-runtime-dex-play.bin")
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
        val relocated = relocateEmbeddedDex(bytes, relocatedDirectory.resolve("classes$index.dex"), vendor)
        Supplier { ByteArrayInputStream(relocated) }
    }
}

private object EmbeddedMicroGLoginOnCreateFingerprint : Fingerprint(
    definingClass = "Lorg/microg/gms/auth/login/LoginActivity;",
    name = "onCreate",
    returnType = "V",
    parameters = listOf("Landroid/os/Bundle;"),
)

private object EmbeddedMicroGCloseWebFingerprint : Fingerprint(
    definingClass = "Lorg/microg/gms/auth/login/LoginActivity;",
    name = "closeWeb",
    returnType = "V",
    parameters = listOf("Z"),
)

private object EmbeddedMicroGRetrieveRtTokenStartFingerprint : Fingerprint(
    definingClass = "Lorg/microg/gms/auth/login/LoginActivity;",
    name = "retrieveRtToken",
    returnType = "V",
    parameters = listOf("Ljava/lang/String;"),
)

private object EmbeddedMicroGRetrieveRtTokenExceptionFingerprint : Fingerprint(
    definingClass = "Lorg/microg/gms/auth/login/LoginActivity\$2;",
    name = "onException",
    returnType = "V",
    parameters = listOf("Ljava/lang/Exception;"),
)

private object EmbeddedMicroGRetrieveGmsTokenStartFingerprint : Fingerprint(
    definingClass = "Lorg/microg/gms/auth/login/LoginActivity;",
    name = "retrieveGmsToken",
    returnType = "V",
    parameters = listOf("Landroid/accounts/Account;"),
)

private object EmbeddedMicroGRetrieveGmsTokenExceptionFingerprint : Fingerprint(
    definingClass = "Lorg/microg/gms/auth/login/LoginActivity\$3;",
    name = "onException",
    returnType = "V",
    parameters = listOf("Ljava/lang/Exception;"),
)

private object EmbeddedMicroGSaveAccountStartFingerprint : Fingerprint(
    definingClass = "Lorg/microg/gms/auth/login/LoginActivity;",
    name = "saveAccount",
    returnType = "V",
    parameters = listOf("Landroid/accounts/Account;", "Lorg/microg/gms/auth/AuthResponse;"),
)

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
private fun addMicroGResourcesToHostPackageTable(vendor: EmbeddedVendor) {
    val appPackage = setOrGetFallbackPackageName(MORPHE_YOUTUBE_PACKAGE_NAME)
    val gmsPrefix = vendor.gmsPrefix
    val microgBasePackageName = vendor.vendor
    val resourceArchive = openBundledResource("embedded", "microg-resources-play.bin")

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
        val microGPackage = findEmbeddedArsclibPackage(tableBlock, vendor)
        val originalPackageName = invokeArsclib(microGPackage, "getName") as? String
        // Keep the embedded package name distinct from the host app package. Both packages share
        // the same APK; giving them the same name makes resource-package resolution ambiguous on
        // Android, which can prevent 0x80 theme/style resources from being applied at runtime.
        invokeArsclib(microGPackage, "setName", gmsPrefix)
        // Android builds each package's dynamic reference table from the package name in the
        // resource header and RES_TABLE_LIBRARY_TYPE. If only the header is renamed, package
        // 0x80 resource IDs have no mapping at runtime and every style/theme lookup fails.
        renameEmbeddedLibraryPackage(microGPackage, originalPackageName, gmsPrefix)

        // Rewrite embedded vendor strings in the table (global pool + package string resources).
        run {
            val pool = invokeArsclib(tableBlock, "getStringPool")
            if (pool != null) {
                val count = (invokeArsclib(pool, "size") as Number).toInt()
                for (i in 0 until count) {
                    val item = invokeArsclib(pool, "get", i) ?: continue
                    val value = invokeArsclib(item, "get") as? String ?: continue
                    val rewritten = rewriteGmsCoreVendorOccurrences(value, vendor.vendor)
                    if (rewritten != value) invokeArsclib(item, "set", rewritten)
                }
            }
            listOf("package_id", "var_authenticator_account_type", "var_contact_syncadapter_account_type").forEach { name ->
                val res = invokeArsclib(microGPackage, "getResource", "string", name) ?: return@forEach
                val entries = invokeArsclib(res, "iterator") as Iterator<*>
                while (entries.hasNext()) {
                    val entry = entries.next() ?: continue
                    val rv = invokeArsclib(entry, "getResValue") ?: continue
                    val data = invokeArsclib(rv, "getDataAsString") as? String ?: continue
                    val rewritten = rewriteGmsCoreVendorOccurrences(data, vendor.vendor)
                    if (rewritten != data) invokeArsclib(entry, "setDataAsString", rewritten)
                }
            }
        }
        // CoordinatorLayout reflectively loads this behavior name from a string resource.
        // Relocate it with the DEX classes or the unshaded Material behavior is not a subclass
        // of MicroG's shaded CoordinatorLayout.Behavior and settings inflation crashes.
        rewriteEmbeddedClassNameString(microGPackage, "appbar_scrolling_view_behavior", vendor.vendor)
        updateEmbeddedDeviceProfileLabels(microGPackage)
        val accountLabelRewrite = configureEmbeddedAccountLabel(microGPackage, EMBEDDED_ACCOUNT_LABEL)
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
        // Validate the theme parent chain before it is serialized/decoded so both the in-memory
        // merge path and staged workspace rebuild path keep required inherited attributes.
        applyEmbeddedMicroGThemeColors(microGPackage, appPackage)
        ensureEmbeddedThemeColorAttributes(microGPackage)
        validateEmbeddedThemeInheritance(microGPackage)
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
                                    var xmlBytes = rewriteEmbeddedXmlVendorStrings(bytes, vendor.vendor)
                                    xmlBytes = rewriteEmbeddedToolbarLayout(xmlBytes, vendor.vendor)
                                    if (entry.name == accountLabelRewrite.path) {
                                        xmlBytes = rewriteEmbeddedAuthenticatorLabelReference(xmlBytes, accountLabelRewrite)
                                    }
                                    remapEmbeddedBinaryResourceIds(xmlBytes)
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
        if (packageId != 0x80 || packageName != gmsPrefix) {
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
            findEmbeddedArsclibPackage(inputTableBlock, vendor)
            true
        } catch (_: PatchException) {
            false
        }
        if (alreadyContainsMicroG) {
            throw PatchException("The patched APK already contains the MicroG resource package $gmsPrefix")
        }
        invokeArsclib(inputTableBlock, "merge", microGTableBlock, false)
        invokeArsclib(inputTableBlock, "refresh")
        val mergedMicroGPackage = findEmbeddedArsclibPackage(inputTableBlock, vendor)
        validateEmbeddedThemeInheritance(mergedMicroGPackage)
        if (invokeArsclib(mergedMicroGPackage, "getResource", "xml", "preferences_accounts") == null) {
            throw PatchException("Embedded MicroG resource xml/preferences_accounts was not merged into $gmsPrefix")
        }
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

    // Stage the merged MicroG package in the workspace so a full resource-table rebuild can
    // re-encode it. The patcher may drop the in-memory input table on small heaps and rebuild
    // from decoded workspace files; without this, package 0x80 is missing and encoding fails
    // with "Resource not found" for references in changed XML files.
    val workingDir = getResourceCoderField(coder, "workingDir") as File
    val stagedMicroGPackage = workingDir.resolve("resources/package_2_microg")
    stagedMicroGPackage.mkdirs()
    copyDirectory(microGPackageDirectory, stagedMicroGPackage)
    // Ensure file-backed resources exist at the paths the merged table references.
    ZipFile(remappedResourceApk).use { zip ->
        zip.entries().asSequence().filter { entry ->
            !entry.isDirectory && entry.name.startsWith("res/") &&
                !entry.name.substringAfter("res/").substringBefore('/').startsWith("values")
        }.forEach { entry ->
            val file = stagedMicroGPackage.resolve(entry.name)
            if (!file.exists()) {
                file.parentFile.mkdirs()
                zip.getInputStream(entry).use { input -> file.outputStream().use { out -> input.copyTo(out) } }
            }
        }
    }

    retainMergedTableUntilEncoding(coder)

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

    // Potoken's JNI library must be in the host APK's native-library directory for System.loadLibrary.
    val hostAbis = listApkEntries("lib/").mapNotNullTo(mutableSetOf()) { path ->
        path.split('/').getOrNull(1)
    }
    ZipFile(remappedResourceApk).use { zip ->
        val nativeLibraryEntries = zip.entries().asSequence()
            .filter { !it.isDirectory && it.name.startsWith("lib/") }
            .toList()
        val embeddedAbis = nativeLibraryEntries.mapNotNullTo(mutableSetOf()) { entry ->
            entry.name.split('/').getOrNull(1)
        }
        val supportedAbis = if (hostAbis.isEmpty()) embeddedAbis else embeddedAbis intersect hostAbis
        if (nativeLibraryEntries.isNotEmpty() && supportedAbis.isEmpty()) {
            throw PatchException("Embedded MicroG native libraries have no ABI in common with the host APK")
        }
        nativeLibraryEntries.forEach { entry ->
            val path = entry.name
            val abi = path.split('/').getOrNull(1) ?: return@forEach
            if (abi !in supportedAbis) return@forEach
            val bytes = zip.getInputStream(entry).use { input -> input.readBytes() }
            val target = resourceFile(path, copy = false)
            if (listApkEntries(path).isNotEmpty()) {
                if (!resourceFile(path).readBytes().contentEquals(bytes)) {
                    throw PatchException("Embedded MicroG native library conflicts with a host library: $path")
                }
            } else {
                target.parentFile.mkdirs()
                target.writeBytes(bytes)
            }
        }
    }
}



private fun getResourceCoderField(coder: Any, name: String): Any? {
    val field = generateSequence<Class<*>>(coder.javaClass) { it.superclass }
        .firstNotNullOfOrNull { runCatching { it.getDeclaredField(name) }.getOrNull() } ?: return null
    field.isAccessible = true
    return field.get(coder)
}

private fun copyDirectory(source: File, target: File) {
    source.walkTopDown().forEach { file ->
        val dest = target.resolve(file.relativeTo(source))
        if (file.isDirectory) {
            dest.mkdirs()
        } else {
            dest.parentFile.mkdirs()
            file.copyTo(dest, overwrite = true)
        }
    }
}

private fun retainMergedTableUntilEncoding(coder: Any) {
    if (Runtime.getRuntime().maxMemory() >= 960L * 1024 * 1024) return
    val field = generateSequence<Class<*>>(coder.javaClass) { it.superclass }
        .firstNotNullOfOrNull { runCatching { it.getDeclaredField("holdInputModule") }.getOrNull() } ?: return
    field.isAccessible = true
    field.setBoolean(coder, true)
}


private fun renameEmbeddedLibraryPackage(
    microGPackage: Any,
    originalPackageName: String?,
    resolvedPackageName: String,
) {
    val libraryList = invokeArsclib(microGPackage, "getLibraryList") ?: return
    val blockCount = (invokeArsclib(libraryList, "size") as? Number)?.toInt() ?: return
    for (blockIndex in 0 until blockCount) {
        val block = invokeArsclib(libraryList, "get", blockIndex) ?: continue
        val entryCount = (invokeArsclib(block, "size") as? Number)?.toInt() ?: continue
        for (entryIndex in 0 until entryCount) {
            val info = invokeArsclib(block, "get", entryIndex) ?: continue
            val id = (invokeArsclib(info, "getId") as? Number)?.toInt()
            val name = invokeArsclib(info, "getName") as? String
            if (id == 0x80 || (originalPackageName != null && name == originalPackageName)) {
                invokeArsclib(info, "setName", resolvedPackageName)
            }
        }
    }
}

private fun validateEmbeddedThemeInheritance(microGPackage: Any) {
    val settingsColorsId = arsclibResourceId(microGPackage, "style", "Theme.Base.SettingsColors")
        ?: throw PatchException("Embedded MicroG style Theme.Base.SettingsColors is missing")
    val baseResource = invokeArsclib(microGPackage, "getResource", "style", "Theme.Base")
        ?: throw PatchException("Embedded MicroG style Theme.Base is missing")
    val baseEntries = invokeArsclib(baseResource, "iterator") as? Iterator<*>
        ?: throw PatchException("Embedded MicroG style Theme.Base cannot be iterated")

    var checkedEntries = 0
    while (baseEntries.hasNext()) {
        val entry = baseEntries.next() ?: continue
        val mapEntry = invokeArsclib(entry, "getResTableMapEntry")
            ?: throw PatchException("Embedded MicroG style Theme.Base has a non-style entry")
        val parentId = (invokeArsclib(mapEntry, "getParentId") as? Number)?.toInt()
            ?: throw PatchException("Embedded MicroG style Theme.Base has no parent")
        if (parentId != settingsColorsId) {
            throw PatchException(
                "Embedded MicroG style Theme.Base must inherit from Theme.Base.SettingsColors " +
                    "(expected 0x${settingsColorsId.toString(16)}, found 0x${parentId.toString(16)})",
            )
        }
        checkedEntries++
    }
    if (checkedEntries == 0) {
        throw PatchException("Embedded MicroG style Theme.Base has no entries")
    }

    fun requireAttr(styleName: String, attrName: String) {
        val styleResource = invokeArsclib(microGPackage, "getResource", "style", styleName)
            ?: throw PatchException("Embedded MicroG style $styleName is missing")
        val styleEntry = invokeArsclib(styleResource, "get")
            ?: throw PatchException("Embedded MicroG style $styleName has no default entry")
        val attrId = arsclibResourceId(microGPackage, "attr", attrName)
            ?: throw PatchException("Embedded MicroG attr $attrName is missing")
        val mapArray = invokeArsclib(styleEntry, "getResValueMapArray")
            ?: throw PatchException("Embedded MicroG style $styleName has no style map")
        val mapSize = (invokeArsclib(mapArray, "size") as? Number)?.toInt()
            ?: throw PatchException("Could not inspect embedded MicroG style $styleName")
        val containsAttribute = (0 until mapSize).any { index ->
            val item = invokeArsclib(mapArray, "get", index) ?: return@any false
            (invokeArsclib(item, "getNameId") as? Number)?.toInt() == attrId
        }
        if (!containsAttribute) {
            throw PatchException("Embedded MicroG style $styleName is missing required attribute $attrName")
        }
    }

    requireAttr("Theme.Base.SettingsColors", "colorSettingsPage")
    requireAttr("Theme.Base.SettingsColors", "colorSettingsCard")
    requireAttr("Theme.App.Login", "colorSettingsPage")
    requireAttr("Theme.App.Login", "colorSettingsCard")
}

/**
 * Replace MicroG's standalone Material palette with the color resources generated by Morphe's
 * Theme patch. The values and values-night entries intentionally point at different aliases:
 * the host Theme patch selects the matching light/dark background and opposite-theme text color
 * through its existing MCC/MNC variants.
 */
private fun ensureEmbeddedThemeColorAttributes(microGPackage: Any) {
    fun putColor(styleName: String, attrName: String, colorName: String) {
        val attrId = arsclibResourceId(microGPackage, "attr", attrName)
            ?: throw PatchException("Embedded MicroG attr $attrName is missing")
        val colorId = arsclibResourceId(microGPackage, "color", colorName)
            ?: throw PatchException("Embedded MicroG color $colorName is missing")
        val style = invokeArsclib(microGPackage, "getResource", "style", styleName)
            ?: throw PatchException("Embedded MicroG style $styleName is missing")
        val entries = invokeArsclib(style, "iterator") as? Iterator<*>
            ?: throw PatchException("Embedded MicroG style $styleName cannot be iterated")
        while (entries.hasNext()) {
            val entry = entries.next() ?: continue
            val map = invokeArsclib(entry, "getResValueMapArray")
                ?: throw PatchException("Embedded MicroG style $styleName has no style map")
            val mapSize = (invokeArsclib(map, "size") as? Number)?.toInt()
                ?: throw PatchException("Could not inspect embedded MicroG style $styleName")
            val existingItem = (0 until mapSize).firstNotNullOfOrNull { index ->
                val candidate = invokeArsclib(map, "get", index) ?: return@firstNotNullOfOrNull null
                candidate.takeIf { (invokeArsclib(it, "getNameId") as? Number)?.toInt() == attrId }
            }
            val item = existingItem ?: invokeArsclib(map, "createNext")
                ?: throw PatchException("Could not add $attrName to embedded MicroG style $styleName")
            invokeArsclib(item, "setNameId", attrId)
            invokeArsclib(item, "setDataType", 1) // TYPE_REFERENCE
            invokeArsclib(item, "setData", colorId)
        }
    }

    listOf("Theme.App", "Theme.App.Login").forEach { styleName ->
        putColor(styleName, "colorSettingsPage", "md_theme_surfaceContainerHigh")
        putColor(styleName, "colorSettingsCard", "md_theme_surfaceContainerLowest")
    }
}

private fun applyEmbeddedMicroGThemeColors(microGPackage: Any, appPackage: String) {
    val lightThemeAvailable = appPackage != "com.google.android.apps.youtube.music"
    fun hostColorId(vararg names: String): Int = names.firstNotNullOfOrNull { name ->
        resourceIds.getOrNull(ResourceType.COLOR, name)?.toInt()
    } ?: throw PatchException("Host Theme color resource is unavailable: ${names.joinToString()}")

    val darkBackground = hostColorId(
        "yt_sys_color_baseline_mobile_dark_default_base_background",
        "yt_black3",
        "yt_ref_color_constants_default_baseline_black_black3",
        "yt_ref_color_constants_default_grey5",
    )
    val lightBackground = if (lightThemeAvailable) hostColorId(
        "yt_sys_color_baseline_mobile_light_default_base_background",
        "yt_white1",
        "yt_ref_color_constants_default_baseline_white_white3",
        "yt_ref_color_constants_default_grey95",
    ) else darkBackground
    val musicForeground = if (!lightThemeAvailable) hostColorId("ytm_color_white") else null

    val specTypePairs = invokeArsclib(microGPackage, "listSpecTypePairs") as? Iterable<*>
        ?: throw PatchException("Could not enumerate embedded MicroG resource types")
    for (specTypePair in specTypePairs) {
        if (specTypePair == null || invokeArsclib(specTypePair, "getTypeName") != "color") continue
        val resources = invokeArsclib(specTypePair, "getResources") as? Iterator<*>
            ?: throw PatchException("Could not enumerate embedded MicroG color resources")

        while (resources.hasNext()) {
            val resource = resources.next() ?: continue
            val name = invokeArsclib(resource, "getName") as? String ?: continue
            if (!name.startsWith("md_theme_")) continue

            val isForeground = name.startsWith("md_theme_on") ||
                name.startsWith("md_theme_outline")
            // Keep error/scrim colors semantic. Morphe changes the palette/background, not warnings.
            val isSemanticColor = name.startsWith("md_theme_error") ||
                name.startsWith("md_theme_onError") || name.startsWith("md_theme_scrim")
            if (isSemanticColor) continue

            val entries = invokeArsclib(resource, "iterator") as? Iterator<*>
                ?: throw PatchException("Could not enumerate embedded MicroG color $name")
            while (entries.hasNext()) {
                val entry = entries.next() ?: continue
                val configuration = invokeArsclib(entry, "getResConfig")?.toString().orEmpty()
                val night = configuration.contains("night", ignoreCase = true)
                // These host resources already exist before resource encoding. The Theme patch
                // rewrites them to its dynamically selected background/text aliases.
                val resourceId = when {
                    isForeground && lightThemeAvailable -> if (night) lightBackground else darkBackground
                    isForeground -> musicForeground!!
                    night -> darkBackground
                    else -> lightBackground
                }
                val value = invokeArsclib(entry, "getResValue")
                    ?: throw PatchException("Embedded MicroG color $name has no resource value")
                invokeArsclib(value, "setDataType", 1) // TYPE_REFERENCE
                invokeArsclib(value, "setData", resourceId)
            }
        }
    }
}

private fun arsclibResourceId(packageBlock: Any, type: String, name: String): Int? {
    val entry = invokeArsclib(packageBlock, "getResource", type, name) ?: return null
    return invokeArsclib(entry, "getResourceId") as? Int
}

/** Avoid ARSCLib failing to re-emit nested generated frames for this Setup Wizard progress animation. */
private fun simplifySudFourColorProgressBar() {
    val source = resourceFile("res/drawable/13l.xml")
    if (!source.isFile) return
    source.writeText(
        """
        <vector xmlns:android="http://schemas.android.com/apk/res/android"
            android:height="24dp"
            android:width="24dp"
            android:viewportWidth="24"
            android:viewportHeight="24">
            <path android:fillColor="#4285F4" android:pathData="M0,0h4v24H0z" />
            <path android:fillColor="#EA4335" android:pathData="M8,0h4v24H8z" />
            <path android:fillColor="#FBBC04" android:pathData="M12,0h4v24H12z" />
            <path android:fillColor="#34A853" android:pathData="M20,0h4v24H20z" />
        </vector>
        """.trimIndent(),
    )
}

private val embeddedGmsCoreResourcePatch = resourcePatch {
    execute {
        val vendor = resolveEmbeddedVendor()
        addMicroGResourcesToHostPackageTable(vendor)
        simplifySudFourColorProgressBar()

        val appPackage = setOrGetFallbackPackageName(MORPHE_YOUTUBE_PACKAGE_NAME)
        // Keep the embedded account provider inside the host APK.
        val accountsAuthority = embeddedAccountsAuthority(appPackage)
        val resolveEmbeddedResource = embeddedManifestResourceResolver(resourceContext, vendor)
        addEmbeddedRuntimeManifest(
            appPackage = appPackage,
            accountsAuthority = accountsAuthority,
            exportAccountsProvider = false,
            vendor = vendor,
            resolveEmbeddedResource = resolveEmbeddedResource,
        )
        resourceXml("AndroidManifest.xml").use { manifest ->
            val root = manifest.root
            listOf(
                    "android.permission.RECEIVE_BOOT_COMPLETED",
                "android.permission.FOREGROUND_SERVICE",
                "android.permission.WAKE_LOCK",
                "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
            ).forEach { perm ->
                if (root.elements("uses-permission").none { it.attribute("android:name") == perm }) {
                    root.appendChild("uses-permission") {
                        setAttribute("android:name", perm)
                    }
                }
            }
        }
    }
}

private fun embeddedManifestResourceResolver(resourceContext: Any, vendor: EmbeddedVendor): (String) -> String {
    val resourceContextClass = resourceContext.javaClass
    val coder = resourceContextClass.getDeclaredField("resourceCoder").apply { isAccessible = true }.get(resourceContext)
    val inputModule = invokeResourceCoder(coder, "inputModule")
        ?: return { value -> value }
    val inputTableBlock = invokeArsclib(inputModule, "getTableBlock")
        ?: return { value -> value }
    val gmsPrefix = vendor.gmsPrefix
    val microGPackage = try {
        findEmbeddedArsclibPackage(inputTableBlock, vendor)
    } catch (_: PatchException) {
        val packages = try {
            invokeArsclib(inputTableBlock, "getPackages") as Iterator<*>
        } catch (_: PatchException) {
            val packageArray = invokeArsclib(inputTableBlock, "getPackageArray")!!
            invokeArsclib(packageArray, "iterator") as Iterator<*>
        }
        var found: Any? = null
        while (packages.hasNext()) {
            val candidate = packages.next() ?: continue
            if ((invokeArsclib(candidate, "getId") as? Number)?.toInt() == 0x80) { found = candidate; break }
        }
        found ?: throw PatchException("Embedded MicroG resource table package $gmsPrefix is missing")
    }

    return resolver@{ value ->
        if (!value.startsWith("@") || value.startsWith("@0x") || value.startsWith("@android:")) return@resolver value
        val ref = value.removePrefix("@")
        val pkgName = if (ref.contains(':')) ref.substringBefore(':') else null
        if (pkgName != null && pkgName != gmsPrefix) return@resolver value
        val rest = if (pkgName != null) ref.substringAfter(':') else ref
        val type = rest.substringBefore('/', "")
        val name = rest.substringAfter('/', "")
        if (type.isEmpty() || name.isEmpty()) return@resolver value
        val entry = invokeArsclib(microGPackage, "getResource", type, name) ?: return@resolver value
        val id = (invokeArsclib(entry, "getResourceId") as? Number)?.toInt() ?: return@resolver value
        "@0x" + Integer.toHexString(id)
    }
}

private fun rewriteEmbeddedMicroGPackageTargets(appPackage: String, vendor: EmbeddedVendor) {
    // With MicroG embedded in this app, package targets for MicroG services and broadcasts
    // must not route to a separate embedded GMS package. Only rewrite calls
    // currently targeting logical MicroG; leave Google auth identity and all other intents alone.
    val gmsPrefixes = buildSet { add(vendor.gmsPrefix); add("${vendor.baseVendor}.android.gms"); BASE_GMS_CORE_VENDOR_IDS.forEach { add("$it.android.gms") } }
    methodCall(
        smali = "Landroid/content/Intent;->setPackage(Ljava/lang/String;)Landroid/content/Intent;",
    ).matchAllMethodIndicesForEach(requireMatches = false) { setPackageIndex ->
        val instruction = getInstruction<FiveRegisterInstruction>(setPackageIndex)
        val packageNameRegister = instruction.registerD

        val matchingSourceIndex = (setPackageIndex - 1 downTo 0).firstOrNull { sourceIndex ->
            val source = getInstruction<Instruction>(sourceIndex)
            if ((source as? OneRegisterInstruction)?.registerA != packageNameRegister) return@firstOrNull false

            val reference = (source as? ReferenceInstruction)?.reference
            when (reference) {
                is FieldReference ->
                    reference.definingClass == "Lorg/microg/gms/common/Constants;" &&
                        reference.name == "GMS_PACKAGE_NAME" &&
                        reference.type == "Ljava/lang/String;"
                is StringReference -> reference.string in gmsPrefixes
                else -> false
            }
        } ?: return@matchAllMethodIndicesForEach

        replaceInstruction(
            matchingSourceIndex,
            "const-string v$packageNameRegister, \"$appPackage\"",
        )
    }
}

private const val MICROG_EXTENSION_PREFERENCES = "app.morphe.extension.shared.settings.preference"
private val microGStringPrefix = "@string"
private val microGArrayPrefix = "@array"

private fun microGString(name: String) = "$microGStringPrefix/$name"

private class MicroGScreenPreference(
    key: String,
    titleKey: String,
    summaryKey: String? = null,
    preferences: Set<BasePreference>,
) : PreferenceScreenPreference(
    key = key,
    titleKey = titleKey,
    summaryKey = summaryKey,
    sorting = PreferenceScreenPreference.Sorting.UNSORTED,
    tag = "PreferenceScreen",
    preferences = preferences,
) {
    override fun serialize(
        parent: XmlElement,
        index: Int,
    ) = super.serialize(parent, index).apply {
        setAttribute("android:title", microGString(titleKey.orEmpty()))
        summaryKey?.let { setAttribute("android:summary", microGString(it)) }
    }
}

private class MicroGSwitchPreference(
    key: String,
    titleKey: String,
    summaryKey: String? = null,
) : BasePreference(
    key = key,
    titleKey = titleKey,
    summaryKey = summaryKey,
    tag = "$MICROG_EXTENSION_PREFERENCES.MicroGSwitchPreference",
) {
    override fun serialize(
        parent: XmlElement,
        index: Int,
    ) = super.serialize(parent, index).apply {
        setAttribute("android:title", microGString(titleKey.orEmpty()))
        summaryKey?.let { setAttribute("android:summary", microGString(it)) }
        setAttribute("android:persistent", "false")
    }
}

private class MicroGListPreference(
    key: String,
    titleKey: String,
    entriesName: String,
    entryValuesName: String,
) : BasePreference(
    key = key,
    titleKey = titleKey,
    summaryKey = null,
    tag = "$MICROG_EXTENSION_PREFERENCES.MicroGListPreference",
) {
    override fun serialize(
        parent: XmlElement,
        index: Int,
    ) = super.serialize(parent, index).apply {
        setAttribute("android:title", microGString(titleKey.orEmpty()))
        setAttribute("android:persistent", "false")
        setAttribute("android:entries", "$microGArrayPrefix/$entriesName")
        setAttribute("android:entryValues", "$microGArrayPrefix/$entryValuesName")
        setAttribute("android:summary", "%s")
    }

    private val entriesName = entriesName
    private val entryValuesName = entryValuesName
}

private class MicroGActionPreference(
    key: String,
    titleKey: String,
    summaryKey: String? = null,
) : BasePreference(
    key = key,
    titleKey = titleKey,
    summaryKey = summaryKey,
    tag = "$MICROG_EXTENSION_PREFERENCES.MicroGActionPreference",
) {
    override fun serialize(
        parent: XmlElement,
        index: Int,
    ) = super.serialize(parent, index).apply {
        setAttribute("android:title", microGString(titleKey.orEmpty()))
        summaryKey?.let { setAttribute("android:summary", microGString(it)) }
        setAttribute("android:persistent", "false")
    }
}

private class MicroGInfoPreference(
    key: String,
    private val titleKeyRes: String? = null,
    private val summaryKeyRes: String? = null,
    private val rawTitle: String? = null,
    private val rawSummary: String? = null,
) : BasePreference(
    key = key,
    titleKey = titleKeyRes,
    summaryKey = summaryKeyRes,
    tag = "$MICROG_EXTENSION_PREFERENCES.MicroGInfoPreference",
) {
    override fun serialize(
        parent: XmlElement,
        index: Int,
    ) = super.serialize(parent, index).apply {
        val title = rawTitle ?: titleKeyRes?.let { microGString(it) }
        if (title != null) setAttribute("android:title", title)
        val summary = rawSummary ?: summaryKeyRes?.let { microGString(it) }
        if (summary != null) setAttribute("android:summary", summary)
        setAttribute("android:persistent", "false")
        setAttribute("android:selectable", "false")
    }
}

private class MicroGProfileImportPreference(
    key: String,
    titleKey: String,
    summaryKey: String? = null,
) : BasePreference(
    key = key,
    titleKey = titleKey,
    summaryKey = summaryKey,
    tag = "$MICROG_EXTENSION_PREFERENCES.MicroGProfileImportPreference",
) {
    override fun serialize(
        parent: XmlElement,
        index: Int,
    ) = super.serialize(parent, index).apply {
        setAttribute("android:title", microGString(titleKey.orEmpty()))
        summaryKey?.let { setAttribute("android:summary", microGString(it)) }
        setAttribute("android:persistent", "false")
    }
}

private class MicroGCustomPreference(
    key: String,
    titleKey: String,
    summaryKey: String? = null,
    tagName: String,
) : BasePreference(key = key, titleKey = titleKey, summaryKey = summaryKey, tag = tagName) {
    override fun serialize(
        parent: XmlElement,
        index: Int,
    ) = super.serialize(parent, index).apply {
        setAttribute("android:title", microGString(titleKey.orEmpty()))
        summaryKey?.let { setAttribute("android:summary", microGString(it)) }
        setAttribute("android:persistent", "false")
    }
}

private class MicroGCategory(
    key: String,
    titleKey: String,
    private val summaryKeyRes: String? = null,
    private val rawSummary: String? = null,
    private val rawTitle: String? = null,
    tag: String = "app.morphe.extension.shared.settings.preference.TitledPreferenceCategory",
) : BasePreference(key = key, titleKey = titleKey, summaryKey = summaryKeyRes, tag = tag) {
    override fun serialize(
        parent: XmlElement,
        index: Int,
    ) = super.serialize(parent, index).apply {
        setAttribute("android:title", rawTitle ?: microGString(titleKey.orEmpty()))
        summaryKeyRes?.let { setAttribute("android:summary", microGString(it)) }
        rawSummary?.let { setAttribute("android:summary", it) }
    }
}

private fun microGAccountsScreen() = MicroGScreenPreference(
    key = "pref_accounts",
    titleKey = "pref_accounts_title",
    summaryKey = "pref_accounts_summary",
    preferences = linkedSetOf(
        MicroGCategory(
            key = "prefcat_current_accounts",
            titleKey = "prefcat_accounts_login_accounts_title",
            tag = "$MICROG_EXTENSION_PREFERENCES.MicroGAccountsCategory",
        ),
        MicroGActionPreference("pref_accounts_add", "auth_add_account"),
        MicroGCategory("prefcat_account_settings", "prefcat_accounts_options_title"),
        MicroGActionPreference("pref_manage_accounts", "pref_accounts_manage_accounts_title", "pref_accounts_manage_accounts_summary"),
        MicroGCategory("prefcat_account_backup", "prefcat_accounts_backup_title"),
        MicroGCustomPreference(
            key = "pref_accounts_export",
            titleKey = "pref_accounts_backup_title",
            summaryKey = "pref_accounts_backup_summary",
            tagName = "$MICROG_EXTENSION_PREFERENCES.MicroGAccountsExportPreference",
        ),
        MicroGCustomPreference(
            key = "pref_accounts_import",
            titleKey = "pref_accounts_restore_title",
            summaryKey = "pref_accounts_restore_summary",
            tagName = "$MICROG_EXTENSION_PREFERENCES.MicroGAccountsImportPreference",
        ),
        MicroGCategory("prefcat_youtube_activity", "prefcat_youtube_activity"),
        MicroGActionPreference("pref_manage_history", "pref_manage_all_history"),
        MicroGActionPreference("pref_your_data", "pref_data_in_youtube"),
        MicroGCategory("prefcat_accounts_info", "prefcat_details", rawTitle = "Info"),
        MicroGInfoPreference("pref_accounts_login_accounts_summary", summaryKeyRes = "pref_accounts_login_accounts_summary"),
    ),
)

private fun microGCheckinScreen() = MicroGScreenPreference(
    key = "pref_checkin",
    titleKey = "service_name_checkin",
    preferences = linkedSetOf(
        MicroGCategory("prefcat_device_profile", "pref_device_registration_device_profile_category"),
        MicroGListPreference(
            key = "pref_device_profile",
            titleKey = "pref_device_registration_select_profile_title",
            entriesName = "gcm_network_config_names",
            entryValuesName = "gcm_network_config_values",
        ),
        MicroGProfileImportPreference(
            key = "pref_device_profile_import",
            titleKey = "pref_device_registration_import_custom_profile_title",
            summaryKey = "pref_device_registration_import_custom_profile_summary",
        ),
        MicroGCategory("prefcat_device_registration_status", "prefcat_details"),
        MicroGInfoPreference("pref_device_serial", "pref_device_registration_serial_title"),
        MicroGInfoPreference("pref_device_registration_android_id", "pref_device_registration_android_id"),
        MicroGInfoPreference("pref_device_registration_status", "pref_info_status"),
        MicroGCategory("prefcat_checkin_info", "prefcat_details", rawTitle = "Info"),
        MicroGInfoPreference("pref_checkin_info_text", summaryKeyRes = "pref_checkin_enable_summary"),
    ),
)

private fun microGGcmScreen() = MicroGScreenPreference(
    key = "pref_gcm",
    titleKey = "service_name_mcs",
    preferences = linkedSetOf(
        MicroGCategory("prefcat_push_status", "prefcat_details"),
        MicroGInfoPreference("pref_push_status", "pref_info_status"),
        MicroGCategory("prefcat_networks", "prefcat_push_networks_title"),
        MicroGListPreference("gcm_network_wifi", "network_type_wifi", "gcm_network_config_names", "gcm_network_config_values"),
        MicroGListPreference("gcm_network_mobile", "network_type_mobile", "gcm_network_config_names", "gcm_network_config_values"),
        MicroGListPreference("gcm_network_roaming", "network_type_roaming", "gcm_network_config_names", "gcm_network_config_values"),
        MicroGListPreference("gcm_network_other", "network_type_other", "gcm_network_config_names", "gcm_network_config_values"),
        MicroGCategory("prefcat_gcm_info", "prefcat_details", rawTitle = "Info"),
        MicroGInfoPreference(
            "pref_gcm_info_text",
            rawSummary = "Cloud Messaging is a push notification provider used by apps like YouTube. To use it, device registration must be enabled.",
        ),
    ),
)

private fun microGPrivacyScreen() = MicroGScreenPreference(
    key = "pref_privacy",
    titleKey = "pref_privacy_title",
    summaryKey = "pref_privacy_summary",
    preferences = linkedSetOf(
        MicroGCategory("prefcat_applications", "prefcat_applications"),
        MicroGSwitchPreference("auth_manager_trust_google", "pref_auth_trust_google_title", "pref_auth_trust_google_summary"),
        MicroGSwitchPreference("auth_manager_visible", "pref_auth_visible_title", "pref_auth_visible_summary"),
        MicroGCategory("prefcat_authentication", "prefcat_authentication"),
        MicroGSwitchPreference("auth_include_android_id", "pref_auth_include_android_id_title", "pref_auth_include_android_id_summary"),
        MicroGSwitchPreference("auth_strip_device_name", "pref_auth_strip_device_name_title", "pref_auth_strip_device_name_summary"),
    ),
)

/** Move embedded MicroG preferences into Morphe Advanced screen. */
private fun relocateEmbeddedMicroGPreferencesToMicroGCategory() {
    val keysToMove = listOf("microg_settings")
    val screen = PreferenceScreen.MISC
    val preferencesToMove: List<BasePreference> = screen.preferences.filter { it.key in keysToMove }
    screen.preferences.removeAll(preferencesToMove.toSet())

    val microGSettings = PreferenceScreenPreference(
        key = "microg_settings",
        titleKey = "microg_settings_title",
        summaryKey = "microg_settings_summary",
        sorting = PreferenceScreenPreference.Sorting.UNSORTED,
        tag = "PreferenceScreen",
        preferences = linkedSetOf(
            microGAccountsScreen(),
            microGCheckinScreen(),
            microGGcmScreen(),
            microGPrivacyScreen(),
        ),
    )
    PreferenceScreen.MISC.addPreferences(microGSettings)
}

private fun trimEmbeddedAccountsMoreOptions() {
    // Newer MicroG versions no longer expose this callback; otherwise remove only Game/Passkey additions.
    val accountsFragment = mutableClassDefBy("Lorg/microg/gms/ui/AccountsFragment;")
    val onCreateOptionsMenu = accountsFragment.methods.firstOrNull { method ->
        method.name == "onCreateOptionsMenu" &&
            method.parameterTypes == listOf("Landroid/view/Menu;", "Landroid/view/MenuInflater;")
    } ?: return
    val instructions = onCreateOptionsMenu.implementation?.instructions.orEmpty().toList()
    if (instructions.isEmpty()) return

    val removableMenuTitles = setOf("menu_game_managed", "pref_passkey_manager_title")
    val removableIndices = instructions.indices.filter { index ->
        val reference = (instructions[index] as? ReferenceInstruction)?.reference
        val isMenuAdd = reference is MethodReference &&
            reference.definingClass == "Landroid/view/Menu;" && reference.name == "add"
        val isRemovableMenuTitle = reference is FieldReference && reference.name in removableMenuTitles
        isMenuAdd || isRemovableMenuTitle
    }.flatMap { index ->
        buildList {
            add(index)
            if (instructions.getOrNull(index + 1)?.opcode == Opcode.MOVE_RESULT_OBJECT) add(index + 1)
        }
    }

    removableIndices.distinct().sortedDescending().forEach { index -> onCreateOptionsMenu.removeInstruction(index) }
}

/** Start CheckinService's foreground notification immediately, without optional MicroG notification resources. */
private fun fixEmbeddedCheckinForegroundService() {
    val checkinService = mutableClassDefBy("Lorg/microg/gms/checkin/CheckinService;")

    checkinService.addMethod(
        name = "onCreate",
        accessFlags = listOf(AccessFlags.PUBLIC),
        parameters = emptyList(),
        smali = """
            invoke-super {p0}, Landroid/app/IntentService;->onCreate()V
            sget v0, Landroid/os/Build${'$'}VERSION;->SDK_INT:I
            const/16 v1, 0x1a
            if-lt v0, v1, :cond_return

            const-string v0, "foreground-service"
            const-string v1, "Foreground"
            const/4 v2, 0x5
            new-instance v3, Landroid/app/NotificationChannel;
            invoke-direct {v3, v0, v1, v2}, Landroid/app/NotificationChannel;-><init>(Ljava/lang/String;Ljava/lang/CharSequence;I)V

            const-string v1, "notification"
            invoke-virtual {p0, v1}, Landroid/content/Context;->getSystemService(Ljava/lang/String;)Ljava/lang/Object;
            move-result-object v1
            check-cast v1, Landroid/app/NotificationManager;
            invoke-virtual {v1, v3}, Landroid/app/NotificationManager;->createNotificationChannel(Landroid/app/NotificationChannel;)V

            new-instance v3, Landroid/app/Notification${'$'}Builder;
            invoke-direct {v3, p0, v0}, Landroid/app/Notification${'$'}Builder;-><init>(Landroid/content/Context;Ljava/lang/String;)V
            const-string v1, "Google device registration"
            invoke-virtual {v3, v1}, Landroid/app/Notification${'$'}Builder;->setContentTitle(Ljava/lang/CharSequence;)Landroid/app/Notification${'$'}Builder;
            move-result-object v3
            invoke-virtual {v3, v1}, Landroid/app/Notification${'$'}Builder;->setContentText(Ljava/lang/CharSequence;)Landroid/app/Notification${'$'}Builder;
            move-result-object v3
            sget v1, Landroid/R${'$'}drawable;->ic_dialog_info:I
            invoke-virtual {v3, v1}, Landroid/app/Notification${'$'}Builder;->setSmallIcon(I)Landroid/app/Notification${'$'}Builder;
            move-result-object v3
            invoke-virtual {v3}, Landroid/app/Notification${'$'}Builder;->build()Landroid/app/Notification;
            move-result-object v1
            const/4 v4, 0x1
            invoke-virtual {p0, v4, v1}, Landroid/app/Service;->startForeground(ILandroid/app/Notification;)V

            :cond_return
            return-void
        """,
    )

    val onHandleIntent = checkinService.methods.first { method ->
        method.name == "onHandleIntent" && method.parameterTypes == listOf("Landroid/content/Intent;")
    }
    val instructions = onHandleIntent.implementation?.instructions.orEmpty()
    val completeForegroundIndex = instructions.indexOfFirst { instruction ->
        instruction is ReferenceInstruction &&
            (instruction.reference as? MethodReference)?.let { reference ->
                reference.definingClass == "Lorg/microg/gms/common/ForegroundServiceContext;" &&
                    reference.name == "completeForegroundService"
            } == true
    }
    if (completeForegroundIndex >= 0) onHandleIntent.removeInstruction(completeForegroundIndex)
}

private fun enableEmbeddedCloudMessaging() {
    // In standalone MicroG this controls two-step verification messages. Embedded GmsCore
    // must not leave cloud-messaging registration and delivery gated on an unset preference.
    val authPrefs = mutableClassDefBy("Lorg/microg/gms/auth/AuthPrefs;")
    val shouldReceiveTwoStepVerification = authPrefs.methods.firstOrNull { method ->
        method.name == "shouldReceiveTwoStepVerification" &&
            method.parameterTypes == listOf("Landroid/content/Context;") &&
            method.returnType == "Z"
    } ?: throw PatchException("MicroG AuthPrefs.shouldReceiveTwoStepVerification was not found")
    shouldReceiveTwoStepVerification.returnEarly(true)

    val gcmPrefs = mutableClassDefBy("Lorg/microg/gms/gcm/GcmPrefs;")
    val isEnabled = gcmPrefs.methods.firstOrNull { method ->
        method.name == "isEnabled" && method.parameters.isEmpty() && method.returnType == "Z"
    } ?: throw PatchException("MicroG GcmPrefs.isEnabled was not found")
    isEnabled.returnEarly(true)

    gcmPrefs.methods.filter { method ->
        method.name == "isEnabledFor" && method.returnType == "Z"
    }.forEach { it.returnEarly(true) }

    val checkinPrefs = mutableClassDefBy("Lorg/microg/gms/checkin/CheckinPreferences;")
    val checkinEnabled = checkinPrefs.methods.firstOrNull { method ->
        method.name == "isEnabled" && method.parameterTypes == listOf("Landroid/content/Context;") && method.returnType == "Z"
    } ?: throw PatchException("MicroG CheckinPreferences.isEnabled was not found")
    checkinEnabled.returnEarly(true)

    patchEmbeddedPushStatus()
}

private fun patchEmbeddedPushStatus() {
    val mcs = mutableClassDefBy("Lorg/microg/gms/gcm/McsService;")

    val login = mcs.methods.firstOrNull { it.name == "handleLoginResponse" && it.parameterTypes.size == 1 }
        ?: throw PatchException("MicroG McsService.handleLoginResponse was not found")
    val loginImpl = login.implementation ?: throw PatchException("MicroG McsService.handleLoginResponse has no implementation")
    val notifyIdx = loginImpl.instructions.indexOfFirst {
        it is com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction &&
            (it.reference as? com.android.tools.smali.dexlib2.iface.reference.MethodReference)?.name == "notifyGcmConnected"
    }
    if (notifyIdx < 0) throw PatchException("MicroG McsService.notifyGcmConnected call not found")
    login.addInstruction(notifyIdx, "invoke-static { p0 }, Lapp/morphe/extension/shared/settings/preference/MicroGPushStatus;->markConnected(Landroid/content/Context;)V")

    val heartbeat = mcs.methods.firstOrNull { it.name == "handleHeartbeatAck" && it.parameterTypes.size == 1 }
        ?: throw PatchException("MicroG McsService.handleHeartbeatAck was not found")
    val heartbeatImpl = heartbeat.implementation ?: throw PatchException("MicroG McsService.handleHeartbeatAck has no implementation")
    val heartbeatRet = heartbeatImpl.instructions.indexOfLast { it.opcode.name == "return-void" }
    if (heartbeatRet < 0) throw PatchException("MicroG McsService.handleHeartbeatAck return not found")
    heartbeat.addInstruction(heartbeatRet, "invoke-static { p0 }, Lapp/morphe/extension/shared/settings/preference/MicroGPushStatus;->markHeartbeat(Landroid/content/Context;)V")

    val onDestroy = mcs.methods.firstOrNull { it.name == "onDestroy" && it.parameterTypes.isEmpty() }
        ?: throw PatchException("MicroG McsService.onDestroy was not found")
    val onDestroyImpl = onDestroy.implementation ?: throw PatchException("MicroG McsService.onDestroy has no implementation")
    val closeAllIdx = onDestroyImpl.instructions.indexOfFirst {
        it is com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction &&
            (it.reference as? com.android.tools.smali.dexlib2.iface.reference.MethodReference)?.let { r ->
                r.definingClass == "Lorg/microg/gms/gcm/McsService;" && r.name == "closeAll"
            } == true
    }
    if (closeAllIdx < 0) throw PatchException("MicroG McsService.closeAll call not found in onDestroy")
    onDestroy.addInstruction(closeAllIdx, "invoke-static { p0 }, Lapp/morphe/extension/shared/settings/preference/MicroGPushStatus;->markDisconnected(Landroid/content/Context;)V")
}


private const val GOOGLE_HELP_TYPE = "Lcom/google/android/gms/googlehelp/GoogleHelp;"
private const val ERROR_REPORT_TYPE = "Lcom/google/android/gms/feedback/ErrorReport;"
private const val FAMILY_HELP_DATA_TYPE = "Lcom/google/android/gms/family/v2/model/HelpData;"
private const val FAMILY_DELETE_FRAGMENT_TYPE =
    "Lcom/google/android/gms/family/v2/manage/fragment/FamilyDeleteFragment;"
private const val SHADED_SAFE_PARCELABLE_CREATOR_TYPE =
    "Lorg/microg/gms/embedded/shaded/com/google/android/gms/common/internal/safeparcel/SafeParcelableCreatorAndWriter;"
private const val PARCELABLE_CREATOR_TYPE = $$"Landroid/os/Parcelable$Creator;"

private data class EmbeddedGoogleHelpField(val tag: Int, val type: String)

/**
 * Read the SafeParcelable field tags from the bundled MicroG [GoogleHelp] model.
 *
 * The embedded model is dropped by the patcher when the host app ships its own class with the same
 * name, so read its field annotations from the relocated DEX written by [embeddedMicroGDexStreams].
 */
private fun readEmbeddedGoogleHelpFields(): Map<String, EmbeddedGoogleHelpField> {
    val relocatedDirectory = fileWorkspace.resolve("embedded-microg-relocated-dex")
    if (!relocatedDirectory.isDirectory) return emptyMap()
    val dexFiles = relocatedDirectory.listFiles { file ->
        file.isFile && file.name.matches(Regex("classes[0-9]+\\.dex"))
    }?.sortedBy { file ->
        file.name.removePrefix("classes").removeSuffix(".dex").toIntOrNull() ?: Int.MAX_VALUE
    } ?: return emptyMap()

    val fields = mutableMapOf<String, EmbeddedGoogleHelpField>()
    for (dexFile in dexFiles) {
        val parsed = dexFile.inputStream().buffered().use { input ->
            DexBackedDexFile.fromInputStream(Opcodes.getDefault(), input)
        }
        val googleHelp = parsed.classes.firstOrNull { it.type == GOOGLE_HELP_TYPE } ?: continue
        for (field in googleHelp.fields) {
            val tag = field.annotations
                .firstOrNull { it.type.endsWith("/SafeParcelable\$Field;") }
                ?.elements
                ?.firstOrNull { it.name == "value" }
                ?.value
                ?.let { it as? IntEncodedValue }
                ?.value
                ?: continue
            fields[field.name] = EmbeddedGoogleHelpField(tag, field.type)
        }
        if (fields.isNotEmpty()) break
    }
    return fields
}

/**
 * Resolve MicroG [GoogleHelp] field names to the host app's obfuscated field names.
 *
 * When both the host app and embedded MicroG declare `com.google.android.gms.googlehelp.GoogleHelp`,
 * the patcher keeps the host class. Match fields by their SafeParcelable tags parsed from the host
 * `writeToParcel` implementation instead of assuming stable obfuscated field names.
 */
private fun resolveEmbeddedGoogleHelpFieldRewrites(): Map<String, FieldReference> {
    val googleHelp = classDefByOrNull(GOOGLE_HELP_TYPE) ?: return emptyMap()
    // The embedded model survived the merge when its descriptive fields are still present.
    if (googleHelp.fields.any { it.name == "appContext" || it.name == "errorReport" }) return emptyMap()

    val writeToParcel = googleHelp.methods.firstOrNull { method ->
        method.name == "writeToParcel" &&
            method.returnType == "V" &&
            method.parameterTypes == listOf("Landroid/os/Parcel;", "I")
    } ?: return emptyMap()
    val instructions = writeToParcel.implementation?.instructions?.toList() ?: return emptyMap()

    val tagToStockField = mutableMapOf<Int, FieldReference>()
    instructions.forEachIndexed { index, instruction ->
        val reference = (instruction as? ReferenceInstruction)?.reference as? FieldReference
            ?: return@forEachIndexed
        if (reference.definingClass != GOOGLE_HELP_TYPE) return@forEachIndexed
        val tag = (index - 1 downTo maxOf(0, index - 6)).firstNotNullOfOrNull { candidateIndex ->
            val candidate = instructions[candidateIndex]
            when (candidate.opcode) {
                Opcode.CONST_4, Opcode.CONST_16, Opcode.CONST, Opcode.CONST_HIGH16 -> when (candidate) {
                    is NarrowLiteralInstruction -> candidate.narrowLiteral
                    is WideLiteralInstruction -> candidate.wideLiteral.toInt()
                    else -> null
                }
                else -> null
            }
        } ?: return@forEachIndexed
        tagToStockField[tag] = reference
    }
    if (tagToStockField.isEmpty()) return emptyMap()

    val microFields = readEmbeddedGoogleHelpFields().toMutableMap()
    // Fallback tags for the bundled MicroG model if its relocated DEX cannot be inspected.
    if ("appContext" !in microFields) {
        microFields["appContext"] = EmbeddedGoogleHelpField(2, "Ljava/lang/String;")
    }
    if ("uri" !in microFields) {
        microFields["uri"] = EmbeddedGoogleHelpField(15, "Landroid/net/Uri;")
    }
    if ("errorReport" !in microFields) {
        microFields["errorReport"] = EmbeddedGoogleHelpField(23, ERROR_REPORT_TYPE)
    }

    return microFields.mapNotNull { (microName, microField) ->
        val stockField = tagToStockField[microField.tag] ?: return@mapNotNull null
        // Some host fields use obfuscated types, so only rewrite fields whose type matches.
        if (stockField.type != microField.type) return@mapNotNull null
        microName to ImmutableFieldReference(GOOGLE_HELP_TYPE, stockField.name, stockField.type)
    }.toMap()
}

/**
 * The host [GoogleHelp] has no no-arg constructor. Rewrite MicroG's family help flow to use the
 * host `GoogleHelp(String appContext)` constructor while keeping the loaded appContext register.
 */
private fun rewriteEmbeddedGoogleHelpNoArgConstructor() {
    val googleHelp = classDefByOrNull(GOOGLE_HELP_TYPE) ?: return
    if (googleHelp.methods.any { it.name == "<init>" && it.parameterTypes.isEmpty() }) return
    if (googleHelp.methods.none { method ->
            method.name == "<init>" &&
                method.returnType == "V" &&
                method.parameterTypes == listOf("Ljava/lang/String;")
        }
    ) return
    if (classDefByOrNull(FAMILY_DELETE_FRAGMENT_TYPE) == null) return

    val familyDelete = mutableClassDefBy(FAMILY_DELETE_FRAGMENT_TYPE)
    val showHelpPage = familyDelete.methods.firstOrNull { method ->
        method.name == "showHelpPage" && method.parameterTypes == listOf(FAMILY_HELP_DATA_TYPE)
    } ?: return
    val implementation = showHelpPage.implementation as? MutableMethodImplementation ?: return
    val instructions = implementation.instructions
    val stringConstructor = ImmutableMethodReference(
        GOOGLE_HELP_TYPE,
        "<init>",
        listOf("Ljava/lang/String;"),
        "V",
    )
    for (index in 0 until instructions.size - 2) {
        val newInstance = instructions[index]
        val newType = (newInstance as? ReferenceInstruction)?.reference as? TypeReference
        if (newInstance.opcode != Opcode.NEW_INSTANCE || newType?.type != GOOGLE_HELP_TYPE) continue
        val ctorCall = instructions[index + 1]
        val ctorRef = (ctorCall as? ReferenceInstruction)?.reference as? MethodReference
        if (ctorCall.opcode != Opcode.INVOKE_DIRECT || ctorRef?.definingClass != GOOGLE_HELP_TYPE ||
            ctorRef.name != "<init>" || ctorRef.parameterTypes.isNotEmpty()
        ) continue
        val appContextLoad = instructions[index + 2]
        val appContextRef = (appContextLoad as? ReferenceInstruction)?.reference as? FieldReference
        if (appContextLoad.opcode != Opcode.IGET_OBJECT ||
            appContextRef?.definingClass != FAMILY_HELP_DATA_TYPE ||
            appContextRef.name != "appContext"
        ) continue
        val googleHelpRegister = (newInstance as? OneRegisterInstruction)?.registerA ?: continue
        val appContextInstruction = appContextLoad as? TwoRegisterInstruction ?: continue
        if (googleHelpRegister > 15 || appContextInstruction.registerA > 15) continue
        implementation.replaceInstruction(
            index + 1,
            BuilderInstruction22c(
                Opcode.IGET_OBJECT,
                appContextInstruction.registerA,
                appContextInstruction.registerB,
                ImmutableFieldReference(
                    FAMILY_HELP_DATA_TYPE,
                    "appContext",
                    "Ljava/lang/String;",
                ),
            ),
        )
        implementation.replaceInstruction(
            index + 2,
            BuilderInstruction35c(
                Opcode.INVOKE_DIRECT,
                2,
                googleHelpRegister,
                appContextInstruction.registerA,
                0,
                0,
                0,
                stringConstructor,
            ),
        )
        return
    }
}

private fun rewriteEmbeddedGoogleHelpRedirect() {
    val launcher = mutableClassDefBy("Lorg/microg/gms/googlehelp/ui/GoogleHelpRedirectActivity\$onCreate\$1;")
    val invokeSuspend = launcher.methods.firstOrNull { method ->
        method.name == "invokeSuspend" && method.parameterTypes == listOf("Ljava/lang/Object;")
    } ?: return
    val implementation = invokeSuspend.implementation as? MutableMethodImplementation ?: return
    val instructions = implementation.instructions
    val startIndex = instructions.indexOfFirst { instruction ->
        val reference = (instruction as? ReferenceInstruction)?.reference as? MethodReference
        reference != null &&
            reference.definingClass == "Landroid/content/Context;" &&
            reference.name == "startActivity" &&
            reference.parameterTypes == listOf("Landroid/content/Intent;") &&
            reference.returnType == "V"
    }
    if (startIndex < 0) return
    val original = instructions[startIndex] as? FiveRegisterInstruction ?: return
    if (original.registerCount != 2) return
    implementation.replaceInstruction(
        startIndex,
        BuilderInstruction35c(
            Opcode.INVOKE_STATIC,
            2,
            original.registerC,
            original.registerD,
            0,
            0,
            0,
            ImmutableMethodReference(
                "Lapp/morphe/extension/shared/settings/preference/MicroGSettingsBridge;",
                "openHelpIntent",
                listOf("Ljava/lang/Object;", "Ljava/lang/Object;"),
                "V",
            ),
        ),
    )
}

private fun rewriteEmbeddedGoogleHelpReferences() {
    val rewrites = resolveEmbeddedGoogleHelpFieldRewrites()
    if (rewrites.isEmpty()) return

    rewriteEmbeddedGoogleHelpNoArgConstructor()

    val usedStockFields = mutableSetOf<String>()
    fieldAccess(definingClass = GOOGLE_HELP_TYPE).matchAllMethodIndicesForEach(requireMatches = false) { index ->
        val instruction = getInstruction<Instruction>(index)
        val reference = (instruction as? ReferenceInstruction)?.reference as? FieldReference
            ?: return@matchAllMethodIndicesForEach
        if (reference.definingClass != GOOGLE_HELP_TYPE) return@matchAllMethodIndicesForEach
        val stockField = rewrites[reference.name] ?: return@matchAllMethodIndicesForEach
        if (reference.name == stockField.name && reference.type == stockField.type) {
            return@matchAllMethodIndicesForEach
        }
        val newReference = ImmutableFieldReference(GOOGLE_HELP_TYPE, stockField.name, stockField.type)
        val replacement = when (instruction) {
            is TwoRegisterInstruction -> BuilderInstruction22c(
                instruction.opcode,
                instruction.registerA,
                instruction.registerB,
                newReference,
            )
            is OneRegisterInstruction -> BuilderInstruction21c(
                instruction.opcode,
                instruction.registerA,
                newReference,
            )
            else -> throw PatchException("Unsupported GoogleHelp field instruction ${instruction.opcode}")
        }
        replaceInstruction(index, replacement)
        usedStockFields += stockField.name
    }

    if (usedStockFields.isEmpty()) return
    val mutableGoogleHelp = mutableClassDefBy(GOOGLE_HELP_TYPE)
    val hiddenFlags = AccessFlags.PRIVATE.value or AccessFlags.PROTECTED.value
    mutableGoogleHelp.fields.forEach { field ->
        if (field.name in usedStockFields) {
            field.setAccessFlags((field.accessFlags and hiddenFlags.inv()) or AccessFlags.PUBLIC.value)
        }
    }
}

/**
 * The host app's [ErrorReport] replaces the embedded MicroG model but keeps the standard
 * `CREATOR` field type. Rewrite binder stub references from the shaded SafeParcelable creator type
 * to the host creator type.
 */
private fun rewriteEmbeddedErrorReportCreatorReference() {
    val errorReport = classDefByOrNull(ERROR_REPORT_TYPE) ?: return
    if (errorReport.fields.none { it.name == "CREATOR" && it.type == PARCELABLE_CREATOR_TYPE }) return
    val stockCreator = ImmutableFieldReference(ERROR_REPORT_TYPE, "CREATOR", PARCELABLE_CREATOR_TYPE)
    var rewritten = false
    fieldAccess(
        definingClass = ERROR_REPORT_TYPE,
        name = "CREATOR",
        type = SHADED_SAFE_PARCELABLE_CREATOR_TYPE,
    ).matchAllMethodIndicesForEach(requireMatches = false) { index ->
        val instruction = getInstruction<Instruction>(index)
        val replacement = when (instruction) {
            is TwoRegisterInstruction -> BuilderInstruction22c(
                instruction.opcode,
                instruction.registerA,
                instruction.registerB,
                stockCreator,
            )
            is OneRegisterInstruction -> BuilderInstruction21c(
                instruction.opcode,
                instruction.registerA,
                stockCreator,
            )
            else -> throw PatchException(
                "Unsupported ErrorReport.CREATOR field instruction ${instruction.opcode}",
            )
        }
        replaceInstruction(index, replacement)
        rewritten = true
    }
    if (!rewritten) return
    val mutableErrorReport = mutableClassDefBy(ERROR_REPORT_TYPE)
    val hiddenFlags = AccessFlags.PRIVATE.value or AccessFlags.PROTECTED.value
    mutableErrorReport.fields.forEach { field ->
        if (field.name == "CREATOR" && field.type == PARCELABLE_CREATOR_TYPE) {
            field.setAccessFlags((field.accessFlags and hiddenFlags.inv()) or AccessFlags.PUBLIC.value)
        }
    }
}

@Suppress("unused")
val embeddedGmsCorePatch = bytecodePatch(
    name = "Embedded GmsCore",
    description = "Embeds MicroG sign-in and push services in patched YouTube.",
    default = true
) {
    availability { installer, _ ->
        when (installer) {
            InstallerType.MOUNT -> PatchAvailability.UNAVAILABLE
            InstallerType.STANDARD, InstallerType.SHIZUKU -> PatchAvailability.REQUIRED
        }
    }

    dependsOn(
        microGSupportPatch,
        sharedExtensionPatch,
        embeddedGmsCoreResourcePatch,
    )

    // Add the MicroG implementation classes from the bundled runtime APK to YouTube's DEX.
    extendWithAll { embeddedMicroGDexStreams() }

    compatibleWith(COMPATIBILITY_YOUTUBE)

    execute {
        val appPackage = setOrGetFallbackPackageName(MORPHE_YOUTUBE_PACKAGE_NAME)
        val vendor = resolveEmbeddedVendor()
        val gmsPrefix = vendor.gmsPrefix
        val microgBasePackageName = vendor.vendor

        // MicroG's Activities do not inherit the host's attached theme context. Wrap each
        // embedded UI entry point before AppCompat reads its resources or applies its theme.
        listOf(
            "org.microg.gms.auth.login.AssistantActivity",
            "org.microg.gms.accountsettings.ui.MainActivity",
            "org.microg.gms.accountsettings.ui.LoaderActivity",
            "org.microg.gms.ui.AskPushPermission",
            "org.microg.gms.ui.GoogleMoreFragment\$AsActivity",
            "org.microg.gms.auth.AskPermissionActivity",
            "org.microg.gms.auth.AskPackageOverrideActivity",
            "org.microg.gms.auth.signin.AuthSignInActivity",
            "org.microg.gms.auth.signin.AssistedSignInActivity",
            "org.microg.gms.auth.consent.ConsentSignInActivity",
            "org.microg.gms.accountaction.AccountActionActivity",
        ).forEach { className ->
            val activity = classDefByOrNull("L${className.replace('.', '/')};")
                ?.let(::mutableClassDefBy) ?: return@forEach
            if (activity.methods.any { it.name == "attachBaseContext" }) return@forEach
            activity.addMethod(
                name = "attachBaseContext",
                accessFlags = listOf(AccessFlags.PROTECTED),
                parameters = listOf("Landroid/content/Context;"),
                smali = """
                    invoke-static { p1 }, Lapp/morphe/extension/shared/theme/EmbeddedMicroGTheme;->wrapContext(Landroid/content/Context;)Landroid/content/Context;
                    move-result-object p1
                    invoke-super { p0, p1 }, ${activity.superclass}->attachBaseContext(Landroid/content/Context;)V
                    return-void
                """.trimIndent(),
            )
        }

        rewriteEmbeddedGoogleHelpReferences()
        rewriteEmbeddedGoogleHelpRedirect()
        rewriteEmbeddedErrorReportCreatorReference()

        // Preserve the exact crash for diagnostics instead of losing it with the embedded :ui process.
        EmbeddedMicroGLoginOnCreateFingerprint.method.addInstruction(
            0,
            "invoke-static { p0 }, Lapp/morphe/extension/shared/patches/CrashLogPatch;->setUncaughtExceptionHandler(Landroid/app/Activity;)V",
        )

        // Apply Morphe's window/WebView colors on every LoginActivity path. Account creation
        // started with an OAuth token bypasses init(), so only styling from init() misses this
        // path and leaves the base login screen black.
        val loginActivityClass = mutableClassDefBy("Lorg/microg/gms/auth/login/LoginActivity;")
        val loginOnCreate = loginActivityClass.methods.firstOrNull { method ->
            method.name == "onCreate" && method.parameterTypes == listOf("Landroid/os/Bundle;")
        } ?: throw PatchException("MicroG LoginActivity.onCreate was not found")
        val loginOnCreateImpl = loginOnCreate.implementation
            ?: throw PatchException("MicroG LoginActivity.onCreate has no implementation")
        val loginOnCreateReturns = loginOnCreateImpl.instructions.mapIndexedNotNull { index, instruction ->
            index.takeIf { instruction.opcode.name == "return-void" }
        }.asReversed()
        if (loginOnCreateReturns.isEmpty()) {
            throw PatchException("MicroG LoginActivity.onCreate return was not found")
        }
        loginOnCreateReturns.forEach { index ->
            loginOnCreate.addInstruction(
                index,
                "invoke-static { p0 }, Lapp/morphe/extension/shared/settings/preference/MicroGSettingsBridge;->prepareLoginLoadingUi(Ljava/lang/Object;)V",
            )
        }

        val loginInit = loginActivityClass.methods.firstOrNull { method ->
            method.name == "init" && method.parameters.isEmpty()
        } ?: throw PatchException("MicroG LoginActivity.init was not found")
        val loginInitImpl = loginInit.implementation
            ?: throw PatchException("MicroG LoginActivity.init has no implementation")
        val loginInitReturn = loginInitImpl.instructions.indexOfLast { it.opcode.name == "return-void" }
        if (loginInitReturn < 0) throw PatchException("MicroG LoginActivity.init return was not found")
        loginInit.addInstruction(
            loginInitReturn,
            "invoke-static { p0 }, Lapp/morphe/extension/shared/settings/preference/MicroGSettingsBridge;->prepareLoginLoadingUiAndCheckNetwork(Ljava/lang/Object;)V",
        )

        val loadLoginPage = loginActivityClass.methods.firstOrNull { method ->
            method.name == "loadLoginPage" && method.parameters.isEmpty()
        } ?: throw PatchException("MicroG LoginActivity.loadLoginPage was not found")
        val loadLoginPageImpl = loadLoginPage.implementation
            ?: throw PatchException("MicroG LoginActivity.loadLoginPage has no implementation")
        val loadLoginPageReturnIndex = loadLoginPageImpl.instructions.indexOfLast { it.opcode.name == "return-void" }
        if (loadLoginPageReturnIndex < 0) {
            throw PatchException("MicroG LoginActivity.loadLoginPage return was not found")
        }
        loadLoginPage.addInstruction(
            loadLoginPageReturnIndex,
            "invoke-static { p0 }, Lapp/morphe/extension/shared/settings/preference/MicroGSettingsBridge;->showLoginWebView(Ljava/lang/Object;)V",
        )

        // Keep the Morphe login theme when MicroG re-applies the system theme on config changes.
        val loginConfigurationChanged = loginActivityClass.methods.firstOrNull { method ->
            method.name == "onConfigurationChanged" && method.parameterTypes == listOf("Landroid/content/res/Configuration;")
        } ?: throw PatchException("MicroG LoginActivity.onConfigurationChanged was not found")
        val loginConfigurationChangedImpl = loginConfigurationChanged.implementation
            ?: throw PatchException("MicroG LoginActivity.onConfigurationChanged has no implementation")
        val loginConfigurationChangedReturn = loginConfigurationChangedImpl.instructions.indexOfLast { it.opcode.name == "return-void" }
        if (loginConfigurationChangedReturn < 0) {
            throw PatchException("MicroG LoginActivity.onConfigurationChanged return was not found")
        }
        loginConfigurationChanged.addInstruction(
            loginConfigurationChangedReturn,
            "invoke-static { p0 }, Lapp/morphe/extension/shared/settings/preference/MicroGSettingsBridge;->prepareLoginLoadingUi(Ljava/lang/Object;)V",
        )

        // Android 17's WebView provider rejects the themed MicroG Activity context here.
        // Create the login WebView with the host application context, as for account settings.
        val loginWebViewClass = mutableClassDefBy("Lorg/microg/gms/auth/login/LoginActivity;")
        val loginCreateWebView = loginWebViewClass.methods.firstOrNull { method ->
            method.name == "createWebView" &&
                method.parameterTypes == listOf("Landroid/content/Context;") &&
                method.returnType == "Landroid/webkit/WebView;"
        } ?: throw PatchException("MicroG LoginActivity.createWebView was not found")
        val loginCreateWebViewImpl = loginCreateWebView.implementation
            ?: throw PatchException("MicroG LoginActivity.createWebView has no implementation")
        val loginWebViewConstructorIndex = loginCreateWebViewImpl.instructions.indexOfFirst { instruction ->
            val reference = (instruction as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)
                ?.reference as? com.android.tools.smali.dexlib2.iface.reference.MethodReference
            reference?.definingClass == "Landroid/webkit/WebView;" &&
                reference.name == "<init>" &&
                reference.parameterTypes == listOf("Landroid/content/Context;")
        }
        if (loginWebViewConstructorIndex < 0) {
            throw PatchException("MicroG login WebView constructor was not found")
        }
        val loginWebViewConstructor = loginCreateWebViewImpl.instructions[loginWebViewConstructorIndex]
        val (loginWebViewRegister, loginWebViewContextRegister) = when (loginWebViewConstructor) {
            is com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction ->
                loginWebViewConstructor.registerC to loginWebViewConstructor.registerD
            is com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction ->
                loginWebViewConstructor.startRegister to loginWebViewConstructor.startRegister + 1
            else -> throw PatchException("Unsupported MicroG login WebView constructor format")
        }
        val loginWebViewAllocationIndex = (loginWebViewConstructorIndex - 1 downTo 0).firstOrNull { index ->
            val instruction = loginCreateWebViewImpl.instructions[index]
            instruction.opcode.name == "new-instance" &&
                instruction is com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction &&
                instruction.registerA == loginWebViewRegister &&
                instruction is com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction &&
                (instruction.reference as? com.android.tools.smali.dexlib2.iface.reference.TypeReference)?.type ==
                    "Landroid/webkit/WebView;"
        } ?: throw PatchException("MicroG login WebView allocation was not found")
        loginCreateWebView.replaceInstruction(loginWebViewAllocationIndex, "nop")
        loginCreateWebView.replaceInstruction(
            loginWebViewConstructorIndex,
            "invoke-static { v$loginWebViewContextRegister }, Lapp/morphe/extension/shared/settings/preference/MicroGSettingsBridge;->createEmbeddedMicroGWebView(Landroid/content/Context;)Landroid/webkit/WebView;",
        )
        loginCreateWebView.addInstruction(
            loginWebViewConstructorIndex + 1,
            "move-result-object v$loginWebViewRegister",
        )

        // Remove toolbar and apply insets for the embedded account settings web activity.
        val accountSettingsMain = mutableClassDefBy("Lorg/microg/gms/accountsettings/ui/MainActivity;")
        val accountSettingsOnCreate = accountSettingsMain.methods.firstOrNull { method ->
            method.name == "onCreate" && method.parameterTypes == listOf("Landroid/os/Bundle;")
        } ?: throw PatchException("MicroG account settings MainActivity.onCreate was not found")
        val accountSettingsOnCreateImpl = accountSettingsOnCreate.implementation
            ?: throw PatchException("MicroG account settings MainActivity.onCreate has no implementation")
        val webViewConstructorIndex = accountSettingsOnCreateImpl.instructions.indexOfFirst { instruction ->
            val reference = (instruction as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)
                ?.reference as? com.android.tools.smali.dexlib2.iface.reference.MethodReference
            reference?.definingClass == "Landroid/webkit/WebView;" &&
                reference.name == "<init>" &&
                reference.parameterTypes == listOf("Landroid/content/Context;")
        }
        if (webViewConstructorIndex < 0) {
            throw PatchException("MicroG account settings WebView constructor was not found")
        }
        val webViewConstructor = accountSettingsOnCreateImpl.instructions[webViewConstructorIndex]
        val (webViewRegister, webViewContextRegister) = when (webViewConstructor) {
            is com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction ->
                webViewConstructor.registerC to webViewConstructor.registerD
            is com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction ->
                webViewConstructor.startRegister to webViewConstructor.startRegister + 1
            else -> throw PatchException("Unsupported MicroG account WebView constructor format")
        }
        val webViewAllocationIndex = (webViewConstructorIndex - 1 downTo 0).firstOrNull { index ->
            val instruction = accountSettingsOnCreateImpl.instructions[index]
            instruction.opcode.name == "new-instance" &&
                instruction is com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction &&
                instruction.registerA == webViewRegister &&
                instruction is com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction &&
                (instruction.reference as? com.android.tools.smali.dexlib2.iface.reference.TypeReference)?.type ==
                    "Landroid/webkit/WebView;"
        } ?: throw PatchException("MicroG account WebView allocation was not found")
        accountSettingsOnCreate.replaceInstruction(webViewAllocationIndex, "nop")
        accountSettingsOnCreate.replaceInstruction(
            webViewConstructorIndex,
            "invoke-static { v$webViewContextRegister }, Lapp/morphe/extension/shared/settings/preference/MicroGSettingsBridge;->createEmbeddedMicroGWebView(Landroid/content/Context;)Landroid/webkit/WebView;",
        )
        accountSettingsOnCreate.addInstruction(
            webViewConstructorIndex + 1,
            "move-result-object v$webViewRegister",
        )
        val toolbarHides = mutableListOf<Pair<Int, Int>>()
        accountSettingsOnCreateImpl.instructions.forEachIndexed { i, insn ->
            if (insn is com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction &&
                insn is com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
            ) {
                val ref = insn.reference as? com.android.tools.smali.dexlib2.iface.reference.MethodReference ?: return@forEachIndexed
                if (ref.name == "setNavigationOnClickListener" && ref.definingClass.endsWith("/Toolbar;")) {
                    toolbarHides += i to insn.registerC
                }
            }
        }
        toolbarHides.asReversed().forEach { (index, reg) ->
            accountSettingsOnCreate.addInstruction(
                index + 1,
                "invoke-static { v$reg }, Lapp/morphe/extension/shared/settings/preference/MicroGSettingsBridge;->hideView(Ljava/lang/Object;)V",
            )
        }
        val refreshedImpl = accountSettingsOnCreate.implementation
            ?: throw PatchException("MicroG account settings MainActivity.onCreate has no implementation")
        val accountSettingsReturnIndex = refreshedImpl.instructions.indexOfFirst { it.opcode.name == "return-void" }
        if (accountSettingsReturnIndex < 0) {
            throw PatchException("MicroG account settings MainActivity.onCreate return was not found")
        }
        accountSettingsOnCreate.addInstruction(
            accountSettingsReturnIndex,
            "invoke-static { p0 }, Lapp/morphe/extension/shared/settings/preference/MicroGSettingsBridge;->fixAccountSettingsActivity(Ljava/lang/Object;)V",
        )

        rewriteEmbeddedMicroGPackageTargets(appPackage, vendor)
        relocateEmbeddedMicroGPreferencesToMicroGCategory()
        writeMicroGAddOnPreferences(PreferenceScreen.MISC.preferences)
        trimEmbeddedAccountsMoreOptions()
        fixEmbeddedCheckinForegroundService()
        enableEmbeddedCloudMessaging()

        EmbeddedMicroGCloseWebFingerprint.method.addInstruction(
            0,
            "invoke-static { p1 }, Lapp/morphe/extension/shared/EmbeddedMicroGAccountVisibility;->logCloseWebSource(Z)V",
        )
        EmbeddedMicroGRetrieveRtTokenStartFingerprint.method.addInstruction(
            0,
            "invoke-static { p1 }, Lapp/morphe/extension/shared/EmbeddedMicroGAccountVisibility;->logRetrieveRtTokenStarted(Ljava/lang/String;)V",
        )
        EmbeddedMicroGRetrieveRtTokenExceptionFingerprint.method.addInstruction(
            0,
            "invoke-static { p1 }, Lapp/morphe/extension/shared/EmbeddedMicroGAccountVisibility;->logRetrieveRtTokenFailure(Ljava/lang/Throwable;)V",
        )
        EmbeddedMicroGRetrieveGmsTokenStartFingerprint.method.addInstruction(
            0,
            "invoke-static { }, Lapp/morphe/extension/shared/EmbeddedMicroGAccountVisibility;->logRetrieveGmsTokenStarted()V",
        )
        EmbeddedMicroGRetrieveGmsTokenExceptionFingerprint.method.addInstruction(
            0,
            "invoke-static { p1 }, Lapp/morphe/extension/shared/EmbeddedMicroGAccountVisibility;->logRetrieveGmsTokenFailure(Ljava/lang/Throwable;)V",
        )
        EmbeddedMicroGSaveAccountStartFingerprint.method.addInstruction(
            0,
            "invoke-static { }, Lapp/morphe/extension/shared/EmbeddedMicroGAccountVisibility;->logSaveAccountCalled()V",
        )


        // Redirect explicit package-scoped GMS intents in embedded MicroG DEX to the host.
        repairEmbeddedAccounts(appPackage, microgBasePackageName)

        // Redirect explicit package-scoped GMS intents to the host package that contains the runtime.
        val gmsCorePackage = gmsPrefix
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

        // Rewrite remaining embedded/extension vendor strings to this app's resolved vendor.
        val needles = (BASE_GMS_CORE_VENDOR_IDS + setOf(vendor.baseVendor, vendor.vendor)).distinct()
        for (needle in needles) {
            string(needle, StringComparisonType.CONTAINS).matchAllMethodIndicesForEach(requireMatches = false) { index ->
                val instr = getInstruction<com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction>(index)
                val ref = (getInstruction<com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction>(index).reference as com.android.tools.smali.dexlib2.iface.reference.StringReference).string
                // Keep the original action so the official "Spoof video streams" patch can fingerprint it.
                if (ref == PO_TOKEN_SERVICE_ACTION) return@matchAllMethodIndicesForEach
                val newValue = rewriteGmsCoreVendorOccurrences(ref, vendor.vendor)
                if (newValue != ref) {
                    replaceInstruction(
                        index,
                        BuilderInstruction21c(
                            Opcode.CONST_STRING,
                            instr.registerA,
                            ImmutableStringReference(newValue),
                        )
                    )
                }
            }
        }



        // MicroG filters hidden accounts before returning the account list. Restore
        // YouTube-only visibility immediately before that query executes.
        val accountProvider = mutableClassDefBy("Lorg/microg/gms/auth/AccountContentProvider;")
        val accountQuery = accountProvider.methods.firstOrNull {
            it.name == "call" && it.parameterTypes == listOf(
                "Ljava/lang/String;",
                "Ljava/lang/String;",
                "Landroid/os/Bundle;",
            )
        } ?: throw PatchException("MicroG AccountContentProvider.call(String, String, Bundle) was not found")

        // PackageUtils validates the Binder caller and then applies Morphe's Google package
        // spoof. Account visibility is keyed by the installed package, so correct the validated
        // result only for the local host call, before AccountManager uses it for visibility.
        val mutableAccountQuery = accountProvider.methods.first {
            it.name == "call" && it.parameterTypes == listOf(
                "Ljava/lang/String;",
                "Ljava/lang/String;",
                "Landroid/os/Bundle;",
            )
        }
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
            "Lapp/morphe/extension/shared/EmbeddedMicroGAccountVisibility;",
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
        accountQuery.addInstruction(
            0,
            "invoke-static/range { p0 .. p2 }, Lapp/morphe/extension/shared/EmbeddedMicroGAccountVisibility;->beforeAccountQuery(Landroid/content/ContentProvider;Ljava/lang/String;Ljava/lang/String;)V"
        )

        // YouTube can enumerate accounts directly through Android AccountManager, bypassing
        // AccountContentProvider. Repair visibility after MicroG has actually created the
        // account, when the Application.onCreate startup pass has already happened.
        val loginActivity = mutableClassDefBy("Lorg/microg/gms/auth/login/LoginActivity;")
        val retrieveGmsToken = loginActivity.methods.firstOrNull {
            it.name == "retrieveGmsToken" && it.parameterTypes == listOf("Landroid/accounts/Account;")
        } ?: throw PatchException("MicroG LoginActivity.retrieveGmsToken(Account) was not found")
        retrieveGmsToken.addInstruction(
            0,
            "invoke-static/range { p0 .. p1 }, Lapp/morphe/extension/shared/EmbeddedMicroGAccountVisibility;->onMicroGAccountReady(Landroid/content/Context;Landroid/accounts/Account;)V"
        )

    }
}
