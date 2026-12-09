/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.patches.youtube.misc.gms

import app.morphe.patcher.StringComparisonType
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.replaceStrings
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.string
import app.morphe.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE
import java.util.function.Supplier

private const val OLD_NAMESPACE = "app.revanced"
private const val NEW_NAMESPACE = "app.rixhu"

private val microGDexResources =
    listOf("microg-embedded/classes.mpe") + (2..20).map { "microg-embedded/classes$it.mpe" }

/**
 * Experimental partial embedded MicroG prototype.
 *
 * This verifies MicroG DEX merging and namespace renaming. It does not yet merge MicroG resources,
 * layouts, drawables, native libraries, or AndroidManifest components, and must not be used as a
 * complete replacement for a separate MicroG installation.
 */
@Suppress("unused")
val microGEmbedPatch = patch(
    name = "Embedded MicroG (DEX namespace prototype)",
    description = "Experimental partial patch: merge app.rixhu MicroG DEX and rename app.revanced " +
            "references. Resources, layouts, drawables, manifest components, and native libraries " +
            "are not embedded yet; separate MicroG is still required.",
    default = false,
) {
    dependsOn(gmsCoreSupportPatch, sharedExtensionPatch)

    compatibleWith(COMPATIBILITY_YOUTUBE)

    execute {
        replaceStrings(listOf(string(OLD_NAMESPACE, StringComparisonType.CONTAINS))) { _, _, value ->
            value.replace(OLD_NAMESPACE, NEW_NAMESPACE)
        }

        resourceXml("AndroidManifest.xml").use { manifest ->
            manifest.elements().forEach { element ->
                element.attributeNames.forEach attribute@{ name ->
                    val value = element.attribute(name) ?: return@attribute
                    val replaced = value.replace(OLD_NAMESPACE, NEW_NAMESPACE)
                    if (replaced != value) element.setAttribute(name, replaced)
                }
            }
        }
    }

    extendWithAll {
        microGDexResources.map { resourceName ->
            Supplier {
                requireNotNull(
                    object {}.javaClass.classLoader?.getResourceAsStream(resourceName)
                ) { "Embedded MicroG resource not found: $resourceName" }
            }
        }
    }
}
