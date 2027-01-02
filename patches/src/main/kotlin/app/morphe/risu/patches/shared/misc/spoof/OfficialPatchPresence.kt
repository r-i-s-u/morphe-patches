/*
 * Copyright 2026 Morphe.
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.morphe.risu.patches.shared.misc.spoof

import java.lang.reflect.Modifier
import java.util.logging.Logger

/**
 * Detects patches from the official Morphe bundle in the same patcher run.
 *
 * The manager combines every selected bundle into one patcher. The fork's MicroG support can run
 * together with the official "Spoof video streams" patch, which already executes the official
 * MicroG/media helper patches. Those helpers must not be duplicated by this add-on in that case.
 *
 * Reflection is used because the add-on is compiled against the patch DSL only, while the active
 * patch set lives in the patcher's internal context.
 */
internal object OfficialPatchPresence {
    private val logger = Logger.getLogger(OfficialPatchPresence::class.java.name)

    private val MICROG_SOURCE_TOKENS = listOf(
        "misc.spoof.MicroGStreamSpoofingPatch",
        "misc.spoof.MicroGStreamSpoofingPatchKt",
    )

    private val MEDIA_REQUEST_SOURCE_TOKENS = listOf(
        "misc.request.MediaRequestPatch",
        "misc.request.MediaRequestPatchKt",
    )

    private val MUSIC_VIDEO_INFORMATION_SOURCE_TOKENS = listOf(
        "music.video.information.VideoInformationPatch",
        "music.video.information.VideoInformationPatchKt",
    )

    /**
     * @return True when an official `Spoof video streams` patch is present in the current run.
     *   Its dependencies include the official MicroG stream spoofing and media request patches.
     */
    fun isOfficialSpoofVideoStreamsPresent(): Boolean = inspect().spoofVideoStreams

    /**
     * @return True when the official MicroG token patch or an official SVS that depends on it is present.
     */
    fun isOfficialMicroGStreamSpoofingPresent(): Boolean =
        inspect().spoofVideoStreams || inspect().microGStreamSpoofing

    /**
     * @return True when the official media request patch or an official SVS that depends on it is present.
     */
    fun isOfficialMediaRequestPatchPresent(): Boolean =
        inspect().spoofVideoStreams || inspect().mediaRequestPatch

    /** @return True when the official Music video-information patch is in the same run. */
    fun isOfficialMusicVideoInformationPresent(): Boolean =
        inspect().musicVideoInformation

    private data class Presence(
        val spoofVideoStreams: Boolean = false,
        val microGStreamSpoofing: Boolean = false,
        val mediaRequestPatch: Boolean = false,
        val musicVideoInformation: Boolean = false,
    )

    private fun inspect(): Presence = runCatching {
        val context = currentContext() ?: return Presence()
        val contextClass = context.javaClass

        val patches = sequence {
            listOf("executablePatches", "allPatches").forEach { fieldName ->
                val value = runCatching {
                    contextClass.getDeclaredField(fieldName).apply { isAccessible = true }.get(context)
                }.getOrNull() as? Set<*>

                value?.forEach { patch -> patch?.let { yield(it) } }
            }
        }

        var spoofVideoStreams = false
        var microGStreamSpoofing = false
        var mediaRequestPatch = false
        var musicVideoInformation = false

        patches.forEach { patch ->
            val sourceClassName = patchSourceClassName(patch).orEmpty()
            if (!sourceClassName.startsWith("app.morphe.patches.")) return@forEach

            val name = runCatching {
                patch.javaClass.getMethod("getName").invoke(patch) as? String
            }.getOrNull()

            if (name == "Spoof video streams") spoofVideoStreams = true
            if (MICROG_SOURCE_TOKENS.any(sourceClassName::contains)) microGStreamSpoofing = true
            if (MEDIA_REQUEST_SOURCE_TOKENS.any(sourceClassName::contains)) mediaRequestPatch = true
            if (MUSIC_VIDEO_INFORMATION_SOURCE_TOKENS.any(sourceClassName::contains)) {
                musicVideoInformation = true
            }
        }

        Presence(
            spoofVideoStreams,
            microGStreamSpoofing,
            mediaRequestPatch,
            musicVideoInformation,
        )
    }.onFailure { error ->
        logger.warning("Could not inspect the active patcher patch set: ${error.message}")
    }.getOrDefault(Presence())

    private fun currentContext(): Any? {
        val contextClass = Class.forName("app.morphe.patcher.PatcherContext")

        // In case a future patcher exposes the static field directly.
        contextClass.declaredFields.firstOrNull { field ->
            Modifier.isStatic(field.modifiers) && field.type == contextClass
        }?.let { field ->
            field.isAccessible = true
            return field.get(null)
        }

        // The current implementation keeps the volatile field in the companion object.
        val companion = contextClass.declaredFields.firstOrNull { it.name == "Companion" }
            ?.apply { isAccessible = true }
            ?.get(null)
            ?: return null

        return companion.javaClass.declaredFields.firstOrNull { it.name == "current" }
            ?.apply { isAccessible = true }
            ?.get(companion)
    }

    private fun patchSourceClassName(patch: Any): String? {
        val patchClass = generateSequence(patch.javaClass) { it.superclass }
            .firstOrNull { it.name == "app.morphe.patcher.patch.Patch" }
            ?: return patch.javaClass.name

        val executeBlock = patchClass.getDeclaredField("executeBlock")
            .apply { isAccessible = true }
            .get(patch)
            ?: return null

        // The DSL wraps the real lambda in a private ContextFreeBlock.
        val realBlock = if (executeBlock.javaClass.name.contains("ContextFreeBlock")) {
            runCatching {
                executeBlock.javaClass.getDeclaredField("block")
                    .apply { isAccessible = true }
                    .get(executeBlock)
            }.getOrNull() ?: executeBlock
        } else {
            executeBlock
        }

        return realBlock.javaClass.name
    }
}
