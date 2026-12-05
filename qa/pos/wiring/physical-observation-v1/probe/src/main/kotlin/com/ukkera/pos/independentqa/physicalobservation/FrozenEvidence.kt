package com.ukkera.pos.independentqa.physicalobservation

import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

/**
 * PREPARATION ONLY: source-authored, not compiled or executed. No application entry point.
 * This records observations, not assertion verdicts, fixture qualification or authorization.
 * Do not execute even this library until the lead grants the exact local-only execution slot.
 */
public const val PHYSICAL_FREEZE_SHA256: String =
    "6faa8ea4fcaa9d934458c5a240a38fc0e6a8316528af7ad528ac055e19d98b4a"

private val qaRoot: Path = Path.of("/root/projects/ukkera/ukkera-pos-independent-qa")
private val freezeRoot: Path = qaRoot.resolve("freezes/physical-observation-v1")
private val executionRoot: Path = qaRoot.resolve("executions/physical-observation-v1")
private val canonicalHash: Regex = Regex("[0-9a-f]{64}")
internal val evidenceJson: Json = Json { prettyPrint = true }

internal fun sha256Bytes(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
        (it.toInt() and 0xff).toString(16).padStart(2, '0')
    }

/** Hash-checked local metadata reference ONLY, never a native/authentication capability. */
public data class LocalEvidenceReference(public val path: Path, public val sha256: String) {
    init { require(canonicalHash.matches(sha256)) }

    internal fun checkedJson(): JsonObject {
        val exact = path.toAbsolutePath().normalize()
        require(exact == exact.toRealPath() && Files.isRegularFile(exact, LinkOption.NOFOLLOW_LINKS)) {
            "Evidence reference is not a nonsymlink regular file"
        }
        require(sha256Bytes(Files.readAllBytes(exact)) == sha256) { "Evidence reference changed" }
        return buildJsonObject { put("path", exact.toString()); put("sha256", sha256) }
    }
}

/**
 * Lead-supplied, nonsecret records are mandatory before a future run. Hash checks establish file
 * identity only. They do NOT establish that these records describe a genuine live host, current
 * authority, installed native path, complete source tree or matching loaded binaries. The lead
 * must qualify/bind those separately; no `qualified = true` or accepting callback exists here.
 */
public data class RunBindingReferences(
    public val sourceManifest: LocalEvidenceReference,
    public val classpathAndProbeArtifacts: LocalEvidenceReference,
    public val syntheticEnvironment: LocalEvidenceReference,
    public val productionBootstrap: LocalEvidenceReference,
    public val leadSlotAuthorization: LocalEvidenceReference,
    public val wiringDescriptor: LocalEvidenceReference,
) {
    internal fun checkedJson(): JsonObject = buildJsonObject {
        put("source_manifest", sourceManifest.checkedJson())
        put("classpath_and_probe_artifacts", classpathAndProbeArtifacts.checkedJson())
        put("synthetic_environment", syntheticEnvironment.checkedJson())
        put("production_bootstrap", productionBootstrap.checkedJson())
        put("lead_slot_authorization", leadSlotAuthorization.checkedJson())
        put("wiring_descriptor", wiringDescriptor.checkedJson())
        put("meaning", "REFERENCE_BYTES_CHECKED_NOT_RUNTIME_QUALIFICATION")
    }
}

/** Constructed solely from the hash-verified freeze; expected text is never supplied by a caller. */
public class FrozenObservationSelection internal constructor(
    public val caseId: String,
    public val assertionId: String,
    public val sliceLabel: String,
    public val expected: String,
    public val at: String,
    public val observe: String,
    requiredVariants: List<String>,
) {
    public val requiredVariants: List<String> = requiredVariants.toList()
}

private class FrozenSuite private constructor(private val cases: List<JsonObject>) {
    fun select(caseId: String, assertionId: String, slice: String): FrozenObservationSelection {
        require(slice.matches(Regex("[A-Za-z0-9_.-]{1,96}"))) { "Nonsecret slice alias required" }
        val case = cases.single { it.getValue("id").jsonPrimitive.content == caseId }
        val assertion = case.getValue("assertions").jsonArray.map { it.jsonObject }.single {
            it.getValue("id").jsonPrimitive.content == assertionId
        }
        return FrozenObservationSelection(caseId, assertionId, slice,
            assertion.getValue("expected").jsonPrimitive.content,
            assertion.getValue("at").jsonPrimitive.content,
            assertion.getValue("observe").jsonPrimitive.content,
            case.getValue("required_variant_refs").jsonArray.map { it.jsonPrimitive.content })
    }

    companion object {
        fun load(): FrozenSuite {
            require(freezeRoot.toRealPath() == freezeRoot) { "Freeze path changed" }
            fun readRelative(relative: String): ByteArray {
                val relativePath = Path.of(relative)
                require(!relativePath.isAbsolute && relativePath.none { it.toString() == ".." })
                val path = freezeRoot.resolve(relativePath).normalize()
                require(path.startsWith(freezeRoot) && path.toRealPath() == path &&
                    Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) { "Invalid frozen path" }
                return Files.readAllBytes(path)
            }
            val manifestBytes = readRelative("FREEZE-MANIFEST.json")
            require(sha256Bytes(manifestBytes) == PHYSICAL_FREEZE_SHA256) { "Freeze manifest changed" }
            val manifest = evidenceJson.parseToJsonElement(manifestBytes.decodeToString()).jsonObject
            val files = manifest.getValue("files").jsonArray.map { it.jsonObject }
            for (entry in files) {
                val bytes = readRelative(entry.getValue("path").jsonPrimitive.content)
                require(bytes.size.toLong() == entry.getValue("bytes").jsonPrimitive.long &&
                    sha256Bytes(bytes) == entry.getValue("sha256").jsonPrimitive.content) {
                    "Frozen file changed"
                }
            }
            // Use the already verified exact cases bytes, not an editable expectations copy.
            val casesEntry = files.single { it.getValue("path").jsonPrimitive.content == "cases.json" }
            val casesBytes = readRelative("cases.json")
            require(sha256Bytes(casesBytes) == casesEntry.getValue("sha256").jsonPrimitive.content)
            val cases = evidenceJson.parseToJsonElement(casesBytes.decodeToString()).jsonObject
                .getValue("cases").jsonArray.map { it.jsonObject }
            return FrozenSuite(cases)
        }
    }
}

