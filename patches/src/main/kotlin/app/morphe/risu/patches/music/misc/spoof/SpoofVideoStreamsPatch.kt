/*
 * Copyright 2026 Morphe.
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.morphe.risu.patches.music.misc.spoof

import app.morphe.patcher.patch.patch
import app.morphe.risu.patches.all.misc.resources.addAppResources
import app.morphe.risu.patches.all.misc.resources.addResourcesPatch
import app.morphe.risu.patches.all.misc.resources.localesYouTube
import app.morphe.risu.patches.all.misc.resources.setAddResourceLocale
import app.morphe.risu.patches.music.shared.Constants.COMPATIBILITY_YOUTUBE_MUSIC
import app.morphe.risu.patches.shared.misc.spoof.addMicroGStreamSpoofingPreferenceToSpoofScreen

/**
 * Hidden compatibility bridge for the official YouTube Music "Spoof video streams" patch.
 *
 * It contributes only the MicroG stream-spoofing preference. All other SVS settings and hooks
 * remain owned by the official Morphe patch.
 */
val spoofVideoStreamsPatch = patch(
    description = "Adds MicroG stream spoofing settings to the official Spoof video streams screen."
) {
    compatibleWith(COMPATIBILITY_YOUTUBE_MUSIC)

    dependsOn(addResourcesPatch)

    execute {
        setAddResourceLocale(localesYouTube)
        addAppResources("shared-youtube")
        addAppResources("music")

        addMicroGStreamSpoofingPreferenceToSpoofScreen()
    }
}
