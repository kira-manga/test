package com.ukkera.pos.qa.authenticationstorage

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.json.*

/** Frozen expectation execution only. Public production types; no provider, Room or verifier. */
object LocalAuthenticationStorageL0 {
    private val observations = mutableListOf<JsonObject>()
    private fun observation(case: String, slice: String, expected: JsonElement, observed: JsonElement,
        okay: Boolean, profile: String? = null) {
        observations += buildJsonObject {
            put("case_id", case); put("slice_id", slice); put("layer", "L0")
            profile?.let { put("profile", it) }
            put("expected", expected); put("observed", observed)
            put("status", if (okay) "PASS_SLICE_ONLY" else "FAIL_SLICE")
        }
    }
    private fun result(block: () -> Unit): String = try {
        block(); "ACCEPTED"
    } catch (_: IllegalArgumentException) { "REJECTED" }
    private fun JsonObject.text(name: String) = getValue(name).jsonPrimitive.content
    private fun JsonObject.number(name: String) = getValue(name).jsonPrimitive.long
    private fun scope(f: JsonObject) = BranchScope(DomainId(f.text("organization")),
        DomainId(f.text("company")), DomainId(f.text("branch")))
    private fun key(wire: String, f: JsonObject): ProtectedLocalRecordKey {
        val scope = scope(f); val actor = DomainId(f.text("actor")); val device = DomainId(f.text("device"))
        val session = DomainId(f.text("session"))
        return when (wire) {
            "account" -> ProtectedLocalRecordKey.Account(scope, actor)
            "effective_policy" -> ProtectedLocalRecordKey.EffectivePolicy(scope, actor)
            "admission" -> ProtectedLocalRecordKey.Admission(scope, device)
            "throttle" -> ProtectedLocalRecordKey.Throttle(ThrottleKey(scope, actor, ThrottleDimension.Account))
            "local_session_issuance" -> ProtectedLocalRecordKey.SessionIssuance(scope, session)
            "local_auth_configuration" -> ProtectedLocalRecordKey.AuthConfiguration(scope, actor)
            "local_refresh_issuance" -> ProtectedLocalRecordKey.RefreshIssuance(scope, session)
            "local_auth_event" -> ProtectedLocalRecordKey.AuthEvent(scope, DomainId(f.text("event")))
            "local_session_archive" -> ProtectedLocalRecordKey.SessionArchive(scope, session)
            "local_action_approval" -> ProtectedLocalRecordKey.ActionApproval(scope, DomainId(f.text("approval")))
            else -> error("Unregistered frozen profile")
        }
    }
    private fun profileSlices(mapping: JsonObject) {
        val f = mapping.getValue("fixture").jsonObject
        val reference = ProtectedStorageKeyReference(DomainId(f.text("inert_key_reference")))
        val revision = Revision(f.number("protected_revision"))
        val envelope = mapping.getValue("envelope").jsonObject
        val expectedFormat = envelope.getValue("format")
        val expectedAlgorithm = envelope.getValue("algorithm")
        val expectedNonce = envelope.number("nonce_bytes").toInt()
        val expectedTag = envelope.number("tag_bytes").toInt()
        for (entry in mapping.getValue("profiles").jsonArray) {
            val p = entry.jsonObject; val wire = p.text("wire"); val maximum = p.number("maximum_plaintext_bytes").toInt()
            val selected = key(wire, f)
            val expected = buildJsonObject {
                put("wire", wire); put("schema", p.getValue("schema")); put("maximum_plaintext_bytes", maximum)
                put("organization", f.getValue("organization")); put("company", f.getValue("company"))
                put("branch", f.getValue("branch")); put("record_id", p.getValue("record_id"))
                put("dimension", p.getValue("dimension"))
            }
            val actual = buildJsonObject {
                put("wire", selected.table.wireName); put("schema", selected.table.schemaVersion)
                put("maximum_plaintext_bytes", selected.table.maximumPlaintextBytes)
                put("organization", selected.scope.organizationId.value); put("company", selected.scope.companyId.value)
                put("branch", selected.scope.branchId.value); put("record_id", selected.recordId.value)
                put("dimension", (selected as? ProtectedLocalRecordKey.Throttle)?.dimensionKey.orEmpty())
            }
            observation("LATS-21", "existing-profile-key-schema-budget", expected, actual, expected == actual, wire)
            // Revision 17 is retained for ALL profiles. Never substitute immutable revision zero.
            var binding: ProtectedLocalBinding? = null
            val bindingResult = result { binding = ProtectedLocalBinding(selected, revision) }
            observation("LATS-21", "frozen-revision-17-binding", JsonPrimitive("ACCEPTED"),
                JsonPrimitive(bindingResult), bindingResult == "ACCEPTED", wire)
            val original = binding ?: continue
            for (size in listOf(0, maximum, maximum + 1)) {
                val outcome = result { original.requirePlaintextSize(size) }
                val wanted = if (size == maximum) "ACCEPTED" else "REJECTED"
                observation("LATS-22", "plaintext-size-guard-$size", JsonPrimitive(wanted),
                    JsonPrimitive(outcome), outcome == wanted, wire)
            }
            val nonce = ByteArray(expectedNonce)
            val ciphertext = ByteArray(maximum + expectedTag)
            val structuralCarrier = SealedLocalRecord(original, reference, nonce, ciphertext)
            // This is an inert carrier, not an authenticated ciphertext or valid storage payload.
            val expectedEnvelope = buildJsonObject {
                put("format", expectedFormat); put("algorithm", expectedAlgorithm)
                put("nonce_bytes", expectedNonce); put("ciphertext_and_tag_bytes", maximum + expectedTag)
                put("original_carrier_bytes_retained", true)
            }
            val actualEnvelope = buildJsonObject {
                put("format", structuralCarrier.formatVersion); put("algorithm", structuralCarrier.algorithm)
                put("nonce_bytes", structuralCarrier.copyNonce().size)
                put("ciphertext_and_tag_bytes", structuralCarrier.ciphertextAndTagSize)
                put("original_carrier_bytes_retained", structuralCarrier.copyNonce().contentEquals(nonce) &&
                    structuralCarrier.copyCiphertextAndTag().contentEquals(ciphertext))
            }
            observation("LATS-22", "inert-envelope-structure-at-M", expectedEnvelope, actualEnvelope,
                expectedEnvelope == actualEnvelope, wire)
            for (size in envelope.getValue("invalid_nonce_sizes").jsonArray.map { it.jsonPrimitive.int }) {
                val outcome = result { SealedLocalRecord(original, reference, ByteArray(size), ciphertext) }
                observation("LATS-22", "nonce-size-guard-$size", JsonPrimitive("REJECTED"),
                    JsonPrimitive(outcome), outcome == "REJECTED", wire)
            }
            nonce.fill(0); ciphertext.fill(0)
        }
        val deviceKeys = mapping.getValue("throttle_device_dimensions").jsonArray
        for (d in deviceKeys) {
            val device = d.jsonObject
            val actual = ProtectedLocalRecordKey.Throttle(ThrottleKey(scope(f), DomainId(f.text("actor")),
                ThrottleDimension.Device(DomainId(device.text("device"))))).dimensionKey
            observation("LATS-21", "canonical-device-dimension", device.getValue("dimension"),
                JsonPrimitive(actual), actual == device.text("dimension"), "throttle")
        }
        observation("LATS-22", "fixed-tag-size-constant", envelope.getValue("tag_bytes"),
            JsonPrimitive(ProtectedLocalStorageFormat.TAG_BYTES), ProtectedLocalStorageFormat.TAG_BYTES == expectedTag)
    }
    private fun policySlices(mapping: JsonObject) {
        val f = mapping.getValue("fixture").jsonObject
        val policyCases = mapping.getValue("policy_constructor").jsonArray
        for ((index, entry) in policyCases.withIndex()) {
            val c = entry.jsonObject; val tuple = c.getValue("tuple").jsonArray.map { it.jsonPrimitive.long }
            val actual = result { ThrottlePolicy(tuple[0].toInt(), tuple[1], tuple[2], tuple[3]) }
            observation("LATS-10", "policy-constructor-${index + 1}", c.getValue("expected"),
                JsonPrimitive(actual), actual == c.text("expected"))
        }
        val configured = mapping.getValue("p2").jsonArray.map { it.jsonPrimitive.long }
        val p2 = ThrottlePolicy(configured[0].toInt(), configured[1], configured[2], configured[3])
        val accountKey = ThrottleKey(scope(f), DomainId(f.text("actor")), ThrottleDimension.Account)
        val boot = DomainId(f.text("boot"))
        val rows = mapping.getValue("mismatch_chain").jsonArray.map { it.jsonObject }
        var state = PersistentThrottleState(accountKey, Revision(0), 0,
            MonotonicMoment(boot, rows.first().number("completed_at")), 0, null)
        for ((index, row) in rows.withIndex()) {
            val now = MonotonicMoment(boot, row.number("completed_at"))
            val request = DomainId(row.text("request"))
            val reserved = ThrottleReducer.begin(state, request, now, p2) as? ThrottleTransition.Reserved
            val finished = reserved?.let { ThrottleReducer.complete(it.state, request,
                CredentialAttemptOutcome.MISMATCH, now, p2) as? ThrottleCompletionTransition.Completed }
            val wanted = buildJsonObject {
                put("failures", row.getValue("failures")); put("delay", row.getValue("delay")); put("outstanding", false)
            }
            val actual = buildJsonObject {
                put("admitted", reserved != null); put("completed", finished != null)
                finished?.let { put("failures", it.state.failures); put("delay", it.state.remainingDelayMillis)
                    put("outstanding", it.state.activeAttempt != null) }
            }
            val okay = finished != null && finished.state.failures.toLong() == row.number("failures") &&
                finished.state.remainingDelayMillis == row.number("delay") && finished.state.activeAttempt == null
            observation("LATS-04", "pure-mismatch-rule-${index + 1}", wanted, actual, okay)
            if (finished == null) break
            state = finished.state
            if (row.number("delay") > 0) {
                val denied = ThrottleReducer.begin(state, DomainId(row.text("boundary_request")),
                    MonotonicMoment(boot, row.number("earliest_next") - 1), p2)
                val deniedOkay = denied is ThrottleTransition.Blocked && denied.reason == ThrottleDenial.DELAYED &&
                    denied.state.failures.toLong() == row.number("failures") && denied.state.activeAttempt == null
                observation("LATS-04", "pure-boundary-minus-one-${index + 1}", JsonPrimitive("DELAYED_NO_GUESS"),
                    JsonPrimitive(if (deniedOkay) "DELAYED_NO_GUESS" else "OTHER"), deniedOkay)
            }
        }
        val h = mapping.getValue("high_count").jsonObject
        val hp = h.getValue("policy").jsonArray.map { it.jsonPrimitive.long }
        val highPolicy = ThrottlePolicy(hp[0].toInt(), hp[1], hp[2], hp[3])
        val retained = PersistentThrottleState(accountKey, Revision(0), h.number("before_failures").toInt(),
            MonotonicMoment(boot, h.number("last_observed_at")), h.number("retained_delay"), null)
        val now = MonotonicMoment(boot, h.number("next_completion_at")); val request = DomainId(h.text("request"))
        val reserved = ThrottleReducer.begin(retained, request, now, highPolicy) as? ThrottleTransition.Reserved
        val completed = reserved?.let { ThrottleReducer.complete(it.state, request, CredentialAttemptOutcome.MISMATCH,
            now, highPolicy) as? ThrottleCompletionTransition.Completed }
        val expected = buildJsonObject { put("failures", h.getValue("after_failures")); put("delay", h.getValue("after_delay")) }
        val actual = buildJsonObject { completed?.let { put("failures", it.state.failures); put("delay", it.state.remainingDelayMillis) } }
        observation("LATS-10", "pure-high-count-70-to-71", expected, actual, actual == expected)
    }
    @JvmStatic fun main(args: Array<String>) {
        require(args.size == 2)
        val mapping = Json.parseToJsonElement(Files.readString(Path.of(args[0]))).jsonObject
        profileSlices(mapping); policySlices(mapping)
        val report = buildJsonObject {
            put("schema", "local-authentication-storage-l0-observations/v1")
            put("executor", "/root/authentication_storage_executor")
            put("case_execution", "PARTIAL_L0_ONLY_NO_COMPLETE_CASE_PASS")
            put("production_service_execution", false); put("durable_sqlite_execution", false)
            put("installed_verifier_execution", false); put("cryptographic_open_execution", false)
            put("native_or_hardware_qualification", false); put("central_backend", "HELD_NOT_RUN")
            put("observations", JsonArray(observations))
            put("passed_slices", observations.count { it.text("status") == "PASS_SLICE_ONLY" })
            put("failed_slices", observations.count { it.text("status") == "FAIL_SLICE" })
        }
        Files.writeString(Path.of(args[1]), report.toString() + "\n")
        println("LATS_L0_OBSERVATIONS passes=" + observations.count { it.text("status") == "PASS_SLICE_ONLY" } +
            " failures=" + observations.count { it.text("status") == "FAIL_SLICE" } + " full_cases_passed=0")
    }
}
