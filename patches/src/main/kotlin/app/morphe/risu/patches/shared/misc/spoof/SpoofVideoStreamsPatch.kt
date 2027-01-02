/*
 * Copyright 2026 Morphe.
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.morphe.risu.patches.shared.misc.spoof

import app.morphe.risu.patches.shared.misc.settings.preference.ListPreference
import app.morphe.risu.patches.shared.misc.settings.preference.noTitleUnsortedPreferenceCategory
import app.morphe.risu.patches.shared.misc.settings.writeAddOnPreferences

/**
 * Key of the official Morphe "Spoof video streams" preference screen.
 */
internal const val SPOOF_VIDEO_STREAMS_SCREEN_KEY = "morphe_spoof_video_streams_screen"

/**
 * Main switch in the official screen. Used as a best-effort insertion anchor.
 */
private const val SPOOF_VIDEO_STREAMS_MAIN_SWITCH_KEY = "morphe_spoof_video_streams"

private const val MICROG_STREAM_SPOOFING_KEY = "morphe_microg_stream_spoofing"

private const val MICROG_STREAM_SPOOFING_TAG =
    "app.morphe.extension.shared.settings.preference.MicroGStreamSpoofingPreference"

/**
 * Adds only the MicroG stream-spoofing preference to the official Spoof video streams screen.
 *
 * The rest of that screen and all video-stream hooks are owned by the official Morphe patch.
 * Official "MicroG support" normally adds this preference, but this fork replaces that patch;
 * the add-on preference merger is therefore used to put it back into the official screen.
 */
internal fun addMicroGStreamSpoofingPreferenceToSpoofScreen() {
    if (gmsCoreStreamSpoofingPreferences.none { it.key == MICROG_STREAM_SPOOFING_KEY }) {
        gmsCoreStreamSpoofingPreferences.add(
            ListPreference(
                key = MICROG_STREAM_SPOOFING_KEY,
                tag = MICROG_STREAM_SPOOFING_TAG,
            )
        )
    }

    writeAddOnPreferences(
        screenKey = SPOOF_VIDEO_STREAMS_SCREEN_KEY,
        afterKey = SPOOF_VIDEO_STREAMS_MAIN_SWITCH_KEY,
        preferences = listOf(
            noTitleUnsortedPreferenceCategory(gmsCoreStreamSpoofingPreferences)
        ),
    )
}
