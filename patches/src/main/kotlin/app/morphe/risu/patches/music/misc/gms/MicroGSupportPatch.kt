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

package app.morphe.risu.patches.music.misc.gms

import app.morphe.risu.patches.all.misc.resources.addAppResources
import app.morphe.risu.patches.all.misc.resources.localesYouTube
import app.morphe.risu.patches.all.misc.resources.setAddResourceLocale
import app.morphe.risu.patches.music.misc.extension.sharedExtensionPatch
import app.morphe.risu.patches.music.misc.fileprovider.fileProviderPatch
import app.morphe.risu.patches.music.misc.gms.Constants.MORPHE_MUSIC_PACKAGE_NAME
import app.morphe.risu.patches.music.misc.gms.Constants.MUSIC_PACKAGE_NAME
import app.morphe.risu.patches.music.misc.gms.Constants.MUSIC_PACKAGE_SIGNATURE
import app.morphe.risu.patches.music.misc.playservice.is_9_34_or_greater
import app.morphe.risu.patches.music.misc.playservice.is_9_40_or_greater
import app.morphe.risu.patches.music.misc.playservice.is_9_45_or_greater
import app.morphe.risu.patches.music.misc.playservice.versionCheckPatch
import app.morphe.risu.patches.music.misc.settings.PreferenceScreen
import app.morphe.risu.patches.music.misc.spoof.gmsCoreStreamSpoofingPatch
import app.morphe.risu.patches.music.misc.spoof.spoofVideoStreamsPatch
import app.morphe.risu.patches.music.shared.Constants.COMPATIBILITY_YOUTUBE_MUSIC
import app.morphe.risu.patches.music.shared.MusicActivityOnCreateFingerprint
import app.morphe.risu.patches.shared.PrimeMethodFingerprint
import app.morphe.risu.patches.shared.misc.gms.microGSupportPatch

private const val MUSIC_GMS_CORE_VENDOR_GROUP_ID = "app.music"

val microGSupportPatch = microGSupportPatch(
    fromPackageName = MUSIC_PACKAGE_NAME,
    toPackageNameDefault = MORPHE_MUSIC_PACKAGE_NAME,
    spoofedPackageSignature = MUSIC_PACKAGE_SIGNATURE,
    gmsCoreVendorGroupId = MUSIC_GMS_CORE_VENDOR_GROUP_ID,
    primeMethodFingerprint = PrimeMethodFingerprint,
    mainActivityOnCreateFingerprint = MusicActivityOnCreateFingerprint,
    extensionPatch = sharedExtensionPatch,
    microGSupportResourcePatchFactory = ::microGSupportResourcePatch,
    useLegacyGnpFingerprint = { !is_9_45_or_greater },
    // 9.34 - 9.39 have no GNP API key code.
    patchGnpApiKeyHeaders = { !is_9_34_or_greater || is_9_40_or_greater },
    executeBlock = {
        allowCastingToAudioOnlyDevices()
        hidePlayServicesCastRoutes()
        sendQueueMovesToReceiver()
        skipQueueRestorationWhileCasting()
        searchDeviceFilesWithMediaProvider()
    },
) {
    dependsOn(
        gmsCoreStreamSpoofingPatch,
        spoofVideoStreamsPatch,
        versionCheckPatch,
    )

    compatibleWith(COMPATIBILITY_YOUTUBE_MUSIC)
}

private fun microGSupportResourcePatch() =
    app.morphe.risu.patches.shared.misc.gms.microGSupportResourcePatch(
        fromPackageName = MUSIC_PACKAGE_NAME,
        toPackageNameDefault = MORPHE_MUSIC_PACKAGE_NAME,
        spoofedPackageSignature = MUSIC_PACKAGE_SIGNATURE,
        screen = PreferenceScreen.MISC,
        linkHandlingScreen = PreferenceScreen.PRIVACY,
        gmsCoreVendorGroupId = MUSIC_GMS_CORE_VENDOR_GROUP_ID,
        executeBlock = {
            setAddResourceLocale(localesYouTube)
            addAppResources("shared-youtube")
            addAppResources("music")
        },
        block = {
            dependsOn(
                fileProviderPatch(
                    MUSIC_PACKAGE_NAME,
                    MORPHE_MUSIC_PACKAGE_NAME
                )
            )
        }
    )
