package app.morphe.risu.patches.music.misc.gms

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.StringComparisonType
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.replaceStrings
import app.morphe.patcher.string
import app.morphe.patcher.util.addMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val CONTEXT = "Landroid/content/Context;"
private const val ACCOUNT = "Landroid/accounts/Account;"
private const val STRING = "Ljava/lang/String;"
private const val TOKEN_DATA = "Lcom/google/android/gms/auth/TokenData;"
private const val TOKEN_CONSTRUCTOR = "(I${STRING}Ljava/lang/Long;ZZLjava/util/List;${STRING})V"

internal fun embeddedAccountsAuthority(appPackage: String) = "$appPackage.auth.accounts"

private object EmbeddedAccountProviderLookupFingerprint : Fingerprint(
    returnType = "[$ACCOUNT",
    parameters = listOf(CONTEXT),
    filters = listOf(
        string("get_accounts"),
        methodCall(definingClass = "Landroid/content/ContentProviderClient;", name = "call"),
    ),
)

private object EmbeddedAangAccountListFingerprint : Fingerprint(
    returnType = "[$ACCOUNT",
    parameters = listOf(CONTEXT),
    filters = listOf(string("45688934")),
)

private object EmbeddedAangAvailabilityFingerprint : Fingerprint(
    returnType = "Z",
    parameters = listOf(STRING, "L", CONTEXT, "L"),
    filters = listOf(string("45734935"), string("45750072")),
)

private object EmbeddedAangCoroutineFingerprint : Fingerprint(
    returnType = "Ljava/lang/Object;",
    parameters = listOf("L"),
    filters = listOf(string("45850855")),
)

// Newer YouTube versions moved the AANG availability check into a synchronous boolean method.
private object EmbeddedAangAvailabilityCheckFingerprint : Fingerprint(
    returnType = "Z",
    parameters = listOf(),
    filters = listOf(string("45850855")),
)

// Newer versions renumber the AANG flag string, but keep the legacy-auth fallback log message.
private object EmbeddedAangAvailabilityCheckFallbackFingerprint : Fingerprint(
    returnType = "Z",
    parameters = listOf(),
    filters = listOf(
        string(
            "Failed checking Google Play Services availability",
            StringComparisonType.CONTAINS,
        ),
    ),
)

