/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches/pull/5145
 * https://github.com/MorpheApp/morphe-patches/pull/3899
 *
 * Original hard forked code:
 * https://github.com/ReVanced/revanced-patches/commit/724e6d61b2ecd868c1a9a37d465a688e83a74799
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.patches.music.misc.gms

import app.morphe.patches.music.misc.extension.sharedExtensionPatch
import app.morphe.patches.music.misc.fileprovider.fileProviderPatch
import app.morphe.patches.music.misc.gms.Constants.MORPHE_MUSIC_PACKAGE_NAME
import app.morphe.patches.music.misc.gms.Constants.MUSIC_PACKAGE_NAME
import app.morphe.patches.music.misc.gms.Constants.MUSIC_PACKAGE_SIGNATURE
import app.morphe.patches.music.misc.playservice.is_9_34_or_greater
import app.morphe.patches.music.misc.playservice.is_9_40_or_greater
import app.morphe.patches.music.misc.playservice.is_9_45_or_greater
import app.morphe.patches.music.misc.playservice.versionCheckPatch
import app.morphe.patches.music.misc.settings.PreferenceScreen
import app.morphe.patches.music.misc.settings.settingsPatch
import app.morphe.patches.music.misc.spoof.spoofVideoStreamsPatch
import app.morphe.patches.music.shared.Constants.COMPATIBILITY_YOUTUBE_MUSIC
import app.morphe.patches.music.shared.MusicActivityOnCreateFingerprint
import app.morphe.patches.shared.PrimeMethodFingerprint
import app.morphe.patches.shared.misc.gms.gmsCoreSupportPatch

internal const val GMS_CORE_VENDOR_GROUP_ID = "app.music"

private const val MUSIC_GMS_CORE_VENDOR_GROUP_ID = "app.music"

val gmsCoreSupportPatch = gmsCoreSupportPatch(
    fromPackageName = MUSIC_PACKAGE_NAME,
    toPackageNameDefault = MORPHE_MUSIC_PACKAGE_NAME,
    spoofedPackageSignature = MUSIC_PACKAGE_SIGNATURE,
    primeMethodFingerprint = PrimeMethodFingerprint,
    mainActivityOnCreateFingerprint = MusicActivityOnCreateFingerprint,
    extensionPatch = sharedExtensionPatch,
    gmsCoreSupportResourcePatchFactory = ::gmsCoreSupportResourcePatch,
    useLegacyGnpFingerprint = { !is_9_45_or_greater },
    // 9.34 - 9.39 have no GNP API key code.
    patchGnpApiKeyHeaders = { !is_9_34_or_greater || is_9_40_or_greater },
    gmsCoreVendorGroupId = MUSIC_GMS_CORE_VENDOR_GROUP_ID,
    executeBlock = {
        allowCastingToAudioOnlyDevices()
        hidePlayServicesCastRoutes()
        sendQueueMovesToReceiver()
        skipQueueRestorationWhileCasting()
        searchDeviceFilesWithMediaProvider()
    },
) {
    dependsOn(
        spoofVideoStreamsPatch,
        versionCheckPatch,
    )

    compatibleWith(COMPATIBILITY_YOUTUBE_MUSIC)
}

private fun gmsCoreSupportResourcePatch() =
    app.morphe.patches.shared.misc.gms.gmsCoreSupportResourcePatch(
        fromPackageName = MUSIC_PACKAGE_NAME,
        toPackageNameDefault = MORPHE_MUSIC_PACKAGE_NAME,
        spoofedPackageSignature = MUSIC_PACKAGE_SIGNATURE,
        screen = PreferenceScreen.MISC,
        linkHandlingScreen = PreferenceScreen.PRIVACY,
        gmsCoreVendorGroupId = MUSIC_GMS_CORE_VENDOR_GROUP_ID,
        block = {
            dependsOn(
                settingsPatch,
                fileProviderPatch(
                    MUSIC_PACKAGE_NAME,
                    MORPHE_MUSIC_PACKAGE_NAME
                )
            )
        }
    )
