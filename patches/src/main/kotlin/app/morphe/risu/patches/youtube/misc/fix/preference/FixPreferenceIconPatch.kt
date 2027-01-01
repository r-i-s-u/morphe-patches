/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.risu.patches.youtube.misc.fix.preference

import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.cloneParameters
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.indexOfFirstInstructionReversedOrThrow
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import java.lang.ref.WeakReference

private lateinit var preferenceScreenMethodRef: WeakReference<MutableMethod>
private lateinit var fragmentField: FieldReference
private lateinit var getPreferenceScreenMethod: MethodReference

/**
 * Hook of the method that runs after the YouTube settings screen is built.
 */
internal val preferenceScreenHookPatch = patch {
    execute {
        PreferenceScreenSyntheticFingerprint.let {
            // 21.47+ calls the method on a superclass of the field type.
            fragmentField = it.instructionMatches[0].fieldReference
            getPreferenceScreenMethod = it.instructionMatches[2].methodReference

            // 21.45+ reuses the fragment register and p0 before returning,
            // so p0 is kept unchanged and the fragment is read again from it.
            preferenceScreenMethodRef = WeakReference(it.method.cloneParameters())

            // The hooks are added to the cloned method.
            it.clearMatch()
        }
    }
}

/**
 * Adds [instructions] before the settings screen method returns.
 * [instructions] gets the temporary register of the settings screen (not null),
 * and [freeRegisterCount] more temporary registers.
 */
internal fun addPreferenceScreenHook(
    freeRegisterCount: Int,
    instructions: (screenRegister: String, freeRegisters: List<String>) -> String
) {
    preferenceScreenMethodRef.get()!!.apply {
        val insertIndex = indexOfFirstInstructionReversedOrThrow { opcode == Opcode.RETURN_VOID }
        val freeRegisters = List(freeRegisterCount) { "t${it + 1}" }

        addInstructionsAtControlFlowLabel(
            insertIndex,
            """
                iget-object t0, p0, $fragmentField
                invoke-virtual { t0 }, $getPreferenceScreenMethod
                move-result-object t0
                if-eqz t0, :morphe_preference_screen_hook_exit

                ${instructions("t0", freeRegisters)}

                :morphe_preference_screen_hook_exit
                nop
            """
        )
    }
}
