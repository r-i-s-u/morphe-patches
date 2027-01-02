/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches/pull/2618
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.morphe.risu.patches.shared.misc.spoof

import app.morphe.patcher.Match
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchDefinition
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.getFreeRegisterProvider
import app.morphe.patcher.util.registersUsed
import app.morphe.risu.patches.shared.misc.settings.preference.BasePreference
import app.morphe.util.setExtensionIsPatchIncluded
import app.morphe.util.toPublicAccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import java.util.logging.Logger

private const val EXTENSION_CLASS = "Lapp/morphe/extension/shared/spoof/MicroGStreamSpoofingPatch;"

internal val spoofLogger = Logger.getLogger("GmsCoreStreamSpoofingPatch")

/**
 * Setting above the 'Spoof video streams' switch, or empty if 'MicroG support' is not included.
 */
internal val gmsCoreStreamSpoofingPreferences = mutableSetOf<BasePreference>()

/**
 * Matches the method that returns a PoToken. Returns null instead of throwing if the class or method
 * changed in a newer app version, because this hook only observes the token.
 */
internal fun matchReturnPoToken(): Match? {
    val tokenClassDef = RequestPoTokenFingerprint.matchOrNull()?.originalClassDef ?: return null
    return ReturnPoTokenFingerprint.matchOrNull(tokenClassDef)
}

/**
 * @param descriptor Called with the bytes of each token the app receives. Can be hooked more than once.
 * @return False if the hook could not be added because the app method changed.
 */
internal fun hookTokenReceived(descriptor: String): Boolean {
    val match = matchReturnPoToken()
    if (match == null) {
        spoofLogger.warning(
            "ReturnPoTokenFingerprint did not match; skipping token received hook ($descriptor)."
        )
        return false
    }

    val tokenBytesField = mutableClassDefBy(match.method.returnType).fields.singleOrNull { field ->
        field.type == "[B"
    }
    if (tokenBytesField == null) {
        spoofLogger.warning(
            "PoToken class has no byte[] field; skipping token received hook ($descriptor)."
        )
        return false
    }

    val returnMatch = match.instructionMatches.last()
    // Hooks are added at the index of the return, so the instruction there can be of another hook.
    val tokenRegister = returnMatch.instruction.registersUsed.first()

    match.method.apply {
        val freeRegister = getFreeRegisterProvider(returnMatch.index, 1, tokenRegister).getFreeRegister()

        addInstructions(
            returnMatch.index,
            """
                iget-object v$freeRegister, v$tokenRegister, $tokenBytesField
                invoke-static { v$freeRegister }, $descriptor
            """
        )
    }
    return true
}

/**
 * @return The obfuscated token result class, or null if both PoToken fingerprints moved.
 */
internal fun tokenResultTypeOrNull(): String? =
    matchReturnPoToken()?.method?.returnType
        ?: RequestPoTokenFingerprint.matchOrNull()?.method?.returnType

/**
 * Hooks writes to the token result's `byte[]` field in its constructors.
 *
 * Unlike [hookTokenReceived], this does not insert instructions between `CHECK_CAST` and
 * `RETURN_OBJECT`. It therefore cannot invalidate the official ReturnPoTokenFingerprint when the
 * official MicroG stream-spoofing patch runs in the same patcher.
 *
 * @param descriptor Static method that receives the token bytes.
 * @return False if the token class/field or constructor writes could not be found.
 */
internal fun hookTokenBytesReceived(descriptor: String): Boolean {
    val tokenType = tokenResultTypeOrNull()
    if (tokenType == null) {
        spoofLogger.warning(
            "PoToken result class did not match; skipping token bytes hook ($descriptor)."
        )
        return false
    }

    val tokenClass = mutableClassDefBy(tokenType)
    val tokenBytesField = tokenClass.fields.singleOrNull { field -> field.type == "[B" }
    if (tokenBytesField == null) {
        spoofLogger.warning(
            "PoToken class has no byte[] field; skipping token bytes hook ($descriptor)."
        )
        return false
    }

    data class FieldWrite(val index: Int, val register: Int)

    val targets = tokenClass.methods.mapNotNull { method ->
        if (method.instructions.any { it.toString().contains(descriptor) }) {
            return@mapNotNull null
        }

        val writes = method.instructions.mapIndexedNotNull { index, instruction ->
            if (instruction.opcode != Opcode.IPUT_OBJECT) return@mapIndexedNotNull null

            val field = (instruction as? ReferenceInstruction)?.reference as? FieldReference
                ?: return@mapIndexedNotNull null
            if (field.type != "[B" || field.name != tokenBytesField.name) {
                return@mapIndexedNotNull null
            }

            val register = (instruction as? TwoRegisterInstruction)?.registerA
                ?: return@mapIndexedNotNull null

            FieldWrite(index, register)
        }

        writes.takeIf { it.isNotEmpty() }?.let { method to it }
    }

    if (targets.isEmpty()) {
        spoofLogger.warning(
            "No PoToken byte[] constructor write matched; skipping token bytes hook ($descriptor)."
        )
        return false
    }

    targets.forEach { (method, writes) ->
        // Reverse order keeps earlier instruction indices valid while inserting.
        writes.sortedByDescending { it.index }.forEach { write ->
            method.addInstruction(
                write.index + 1,
                "invoke-static { v${write.register} }, $descriptor"
            )
        }
    }

    return true
}

