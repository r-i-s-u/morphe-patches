/*
 * Copyright 2026 Morphe.
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.morphe.risu.patches.youtube.misc.spoof

import app.morphe.patcher.patch.patch
import app.morphe.risu.patches.all.misc.resources.addAppResources
import app.morphe.risu.patches.all.misc.resources.addResourcesPatch
import app.morphe.risu.patches.all.misc.resources.localesYouTube
import app.morphe.risu.patches.all.misc.resources.setAddResourceLocale
import app.morphe.risu.patches.shared.misc.spoof.addMicroGStreamSpoofingPreferenceToSpoofScreen
import app.morphe.risu.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE

/**
 * Hidden compatibility bridge for the official YouTube "Spoof video streams" patch.
 *
 * It intentionally has no patch name, so the manager does not show a second selectable
 * "Spoof video streams" patch. The fork's MicroG support patch depends on it and it contributes
 * only the MicroG stream-spoofing preference to the official screen.
 */
val spoofVideoStreamsPatch = patch(
    description = "Adds MicroG stream spoofing settings to the official Spoof video streams screen."
) {
    compatibleWith(COMPATIBILITY_YOUTUBE)

    dependsOn(addResourcesPatch)

    execute {
        setAddResourceLocale(localesYouTube)
        addAppResources("shared-youtube")
        addAppResources("youtube")

        addMicroGStreamSpoofingPreferenceToSpoofScreen()
    }
}