public data class CapturedEvent(public val relativePath: String, public val sha256: String)

/**
 * New-file-only JVM/POSIX evidence sink, outside all POS storage. A directory-force failure is
 * evidence failure, not silently durable success. Not a Windows/mobile/power-loss qualification.
 * No case/variant PASS method, fixture provisioner, request generator or application launcher.
 */
public class PhysicalProbeEvidence private constructor(
    public val directory: Path,
    private val frozen: FrozenSuite,
    private var previousHash: String,
) {
    private var sequence: Long = 0
    private var unusable: Boolean = false

    public fun select(caseId: String, assertionId: String, sliceLabel: String): FrozenObservationSelection =
        frozen.select(caseId, assertionId, sliceLabel)

    @Synchronized
    internal fun record(selection: FrozenObservationSelection, route: String, kind: String,
        details: JsonObject): CapturedEvent {
        check(!unusable) { "Evidence sink failed; preserve packet and stop without retrying the operation" }
        require(route.matches(Regex("R-[A-Z0-9-]+")))
        val next = Math.addExact(sequence, 1L)
        val name = "events/" + next.toString().padStart(8, '0') + ".json"
        val event = buildJsonObject {
            put("schema", "physical-observation-capture/v1")
            put("sequence", next.toString())
            put("previous_record_sha256", previousHash)
            put("captured_at_utc", Instant.now().toString())
            put("freeze_manifest_sha256", PHYSICAL_FREEZE_SHA256)
            put("case_id", selection.caseId); put("assertion_id", selection.assertionId)
            put("slice_label", selection.sliceLabel)
            put("frozen_expected", selection.expected)
            // This is the text's UTF-8 digest, NOT the canonical assertion-object digest.
            put("expected_utf8_sha256", sha256Bytes(selection.expected.encodeToByteArray()))
            put("frozen_checkpoint", selection.at); put("frozen_observe", selection.observe)
            put("all_required_variant_refs", JsonArray(selection.requiredVariants.map(::JsonPrimitive)))
            put("route", route); put("kind", kind); put("details", details)
            put("assertion_verdict", JsonNull)
            put("case_status", "PARTIAL_OBSERVATIONS_NO_CASE_VERDICT")
        }
        return try {
            val bytes = (event.toString() + "\n").encodeToByteArray()
            writeNewForced(directory.resolve(name), bytes)
            val digest = sha256Bytes(bytes)
            sequence = next; previousHash = digest
            CapturedEvent(name, digest)
        } catch (failure: Exception) {
            unusable = true
            throw failure
        }
    }

    public companion object {
        /** No call to this is currently authorized; genuine bindings and the lead slot are missing. */
        public fun create(uniquePacketName: String, bindings: RunBindingReferences): PhysicalProbeEvidence {
            require(uniquePacketName.matches(Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,127}")))
            require(executionRoot.toRealPath() == executionRoot)
            val suite = FrozenSuite.load()
            val checkedReferences = bindings.checkedJson()
            val directory = executionRoot.resolve(uniquePacketName)
            // Existing packet is never resumed, overwritten, deleted or silently repaired.
            Files.createDirectory(directory)
            forceDirectory(executionRoot)
            Files.createDirectory(directory.resolve("events"))
            forceDirectory(directory)
            val header = buildJsonObject {
                put("schema", "physical-observation-probe-packet/v1")
                put("created_at_utc", Instant.now().toString())
                put("freeze_manifest_sha256", PHYSICAL_FREEZE_SHA256)
                put("designer", "/root/qa_physical_design"); put("executor", "/root/qa_physical_design")
                put("pos_component_implementer", false)
                put("references", checkedReferences)
                put("scope", "LOCAL_ONLY_DISPOSABLE_SYNTHETIC")
                put("status", "EVIDENCE_SINK_CREATED_NOT_A_CASE_RESULT")
            }
            val bytes = (header.toString() + "\n").encodeToByteArray()
            writeNewForced(directory.resolve("PROBE-PROVENANCE.json"), bytes)
            return PhysicalProbeEvidence(directory, suite, sha256Bytes(bytes))
        }
    }
}

private fun writeNewForced(path: Path, bytes: ByteArray) {
    FileChannel.open(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use { channel ->
        val buffer = ByteBuffer.wrap(bytes)
        while (buffer.hasRemaining()) channel.write(buffer)
        channel.force(true)
    }
    forceDirectory(path.parent)
}

private fun forceDirectory(path: Path) {
    FileChannel.open(path, StandardOpenOption.READ).use { it.force(true) }
}

internal fun CapturedEvent.json(): JsonElement = buildJsonObject {
    put("path", relativePath); put("sha256", sha256)
}
