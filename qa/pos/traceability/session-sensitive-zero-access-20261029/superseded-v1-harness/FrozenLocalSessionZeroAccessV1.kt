package com.ukkera.pos.app.gateway.independent.sessionzeroaccessv1

import com.ukkera.pos.app.gateway.LocalClientIdentity
import com.ukkera.pos.app.gateway.independent.sessionpresentationv1.ControlledPolicyInput
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Exact LZA v1.0.0 inputs and oracles. Loading never changes an execution status. */
internal class FrozenLocalSessionZeroAccessV1 private constructor(
    private val cases: JsonObject,
    private val fixtures: JsonObject,
) {
    internal fun case(caseId: String): FrozenZeroAccessOracle {
        val case = cases.getValue("cases").jsonArray.single {
            it.jsonObject.getValue("id").jsonPrimitive.content == caseId
        }.jsonObject
        return FrozenZeroAccessOracle(caseId, case.getValue("expected").jsonObject)
    }

    internal fun failure(rowId: String): FrozenZeroAccessOracle {
        val row = fixtures.getValue("failure_rows").jsonArray.single {
            it.jsonObject.getValue("id").jsonPrimitive.content == rowId
        }.jsonObject
        return FrozenZeroAccessOracle("LZA-C04/$rowId", row.getValue("expected").jsonObject)
    }

    internal fun logout(variantId: String): FrozenZeroAccessOracle {
        val variant = fixtures.getValue("logout_variants").jsonArray.single {
            it.jsonObject.getValue("id").jsonPrimitive.content == variantId
        }.jsonObject
        return FrozenZeroAccessOracle("LZA-C05/$variantId", variant)
    }

    internal fun businessEffectOracle(): FrozenZeroAccessOracle =
        FrozenZeroAccessOracle("F-NO-BUSINESS-EFFECT", fixture("F-NO-BUSINESS-EFFECT"))

    internal fun id(key: String): DomainId = DomainId(fixtures.getValue("ids").jsonObject
        .getValue(key).jsonPrimitive.content)

    internal fun employeeIdentity(): LocalClientIdentity = LocalClientIdentity(
        BranchScope(id("organization"), id("company"), id("branch")), id("employee"), id("device"),
    )

    internal fun zeroPolicy(): ControlledPolicyInput {
        val zero = fixture("F-ZERO")
        requireCurrentIdentity(zero)
        check(listOf("operationalAreas", "operationalGrants", "recoveryGrants").all {
            zero.getValue(it).jsonArray.isEmpty()
        })
        return ControlledPolicyInput(Revision(zero.getValue("policyRevision").jsonPrimitive.content.toLong()), emptyList())
    }

    /** The sole frozen grant binds the existing quantity permission, without recovery authority. */
    internal fun quantityOnlyPolicy(): ControlledPolicyInput {
        val grant = fixture("F-GRANT").getValue("activatedMasterFact").jsonObject
        requireCurrentIdentity(grant)
        check(grant.getValue("operationalAreas").jsonArray.map { it.jsonPrimitive.content } ==
            listOf("quantity-only stock view"))
        check(grant.getValue("operationalGrants").jsonArray.map { it.jsonPrimitive.content } ==
            listOf("the existing quantity-only stock read projection"))
        check(grant.getValue("recoveryGrants").jsonArray.isEmpty())
        return ControlledPolicyInput(Revision(grant.getValue("policyRevision").jsonPrimitive.content.toLong()),
            listOf(Permission(SecurityAction.INVENTORY_QUANTITY_READ, PermissionVerb.PERFORM)))
    }

    private fun fixture(id: String): JsonObject = fixtures.getValue("fixtures").jsonObject.getValue(id).jsonObject

    private fun requireCurrentIdentity(value: JsonObject) {
        check(value.getValue("authentication").jsonPrimitive.content == "explicitly confirmed by Master")
        check(value.getValue("sessionCurrent").jsonPrimitive.content == "explicitly confirmed by Master")
        check(value.getValue("accountEnabled").jsonPrimitive.content == "true")
        check(value.getValue("deviceAdmitted").jsonPrimitive.content == "true")
        for ((field, key) in listOf("organizationId" to "organization", "companyId" to "company",
            "branchId" to "branch", "employeeId" to "employee", "originDeviceId" to "device",
            "sessionId" to "controlledSession")) {
            check(value.getValue(field).jsonPrimitive.content == id(key).value)
        }
    }

    internal companion object {
        private const val DIRECTORY = "qa/pos/designs/local-session-zero-access-v1"
        private const val FREEZE_SHA256 = "bd0ff1115d3f550854ab37d0941a6f119f9e23b32868a1a1c13cb86b125a6e42"
        private const val ARTIFACT_SET_SHA256 = "a327b101aba261ea6129a42c960db83580d3ebcb8f36340be3c63d0f4abada3f"
        private val artifacts = mapOf(
            "README.md" to ("aae61e38539ffa2963aea491956f88a8fa9a4481bfd076dc6ea2273911eed30b" to 4483),
            "cases.json" to ("b82d100368d6694a9380081c8866d544e30887d7c060f25f923bb3a98cb3ef81" to 26857),
            "fixtures.json" to ("90fc92bdd88551a77e9dbd18243b1d68771ac645135e2e0af2cb43a30420f209" to 19355),
            "source-manifest.json" to ("5c995110f5bf0d348fcc67e1040415836ad4520f0fbb5106840196a2a42f1c14" to 14198),
        )
        private val caseIds = listOf("LZA-C01", "LZA-C02", "LZA-C03", "LZA-C04", "LZA-C05",
            "LZA-M01", "LZA-M02", "LZA-A01")

        internal fun load(): FrozenLocalSessionZeroAccessV1 {
            val directory = repositoryRoot().resolve(DIRECTORY)
            val freezeBytes = Files.readAllBytes(directory.resolve("FREEZE.json"))
            check(sha256(freezeBytes) == FREEZE_SHA256) { "LZA v1.0.0 freeze hash mismatch." }
            val json = Json { ignoreUnknownKeys = false }
            val freeze = json.parseToJsonElement(freezeBytes.decodeToString()).jsonObject
            check(freeze.getValue("version").jsonPrimitive.content == "1.0.0")
            check(freeze.getValue("status").jsonPrimitive.content == "FROZEN")
            check(freeze.getValue("executionStatus").jsonPrimitive.content == "NOT_RUN")
            val frozenArtifacts = freeze.getValue("artifacts").jsonObject
            check(frozenArtifacts.keys == artifacts.keys)
            check(sha256(sortedJson(frozenArtifacts).toString().encodeToByteArray()) == ARTIFACT_SET_SHA256)
            check(freeze.getValue("artifactSetSha256").jsonPrimitive.content == ARTIFACT_SET_SHA256)
            val bytes = artifacts.mapValues { (name, expected) ->
                val metadata = frozenArtifacts.getValue(name).jsonObject
                check(metadata.getValue("sha256").jsonPrimitive.content == expected.first)
                check(metadata.getValue("bytes").jsonPrimitive.content.toInt() == expected.second)
                Files.readAllBytes(directory.resolve(name)).also {
                    check(it.size == expected.second && sha256(it) == expected.first) {
                        "Frozen LZA artifact hash or byte count mismatch: $name"
                    }
                }
            }
            val cases = json.parseToJsonElement(bytes.getValue("cases.json").decodeToString()).jsonObject
            val fixtures = json.parseToJsonElement(bytes.getValue("fixtures.json").decodeToString()).jsonObject
            check(cases.getValue("design_id").jsonPrimitive.content == "local-session-zero-access-v1")
            check(cases.getValue("version").jsonPrimitive.content == "1.0.0")
            check(cases.getValue("freeze_status").jsonPrimitive.content == "FROZEN")
            check(fixtures.getValue("freeze_status").jsonPrimitive.content == "FROZEN")
            check(cases.getValue("case_count").jsonPrimitive.content.toInt() == 8)
            check(cases.getValue("cases").jsonArray.map { it.jsonObject.getValue("id").jsonPrimitive.content } == caseIds)
            check(freeze.getValue("caseIds").jsonArray.map { it.jsonPrimitive.content } == caseIds)
            check(cases.getValue("cases").jsonArray.all {
                it.jsonObject.getValue("execution_status").jsonPrimitive.content == "NOT_RUN"
            })
            return FrozenLocalSessionZeroAccessV1(cases, fixtures)
        }

        private fun sortedJson(value: JsonElement): JsonElement = when (value) {
            is JsonObject -> JsonObject(value.toSortedMap().mapValues { sortedJson(it.value) })
            is JsonArray -> JsonArray(value.map(::sortedJson))
            else -> value
        }

        private fun repositoryRoot(): Path {
            val configured = System.getProperty("ukkera.pos.repositoryRoot")
            if (configured != null) return Paths.get(configured).toAbsolutePath().normalize().also {
                check(Files.isDirectory(it.resolve(DIRECTORY))) { "Configured LZA freeze is unavailable." }
            }
            return generateSequence(Paths.get(System.getProperty("user.dir")).toAbsolutePath().normalize()) { it.parent }
                .firstOrNull { Files.isDirectory(it.resolve(DIRECTORY)) }
                ?: error("LZA freeze is unavailable; supply the repository root for this harness.")
        }

        private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    }
}

internal data class FrozenZeroAccessOracle(internal val reference: String, internal val expected: JsonObject) {
    internal fun int(key: String): Int = expected.getValue(key).jsonPrimitive.content.toInt()
    internal fun text(key: String): String = expected.getValue(key).jsonPrimitive.content
    internal fun message(key: String, slice: String): String =
        "$reference expected.$key: $slice. Frozen oracle: ${expected.getValue(key)}"
}
