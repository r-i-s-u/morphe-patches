/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches/pull/2618
 * https://github.com/MorpheApp/morphe-patches/pull/7017
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.morphe.risu.patches.music.misc.spoof

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.addPatchInterface
import app.morphe.risu.patches.music.misc.extension.sharedExtensionPatch
import app.morphe.risu.patches.music.misc.request.mediaRequestPatch
import app.morphe.risu.patches.music.video.information.musicVideoInformationPatch
import app.morphe.risu.patches.music.video.information.musicVideoTimeHook
import app.morphe.risu.patches.shared.misc.mediasession.addSetPlaybackStateHook
import app.morphe.risu.patches.shared.misc.mediasession.mediaSessionHookPatch
import app.morphe.risu.patches.shared.misc.request.hookMediaRequest
import app.morphe.risu.patches.shared.misc.request.hookMediaResponseChunk
import app.morphe.risu.patches.shared.misc.spoof.ReloadPlayerResponseFingerprint
import app.morphe.risu.patches.shared.misc.spoof.hookTokenReceived
import app.morphe.risu.patches.shared.misc.spoof.matchReturnPoToken
import app.morphe.risu.patches.shared.misc.spoof.gmsCoreStreamSpoofingPatch
import app.morphe.risu.patches.shared.misc.spoof.spoofLogger

private const val EXTENSION_CLASS = "Lapp/morphe/extension/music/patches/ReloadSongWithoutTokenPatch;"
private const val EXTENSION_REJECTED_TOKEN_CLASS = "Lapp/morphe/extension/music/patches/DetectRejectedTokenPatch;"
private const val EXTENSION_SONG_PLAYER_INTERFACE =
    $$"Lapp/morphe/extension/music/patches/ReloadSongWithoutTokenPatch$SongPlayer;"

/**
 * A song only uses the token the app has when the song starts. If there was none yet, the song is loaded again
 * when the token arrives. Not needed for YouTube, which asks again until it has a token.
 */
private val reloadSongWithoutTokenPatch = bytecodePatch(
    description = "reloadSongWithoutTokenPatch"
) {
    dependsOn(sharedExtensionPatch, musicVideoInformationPatch)

    execute {
        val returnMatch = matchReturnPoToken()
        if (returnMatch == null) {
            spoofLogger.warning(
                "ReturnPoTokenFingerprint did not match; skipping song reload hooks."
            )
            return@execute
        }
        val tokenClass = classDefBy(returnMatch.method.returnType)
        val tokenBytesField = tokenClass.fields.singleOrNull { it.type == "[B" }
        if (tokenBytesField == null) {
            spoofLogger.warning(
                "PoToken class has no byte[] field; skipping song reload hooks."
            )
            return@execute
        }

        hookTokenReceived("$EXTENSION_CLASS->onTokenReceived([B)V")

        SongPlayerConstructorFingerprint.let {
            val songTokenField = classDefBy(it.method.parameterTypes.first().toString()).fields.single { field ->
                field.type == tokenClass.type
            }

            it.method.addInstructionsWithLabels(
                it.instructionMatches.first().index + 1,
                """
                    iget-object v0, p1, $songTokenField
                    if-eqz v0, :no_token
                    iget-object v0, v0, $tokenBytesField
                    goto :started
                    :no_token
                    const/4 v0, 0x0
                    :started
                    invoke-static { p0, v0 }, $EXTENSION_CLASS->onSongStarted($EXTENSION_SONG_PLAYER_INTERFACE[B)V
                """
            )
        }

        SongPlayerCloseFingerprint.method.addInstructions(
            0,
            "invoke-static { p0 }, $EXTENSION_CLASS->onSongClosed($EXTENSION_SONG_PLAYER_INTERFACE)V"
        )

        val reloadMethod = ReloadPlayerResponseFingerprint.method
        val reloadParameterType = reloadMethod.parameterTypes.first().toString()
        val defaultReloadField = classDefBy(reloadParameterType).staticFields.single { field ->
            field.type == reloadParameterType
        }

        ReloadPlayerResponseFingerprint.classDef.addPatchInterface(
            EXTENSION_SONG_PLAYER_INTERFACE,
            "patch_reloadSong",
            """
                sget-object v0, $defaultReloadField
                invoke-virtual { p0, v0 }, $reloadMethod
                return-void
            """
        )

        musicVideoTimeHook(EXTENSION_CLASS, "onVideoTimeChanged")
    }
}

/**
 * YouTube Music shows no error if the token is rejected, and keeps loading. The media responses tell
 * if no more of the song is sent. The YouTube app has an error for this, which the shared patch uses.
 */
private val detectRejectedTokenPatch = bytecodePatch(
    description = "detectRejectedTokenPatch"
) {
    dependsOn(
        sharedExtensionPatch,
        mediaRequestPatch,
        mediaSessionHookPatch,
        musicVideoInformationPatch
    )

    execute {
        hookMediaRequest("$EXTENSION_REJECTED_TOKEN_CLASS->onMediaRequest")
        hookMediaResponseChunk("$EXTENSION_REJECTED_TOKEN_CLASS->onMediaResponseChunk")
        addSetPlaybackStateHook(
            "$EXTENSION_REJECTED_TOKEN_CLASS->onSetPlaybackState(Landroid/media/session/PlaybackState;)V"
        )
    }
}

internal val gmsCoreStreamSpoofingPatch = gmsCoreStreamSpoofingPatch(
    block = {
        // No add-on settings patch dependency: the official Morphe settings patch owns the UI,
        // while MicroG support writes this preference to morphe_addon_prefs.xml.
        dependsOn(
            sharedExtensionPatch,
            reloadSongWithoutTokenPatch,
            detectRejectedTokenPatch
        )
    }
)