/**
 * Lets the app use tokens of Morphe MicroG, so its own video streams work without spoofing them.
 */
internal fun gmsCoreStreamSpoofingPatch(
    block: PatchDefinition.() -> Unit,
) = patch(
    description = "gmsCoreStreamSpoofingPatch",
) {
    block()

    execute {
        if (OfficialPatchPresence.isOfficialMicroGStreamSpoofingPresent()) {
            spoofLogger.info(
                "Official MicroG stream spoofing/Spoof video streams is present; " +
                    "skipping duplicate base MicroG token hooks."
            )
            return@execute
        }

        setExtensionIsPatchIncluded(EXTENSION_CLASS)

        ServiceBindIntentUtilsFingerprint.let {
            it.method.apply {
                val serviceActionMatch = it.instructionMatches[2]
                val serviceActionIndex = serviceActionMatch.index
                val serviceActionRegister = serviceActionMatch.instruction.registersUsed[2]

                addInstructionsAtControlFlowLabel(
                    serviceActionIndex,
                    """
                        invoke-static { v$serviceActionRegister }, $EXTENSION_CLASS->overrideServiceAction(Ljava/lang/String;)Ljava/lang/String;
                        move-result-object v$serviceActionRegister
                    """
                )
            }
        }

        // Morphe MicroG only gives out tokens of the API to apps that send a statement.
        GetRemoteServiceFingerprint.let {
            it.method.apply {
                val extrasIndex = it.instructionMatches[1].index
                val extrasRegister = getInstruction<OneRegisterInstruction>(extrasIndex).registerA
                val clientRegister = it.instructionMatches.first().instruction.registersUsed.first()
                val actionRegister = getFreeRegisterProvider(
                    extrasIndex + 1, 1, extrasRegister, clientRegister
                ).getFreeRegister()
                val getServiceAction = PoTokenServiceActionFingerprint.method.name

                addInstructions(
                    extrasIndex + 1,
                    """
                        invoke-virtual { v$clientRegister }, $definingClass->$getServiceAction()Ljava/lang/String;
                        move-result-object v$actionRegister
                        invoke-static { v$actionRegister, v$extrasRegister }, $EXTENSION_CLASS->addApiStatement(Ljava/lang/String;Landroid/os/Bundle;)V
                    """
                )
            }
        }

        // Show in 'Stats for nerds' if the app has a token.
        // Must be before the timeout is changed, which moves the instructions of the same method.
        hookTokenReceived("$EXTENSION_CLASS->onTokenReceived([B)V")

        // If the app stops waiting it does not ask again, and playback stops after a minute.
        RequestPoTokenFingerprint.let {
            it.method.apply {
                it.instructionMatches.take(2).asReversed().forEach { timeoutMatch ->
                    val timeoutRegister = getInstruction<TwoRegisterInstruction>(timeoutMatch.index).registerA

                    addInstructions(
                        timeoutMatch.index + 1,
                        """
                            invoke-static { v$timeoutRegister }, $EXTENSION_CLASS->overrideTokenTimeout(I)I
                            move-result v$timeoutRegister
                        """
                    )
                }
            }
        }

        // Offer to spoof the video streams if YouTube rejects the token.
        val playerErrorMatch = PlayerFatalErrorFingerprint.matchOrNull()
        if (playerErrorMatch == null) {
            spoofLogger.warning(
                "PlayerFatalErrorFingerprint did not match; skipping playback failure hook."
            )
        } else {
            val errorCodeField = mutableClassDefBy(PLAYER_ERROR_CLASS).fields.singleOrNull { field ->
                field.type == "Ljava/lang/String;"
            }
            if (errorCodeField == null) {
                spoofLogger.warning(
                    "Player error class has no String error code field; skipping playback failure hook."
                )
            } else {
                errorCodeField.accessFlags = errorCodeField.accessFlags.toPublicAccessFlags()

                playerErrorMatch.method.addInstructions(
                    0,
                    """
                        iget-object v0, p1, $errorCodeField
                        invoke-static { v0 }, $EXTENSION_CLASS->onPlaybackFailed(Ljava/lang/String;)V
                    """
                )
            }
        }
    }
}
