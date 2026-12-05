package com.ukkera.pos.database

import com.ukkera.pos.security.LocalBranchInstallationDefinition
import com.ukkera.pos.security.LocalBranchInstallationIdentity
import com.ukkera.pos.security.LocalInstallationSourceKind
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * STAGED, UNCOMPILED post-freeze wiring. Never supplies an installation authority.
 * The immutable independent inputs, not production literals, supply every expectation.
 * Loading these inputs is not test execution or approval of this harness.
 */
internal class FrozenBootstrapInputs private constructor(
    private val fixture: JsonObject,
    private val anchors: Map<String, BootstrapFrozenAnchor>,
) {
    internal fun anchor(assertionId: String, actionIds: List<String>): BootstrapFrozenAnchor {
        val anchor = checkNotNull(anchors[assertionId]) { "Unknown frozen assertion" }
        check(actionIds.isNotEmpty() && actionIds.all { it in anchor.caseActionIds }) {
            "Unknown frozen action binding"
        }
        return anchor.copy(selectedActionIds = actionIds.toList())
    }

    /** Checks only already frozen, unambiguous fixture coordinates; no native qualification. */
    internal fun targetProblem(
        branchAlias: String,
        firstAccountAlias: String,
        definition: LocalBranchInstallationDefinition,
    ): String? {
        targetIdentityProblem(branchAlias, firstAccountAlias, definition.identity)?.let { return it }
        val auth = fixture.getValue("identity_policy").jsonObject.getValue("auth").jsonObject
        val tokens = definition.firstAccount.tokenPolicy
        if (tokens.accessLifetimeMillis != auth.getValue("access_lifetime_seconds").jsonPrimitive.long * 1_000L ||
            tokens.workLifetimeMillis != auth.getValue("work_lifetime_seconds").jsonPrimitive.long * 1_000L) {
            return "FROZEN_TOKEN_POLICY_NOT_BOUND"
        }
        // Five failures / 600 seconds / one session / reset-revokes are NOT qualified
        // by these two duration comparisons. BF-A04 and BFW-G04 remain open.
        return null
    }

    internal fun targetIdentityProblem(
        branchAlias: String,
        firstAccountAlias: String,
        identity: LocalBranchInstallationIdentity,
    ): String? {
        val activity = fixture.getValue("activities").jsonObject.values
            .map { it.jsonObject }
            .singleOrNull { it.text("primary_branch") == branchAlias }
            ?: return "UNBOUND_PRIMARY_ACTIVITY_BRANCH"
        // The approved BF-A02 decision must select the initial account/activation sequence.
        // This candidate never invents that decision or creates the other named profile.
        if (firstAccountAlias !in setOf("Hana", "Nadia")) return "UNBOUND_FIRST_ACCOUNT_SEQUENCE"
        if (identity.scope.organizationId.value != id("O-QA") ||
            identity.scope.companyId.value != id(activity.text("company")) ||
            identity.scope.branchId.value != id(branchAlias)) return "FROZEN_SCOPE_MISMATCH"
        if (identity.installationId.value != id("$branchAlias/LIVE/INSTALL") ||
            identity.masterDeviceId.value != id("$branchAlias/M-A") ||
            identity.firstActorId.value != id("$branchAlias/$firstAccountAlias")) {
            return "FROZEN_IDENTITY_MISMATCH"
        }
        if (identity.sourceKind != LocalInstallationSourceKind.AUTHENTICATED_OFFLINE_PACKAGE) {
            return "REAL_INSTALL_CANNOT_USE_ANOTHER_SOURCE_KIND"
        }
        return null
    }

    /** Owned ephemeral input. Callers MUST wipe it; never serialize/log it or a hash of it. */
    internal fun activationPassword(branchAlias: String, firstAccountAlias: String): CharArray {
        check(firstAccountAlias in setOf("Hana", "Nadia")) { "Unbound activation input" }
        check(fixture.getValue("identity_alias_to_uuid").jsonObject.containsKey("$branchAlias/$firstAccountAlias")) {
            "Unbound activation input"
        }
        val pattern = fixture.getValue("identity_policy").jsonObject
            .getValue("auth").jsonObject.text("synthetic_canary_input_pattern")
        return pattern.replace("{branch}", branchAlias).replace("{named-human}", firstAccountAlias).toCharArray()
    }

    private fun id(alias: String): String =
        fixture.getValue("identity_alias_to_uuid").jsonObject.getValue(alias).jsonPrimitive.content

    override fun toString(): String = "FrozenBootstrapInputs([REDACTED_FIXTURE_INPUTS])"

    internal companion object {
        const val DESIGN = "bootstrap-fresh-v1"
        const val FREEZE_SHA256 = "be1d50dc32096d01b44f25f035db96d1936dbc5a4d88a66235c54f6dfa97f609"
        // Lead-supplied cut identity only. A future runner must independently pin its full
        // source/runtime manifest; comparing this string is NOT source verification.
        const val LEAD_SUPPLIED_SOURCE = "23deba3603dca1ccba3007d3ae0603ff35cd68eff53c9ee5954be9863d37d9eb"
        private val pins = mapOf(
            "FREEZE-MANIFEST.json" to FREEZE_SHA256,
            "cases.json" to "720b75a252777ce8efc60c1c812dc56cd27beb8716fd9635d939987c222a648c",
            "action-assertion-map.json" to "96601584d6a8383be898a779bb1d4efdc34b6e872ece1b93ab8b196e0229581a",
            "fixtures.json" to "87e9f91dc49642a7e2f0dbdde3d827a1f4d2c9394332381b882d194d9d594c19",
            "ORACLES.md" to "b0d2dfce0d1f2d67e6cc32be587ffcdfee54f0aa4da5a6223a7b1a7a7be49263",
            "ambiguities.json" to "0710c206c10bb027faa5fec2b462f5b5b275068c79d2d606a39e8dae12110e3b",
            "authoring-manifest.json" to "60408c6e170fe262760676bf88c421a959b4d020f4a1dfc91ca82e49ce53dbf1",
        )

        internal fun load(designDirectory: Path): FrozenBootstrapInputs {
            check(designDirectory.isAbsolute && designDirectory.normalize() == designDirectory) {
                "Absolute frozen input directory required"
            }
            val bytes = pins.mapValues { (name, expected) ->
                val path = designDirectory.resolve(name)
                check(Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) && !Files.isSymbolicLink(path)) {
                    "Frozen input unavailable"
                }
                Files.readAllBytes(path).also { check(digest(it) == expected) { "Frozen input hash mismatch" } }
            }
            try {
                fun parsed(name: String): JsonObject = Json.parseToJsonElement(
                    bytes.getValue(name).toString(Charsets.UTF_8)).jsonObject
                val cases = parsed("cases.json").getValue("cases").jsonArray
                val map = parsed("action-assertion-map.json").getValue("cases").jsonArray
                check(cases.size == 68 && map.size == 68) { "Frozen case inventory mismatch" }
                val result = linkedMapOf<String, BootstrapFrozenAnchor>()
                var actionCount = 0
                var assertionCount = 0
                for (index in cases.indices) {
                    val original = cases[index].jsonObject
                    val mapped = map[index].jsonObject
                    val caseId = original.text("case_id")
                    check(mapped.text("case_id") == caseId && mapped.text("status") == "NOT_RUN") {
                        "Frozen case identity mismatch"
                    }
                    val actions = checkedEntries(mapped.getValue("actions").jsonArray,
                        original.getValue("inputs_and_actions").jsonArray, "action_id")
                    val assertions = checkedEntries(mapped.getValue("assertions").jsonArray,
                        original.getValue("observable_assertions").jsonArray, "assertion_id")
                    actionCount += actions.size
                    assertionCount += assertions.size
                    for (assertion in assertions) {
                        val id = assertion.text("assertion_id")
                        check(result.put(id, BootstrapFrozenAnchor(caseId, id,
                            assertion.text("text_sha256"), actions.map { it.text("action_id") }, emptyList())) == null) {
                            "Duplicate frozen assertion"
                        }
                    }
                }
                check(actionCount == 144 && assertionCount == 202) { "Frozen anchor inventory mismatch" }
                return FrozenBootstrapInputs(parsed("fixtures.json"), result.toMap())
            } finally {
                // Parsed fixture strings are still private JVM objects; do not claim that
                // wiping source bytes proves heap erasure or production secret custody.
                bytes.values.forEach { it.fill(0) }
            }
        }

        private fun checkedEntries(entries: JsonArray, original: JsonArray, idKey: String): List<JsonObject> {
            check(entries.size == original.size) { "Frozen text count mismatch" }
            return entries.mapIndexed { index, value ->
                value.jsonObject.also {
                    check(it.text(idKey).isNotEmpty() && it.text("status") == "NOT_RUN" &&
                        it.text("text") == original[index].jsonPrimitive.content &&
                        digest(it.text("text").toByteArray(Charsets.UTF_8)) == it.text("text_sha256")) {
                        "Frozen text or identity mismatch"
                    }
                }
            }
        }

        internal fun digest(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
            .digest(bytes).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    }
}

private fun JsonObject.text(key: String): String = getValue(key).jsonPrimitive.content

internal data class BootstrapFrozenAnchor(
    val caseId: String,
    val assertionId: String,
    val assertionTextSha256: String,
    val caseActionIds: List<String>,
    val selectedActionIds: List<String>,
)
