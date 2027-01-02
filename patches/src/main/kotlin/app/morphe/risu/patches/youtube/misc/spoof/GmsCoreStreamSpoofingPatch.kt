/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches/pull/2618
 * https://github.com/MorpheApp/morphe-patches/pull/7017
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.morphe.risu.patches.youtube.misc.spoof

import app.morphe.risu.patches.shared.misc.spoof.gmsCoreStreamSpoofingPatch
import app.morphe.risu.patches.youtube.misc.extension.sharedExtensionPatch

internal val gmsCoreStreamSpoofingPatch = gmsCoreStreamSpoofingPatch(
    block = {
        // The preference resources are registered by MicroG support's resource patch and merged
        // through morphe_addon_prefs.xml. This bytecode patch only needs the shared extension.
        dependsOn(
            sharedExtensionPatch,
        )
    }
)