internal fun repairEmbeddedAccounts(appPackage: String, accountType: String) {
    val providerLookup = runCatching { EmbeddedAccountProviderLookupFingerprint.method }.getOrNull()
    val accountList = runCatching { EmbeddedAangAccountListFingerprint.method }.getOrNull()
    val availability = runCatching { EmbeddedAangAvailabilityFingerprint.method }.getOrNull()
    val coroutine = runCatching { EmbeddedAangCoroutineFingerprint.method }.getOrNull()
    val availabilityCheck = if (coroutine == null) {
        EmbeddedAangAvailabilityCheckFingerprint.methodOrNull
            ?: EmbeddedAangAvailabilityCheckFallbackFingerprint.methodOrNull
    } else null

    val baseVendors = listOf(GMS_CORE_VENDOR_GROUP_ID, "app.play", accountType).distinct()

    if (providerLookup == null || accountList == null) {
        // Version mismatch: skip account-repair hooks but keep namespace/authority rewrites.
        val embeddedAuthority = embeddedAccountsAuthority(appPackage)
        val replacements = baseVendors.flatMap { base ->
            val authority = "$base.android.gms.auth.accounts"
            listOf(
                string(base),
                string(authority),
                string("content://$authority"),
                string("content://$authority/", StringComparisonType.STARTS_WITH),
            )
        }.toTypedArray()
        replaceStrings(*replacements) { _, _, value ->
            for (base in baseVendors) {
                val authority = "$base.android.gms.auth.accounts"
                when {
                    value == base -> return@replaceStrings accountType
                    value == authority -> return@replaceStrings embeddedAuthority
                    value.startsWith("content://$authority") ->
                        return@replaceStrings "content://$embeddedAuthority" + value.removePrefix("content://$authority")
                }
            }
            null
        }
        addEmbeddedTokenConstructor()
        return
    }

    if (!AccessFlags.STATIC.isSet(providerLookup.accessFlags) || AccessFlags.STATIC.isSet(accountList.accessFlags)) {
        throw PatchException("Unexpected embedded account lookup method signatures")
    }
    val authClient = mutableClassDefBy(accountList.definingClass)

    // Keep the normal fallback in the two synchronous callers. The embedded runtime
    // provides GetToken, but does not register the companion app's AANG service.
    val callers = listOf(
        listOf(CONTEXT, ACCOUNT, STRING, "Landroid/os/Bundle;") to TOKEN_DATA,
        listOf(CONTEXT, ACCOUNT, STRING) to STRING,
    ).mapNotNull { (parameters, returnType) ->
        authClient.methods.singleOrNull { method ->
            method.parameterTypes.map { it.toString() } == parameters && method.returnType == returnType
        }
    }
    if (callers.isEmpty()) {
        // On some versions token-request overloads may be missing/changed.
        // Continue with safe account/namespace rewrites.
    }
    if (availability != null) {
        callers.forEach { caller ->
            val instructions = caller.implementation!!.instructions
            val index = instructions.indices.singleOrNull { index ->
                val instruction = instructions[index]
                val reference = (instruction as? ReferenceInstruction)?.reference as? MethodReference
                (instruction.opcode == Opcode.INVOKE_STATIC || instruction.opcode == Opcode.INVOKE_STATIC_RANGE) &&
                    reference != null && reference.toString() == availability.toString()
            } ?: return@forEach
            val result = instructions.getOrNull(index + 1)
            if (result?.opcode != Opcode.MOVE_RESULT) return@forEach

            caller.replaceInstruction(index, "nop")
            caller.replaceInstruction(index + 1, "const/16 v${(result as OneRegisterInstruction).registerA}, 0x0")
        }
    }

    accountList.addInstructions(
        0,
        """
            invoke-static/range {p1 .. p1}, $providerLookup
            move-result-object v0
            return-object v0
        """,
    )
    if (coroutine != null) {
        coroutine.addInstructions(
            0,
            """
                sget-object v0, Ljava/lang/Boolean;->FALSE:Ljava/lang/Boolean;
                return-object v0
            """,
        )
    } else if (availabilityCheck != null) {
        availabilityCheck.addInstructions(
            0,
            """
                const/4 v0, 0x0
                return v0
            """,
        )
    }

    // GmsCore support normally looks up the companion account type and authority.
    // Use the authenticator and provider registered by the embedded manifest instead.
    val embeddedAuthority = embeddedAccountsAuthority(appPackage)
    val replacements = baseVendors.flatMap { base ->
        val authority = "$base.android.gms.auth.accounts"
        listOf(
            string(base),
            string(authority),
            string("content://$authority"),
            string("content://$authority/", StringComparisonType.STARTS_WITH),
        )
    }.toTypedArray()
    replaceStrings(*replacements) { _, _, value ->
        for (base in baseVendors) {
            val authority = "$base.android.gms.auth.accounts"
            when {
                value == base -> return@replaceStrings accountType
                value == authority -> return@replaceStrings embeddedAuthority
                value.startsWith("content://$authority") ->
                    return@replaceStrings "content://$embeddedAuthority" + value.removePrefix("content://$authority")
            }
        }
        null
        }

    addEmbeddedTokenConstructor()
}

private fun addEmbeddedTokenConstructor() {
    val tokenData = mutableClassDefBy(TOKEN_DATA)
    val parameters = listOf(STRING, "Ljava/lang/Long;", "Z", "Ljava/util/List;")
    if (tokenData.methods.any { it.name == "<init>" && it.parameterTypes.map { type -> type.toString() } == parameters }) {
        return
    }
    if (tokenData.methods.none { method ->
            method.name == "<init>" && "(${method.parameterTypes.joinToString("")})${method.returnType}" == TOKEN_CONSTRUCTOR
        }
    ) {
        throw PatchException("YouTube's TokenData constructor is missing")
    }

    // MicroG passes Scope objects; YouTube's TokenData takes their URI strings.
    tokenData.addMethod(
        name = "<init>",
        accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.CONSTRUCTOR),
        parameters = parameters,
        smali = """
            new-instance v6, Ljava/util/ArrayList;
            invoke-direct {v6}, Ljava/util/ArrayList;-><init>()V
            if-eqz p4, :construct

            invoke-interface {p4}, Ljava/util/List;->iterator()Ljava/util/Iterator;
            move-result-object v0

            :next_scope
            invoke-interface {v0}, Ljava/util/Iterator;->hasNext()Z
            move-result v1
            if-eqz v1, :construct
            invoke-interface {v0}, Ljava/util/Iterator;->next()Ljava/lang/Object;
            move-result-object v1
            invoke-virtual {v1}, Ljava/lang/Object;->toString()Ljava/lang/String;
            move-result-object v1
            invoke-interface {v6, v1}, Ljava/util/List;->add(Ljava/lang/Object;)Z
            goto :next_scope

            :construct
            move-object v0, p0
            const/4 v1, 0x1
            move-object v2, p1
            move-object v3, p2
            const/4 v4, 0x0
            move v5, p3
            const/4 v7, 0x0
            invoke-direct/range {v0 .. v7}, $TOKEN_DATA-><init>$TOKEN_CONSTRUCTOR
            return-void
        """,
    )
}
