package com.ukkera.pos.database

import com.ukkera.pos.recovery.RecoveryAdmissionState
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.serialization.json.Json

internal data class ExpectedPlaintext(
    val pass: NativeHistoryReadPassV2,
    val table: RuntimeHistoryTableV2,
    val rowId: Long,
    val binding: ProtectedLocalBinding,
    val loginKey: String?,
)

internal fun RuntimeHistoryScanner.requireReadmissionSourceFrame(row: RuntimeHistoryRowViewV2) {
    val source = readmissionSource ?: runtimeHistoryMalformed()
    historyShapeV2(source.session === session && source.session.original === original && !pendingOriginalRecovery)
    requireReadmissionSourceFrameV1(row, source.frameId, checkNotNull(original.record.parent), original.recordDigest)
}

internal fun RuntimeHistoryScanner.validateRow(row: RuntimeHistoryRowViewV2, pass: NativeHistoryReadPassV2) {
    if (row.table.application) historyShapeV2(row.text("scope") == scopeKey)
    when (row.table) {
        RuntimeHistoryTableV2.BRANCH -> {
            val branch = row.branch()
            historyShapeV2(branch.assignmentId == coordinates.assignmentId.value && branch.deviceId == coordinates.deviceId.value)
            val recovery = Json.decodeFromString(RecoveryAdmissionState.serializer(), branch.recoveryJson)
            historyShapeV2(recovery.branchId == scope.branchId && Json.encodeToString(RecoveryAdmissionState.serializer(), recovery) == branch.recoveryJson)
            // Constructor checks all bounded identities. Complete source/evidence and
            // resource adjustment provenance is a separate, non-waivable join below.
            val adjustments = recovery.reconciliations.mapNotNull { it.adjustment }
            historyShapeV2(adjustments.map { it.adjustmentId }.distinct().size == adjustments.size)
            for (r in recovery.reconciliations) {
                val adjustment = r.adjustment
                historyShapeV2(r.kind.resourceKind == r.resource.kind && (adjustment == null || adjustment.resource == r.resource) &&
                    r.acknowledgedObligationIds.all { id -> recovery.obligations.any { it.obligationId == id } })
            }
            for (r in recovery.readmissions) historyShapeV2(r.acknowledgedObligationIds.all { id -> recovery.obligations.any { it.obligationId == id } })
            if (recovery.incidentId != null || recovery.obligations.isNotEmpty() || recovery.revision.value != 0L)
                holds += RuntimeHistoryReadHold.RECOVERY_ORIGIN_AND_RESOURCE_CROSSWALKS_UNJOINED
        }
        RuntimeHistoryTableV2.OPERATION -> {
            CommandKey(row.text("command"), row.int("commandVersion")); requireProtocolName(row.text("outcome"))
            UtcInstant.parseCanonical(row.text("committedAt")).also(::requireEvidenceV1Time)
            val bytes = row.bytes("result")
            try { historyShapeV2(sha256(bytes).value == row.text("resultHash")) } finally { bytes.fill(0) }
        }
        RuntimeHistoryTableV2.AGGREGATE -> {
            AggregateKey(row.text("kind"), DomainId(row.text("id"))); requireProtocolName(row.text("schema"))
            val stored = row.bytes("payload")
            val bytes = try {
                StorageBlobCompressionV1.decodeHistoryAggregate(stored)
            } catch (failure: Throwable) {
                stored.fill(0); throw failure
            }
            if (bytes !== stored) stored.fill(0)
            try { historyShapeV2(sha256(bytes).value == row.text("payloadHash")) } finally { bytes.fill(0) }
            // Full startup must join the current stock and food censuses. An earlier-original
            // replay ends before those passes and joins its own selected producer.
            if (earlierTarget == null && row.text("kind") in StockRelationalKindsV2.all)
                holds += RuntimeHistoryReadHold.STOCK_CANONICAL_CODEC_AND_ORIGINAL_PRODUCER_UNJOINED
            if (earlierTarget == null && row.text("kind") in RuntimeHistoricalFoodCurrentState.KINDS)
                holds += RuntimeHistoryReadHold.FOOD_CURRENT_TYPED_CENSUS_WRITER_CLOSURE_UNJOINED
        }
        RuntimeHistoryTableV2.CLAIM -> {
            val claim = row.claim(); ClaimKey(claim.namespace, claim.key)
            if (earlierTarget == null && claim.namespace in RuntimeHistoricalFoodCurrentState.CLAIM_NAMESPACES)
                holds += RuntimeHistoryReadHold.FOOD_CURRENT_TYPED_CENSUS_WRITER_CLOSURE_UNJOINED
        }
        RuntimeHistoryTableV2.JOURNAL -> {
            val bytes = row.bytes("envelope")
            try { historyShapeV2(sha256(bytes).value == row.text("hash")) } finally { bytes.fill(0) }
        }
        RuntimeHistoryTableV2.AUDIT -> {
            UtcInstant.parseCanonical(row.text("recordedAt")).also(::requireEvidenceV1Time)
            val kind = row.text("kind")
            historyShapeV2(kind == "result.supervisor-read" || kind == "native-original.retained" || kind.startsWith("command."))
            if (kind.startsWith("command.")) requireProtocolName(kind.removePrefix("command."))
        }
        RuntimeHistoryTableV2.OUTBOX -> {
            requireProtocolName(row.text("kind")); val bytes = row.bytes("body")
            try { historyShapeV2(sha256(bytes).value == row.text("bodyHash")) } finally { bytes.fill(0) }
        }
        RuntimeHistoryTableV2.JOURNAL_FRAGMENT -> {
            val expectedByteCount = row.number("byteCount")
            val stored = row.bytes("payload")
            val bytes = try {
                StorageBlobCompressionV1.decode(
                    stored,
                    STOCK_JOURNAL_FRAGMENT_BYTES_V2,
                    expectedLength = expectedByteCount.toInt(),
                )
            } catch (_: IllegalStateException) {
                stored.fill(0); historyShapeV2(false); error("unreachable")
            } catch (_: IllegalArgumentException) {
                stored.fill(0); historyShapeV2(false); error("unreachable")
            }
            if (bytes !== stored) stored.fill(0)
            try {
                historyShapeV2(bytes.size.toLong() == expectedByteCount && sha256(bytes).value == row.text("payloadHash"))
            } finally {
                bytes.fill(0)
            }
        }
        RuntimeHistoryTableV2.HEAD -> row.head().also {
            historyShapeV2(it.scope == scopeKey && it.storageId == coordinates.storageInstanceId.value &&
                it.bindingDigest == allocation.originalNativeBindingDigest.value && it.installationGenesisDigest == originalGenesis.value)
        }
        RuntimeHistoryTableV2.EVENT -> {
            // These exact consumers decode the row header and check its
            // original scope, installation and native identity themselves.
            if (pass != NativeHistoryReadPassV2.LINEAGE_EVENT && pass != NativeHistoryReadPassV2.EVENTS &&
                pass != NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENTS) {
                val value = row.event()
                try { requireHeaderOriginal(RuntimeHistoryCodecV2.decodeHeader(value.header)) }
                finally { value.header.fill(0) }
            }
        }
        RuntimeHistoryTableV2.ROW_VERSION -> { val value = row.version(); value.key.fill(0) }
        RuntimeHistoryTableV2.ROW_TIP -> { val value = row.tip(); value.key.fill(0) }
        RuntimeHistoryTableV2.CHUNK -> {
            val value = row.chunk()
            try { historyShapeV2(RuntimeHistoryCodecV2.chunkDigest(value.sequence, value.ordinal, value.bytes).value == value.digest) }
            finally { value.bytes.fill(0) }
        }
        RuntimeHistoryTableV2.STATE_NODE -> {
            val stored = row.bytes("bytes")
            val bytes = try {
                StorageBlobCompressionV1.decodeStateTreeNode(stored, RuntimeHistoryProfileV2.MAX_CHUNK_BYTES)
            } catch (_: RuntimeStateTreeRejectedV1) {
                stored.fill(0); historyShapeV2(false); error("unreachable")
            }
            if (bytes !== stored) stored.fill(0)
            try { historyShapeV2(sha256(bytes).value == row.text("digest")) }
            finally { bytes.fill(0) }
        }
        RuntimeHistoryTableV2.ORDINARY_COMMIT_WITNESS ->
            historyShapeV2(row.number("singleton") == 1L &&
                row.number("sequence") in 1L..checkNotNull(head).sequence)
        RuntimeHistoryTableV2.WRITE_FRAME -> requireReadmissionSourceFrame(row)
        RuntimeHistoryTableV2.CAPTURE -> historyShapeV2(false)
        else -> {
            if (row.table in RuntimeHistoryScanner.STOCK_TABLES) {
                validateStockSelectors(row)
                if (earlierTarget == null)
                    holds += RuntimeHistoryReadHold.STOCK_CANONICAL_CODEC_AND_ORIGINAL_PRODUCER_UNJOINED
            } else historyShapeV2(row.table.protectedTable != null)
        }
    }
}

/**
 * All scalar selectors of EVERY physical index row are decoded before any filtered
 * crosswalk, including invalid BLOB keys/empty-vs-NULL distinctions. This is a structural
 * projection check, not the missing authoritative payload/producer reconstruction.
 */
internal fun validateStockSelectors(row: RuntimeHistoryRowViewV2) { row.runtimeStockIndex() }

internal fun RuntimeHistoryScanner.expectedPlaintext(
    row: RuntimeHistoryRowViewV2,
    pass: NativeHistoryReadPassV2,
): ExpectedPlaintext {
    historyShapeV2(row.text("scope") == scopeKey && row.text("keyId") == coordinates.storageKeyId.value)
    fun id(name: String): DomainId = DomainId(row.text(name))
    val key = when (row.table) {
        RuntimeHistoryTableV2.ACCOUNT -> ProtectedLocalRecordKey.Account(scope, id("actorId"))
        RuntimeHistoryTableV2.POLICY -> ProtectedLocalRecordKey.EffectivePolicy(scope, id("actorId"))
        RuntimeHistoryTableV2.ADMISSION -> ProtectedLocalRecordKey.Admission(scope, id("deviceId"))
        RuntimeHistoryTableV2.THROTTLE -> {
            val dimension = row.text("dimensionKey")
            val selector = if (dimension == "account") ThrottleDimension.Account else {
                historyShapeV2(dimension.startsWith("device:") && dimension.length == 43)
                ThrottleDimension.Device(DomainId(dimension.substring(7)))
            }
            ProtectedLocalRecordKey.Throttle(ThrottleKey(scope, id("actorId"), selector))
        }
        RuntimeHistoryTableV2.ACCESS -> ProtectedLocalRecordKey.SessionIssuance(scope, id("sessionId"))
        RuntimeHistoryTableV2.CONFIGURATION -> ProtectedLocalRecordKey.AuthConfiguration(scope, id("actorId"))
        RuntimeHistoryTableV2.REFRESH -> ProtectedLocalRecordKey.RefreshIssuance(scope, id("sessionId"))
        RuntimeHistoryTableV2.AUTH_EVENT -> ProtectedLocalRecordKey.AuthEvent(scope, id("eventId"))
        RuntimeHistoryTableV2.ARCHIVE -> ProtectedLocalRecordKey.SessionArchive(scope, id("sessionId"))
        RuntimeHistoryTableV2.APPROVAL -> ProtectedLocalRecordKey.ActionApproval(scope, id("approvalId"))
        else -> runtimeHistoryMalformed()
    }
    return ExpectedPlaintext(pass, row.table, row.rowId, ProtectedLocalBinding(key, Revision(row.number("revision"))),
        if (row.table == RuntimeHistoryTableV2.CONFIGURATION) row.text("loginKey") else null)
}

internal fun RuntimeHistoryScanner.decodeProtected(expected: ExpectedPlaintext, bytes: ByteArray): Any {
    val binding = expected.binding
    return when (expected.table) {
        RuntimeHistoryTableV2.ACCOUNT -> ProtectedLocalSecurityCodec.decodeAccount(binding, bytes).also { account ->
            historyShapeV2(account.state.scope == scope)
            account.credential?.let { historyShapeV2(it.pepperReference.keyId == coordinates.pepperKeyId) }
        }
        RuntimeHistoryTableV2.POLICY -> LocalEffectivePolicyCodec.decodePolicy(binding, bytes)
        RuntimeHistoryTableV2.ADMISSION -> ProtectedLocalSecurityCodec.decodeAdmission(binding, bytes)
        RuntimeHistoryTableV2.THROTTLE -> ProtectedLocalSecurityCodec.decodeThrottle(binding, bytes)
        RuntimeHistoryTableV2.ACCESS -> ProtectedLocalSecurityCodec.decodeIssuance(binding, bytes)
        RuntimeHistoryTableV2.CONFIGURATION -> LocalAuthenticationCodec.decodeConfiguration(binding, bytes).also {
            historyShapeV2(it.loginKey == expected.loginKey)
        }
        RuntimeHistoryTableV2.REFRESH -> LocalAuthenticationCodec.decodeRefresh(binding, bytes)
        RuntimeHistoryTableV2.AUTH_EVENT -> {
            if (binding.key == ProtectedLocalRecordKey.AuthEvent(scope, coordinates.installationId)) {
                val receipt = LocalBranchInstallationCodecV2.decodeEvent(binding, bytes)
                if (observedFirstChild == null) {
                    historyShapeV2(pendingOriginalRecovery && expected.pass == NativeHistoryReadPassV2.CENSUS &&
                        binding.revision == Revision(0) && receipt.genesis == originalGenesis)
                    val r = receipt.core
                    observedFirstChild = LocalInstallationCompletedChildFactsV2(r.allocation.digest,
                        r.definitionDigest, r.originalRequestId, r.issuedAttemptId, r.attemptSequence,
                        receipt.genesis, receipt.digest, requireNotNull(native.pending).child.historyDigest, r.authorityEpoch)
                }
                historyShapeV2(receipt.genesis == firstChild.installationGenesisDigest && receipt.digest == firstChild.receiptDigest)
                native.receipt?.let { historyShapeV2(it.digest == receipt.digest) }
                receipt
            } else LocalAuthenticationCodec.decodeEvent(binding, bytes).also { historyShapeV2(it.kind != LocalAuthEventKind.BRANCH_INSTALLED) }
        }
        RuntimeHistoryTableV2.ARCHIVE -> LocalAuthenticationCodec.decodeArchive(binding, bytes)
        RuntimeHistoryTableV2.APPROVAL -> LocalActionApprovalCodec.decode(binding, bytes).also { value ->
            val record = value.record
            historyShapeV2(record.requirement.scope == scope && value.confirmationDigest ==
                LocalActionApprovalCodec.confirmationDigest(record.requestorId, record.requestorPolicyRevision, record.requirement))
            if (record.revision.value == 1L) historyShapeV2(value.hasApproverIncarnation)
        }
        else -> runtimeHistoryMalformed()
    }
}

internal fun RuntimeHistoryScanner.recordOriginalProtectedSeed(expected: ExpectedPlaintext, bytes: ByteArray, value: Any) {
    historyShapeV2(expected.binding.revision == Revision(0))
    val name = when (value) {
        is ProtectedLocalAccount -> {
            val state = value.state
            historyShapeV2(state.scope == scope && state.actorId == coordinates.firstActorId && state.enabled &&
                state.revision == Revision(0) && state.generation.value == 0L && state.sessions.isEmpty() &&
                value.credentialRevision == Revision(0) && value.credential != null)
            "account"
        }
        is ActivatedLocalPolicy -> { historyShapeV2(value.actorId == coordinates.firstActorId); "policy" }
        is LocalAuthConfiguration -> { historyShapeV2(value.actorId == coordinates.firstActorId); "configuration" }
        is LocalDeviceAdmission -> { historyShapeV2(value.deviceId == coordinates.deviceId && value.admitted); "admission" }
        is PersistentThrottleState -> {
            historyShapeV2(value.key.scope == scope && value.key.actorId == coordinates.firstActorId && value.failures == 0 &&
                value.remainingDelayMillis == 0L && value.activeAttempt == null)
            when (val dimension = value.key.dimension) {
                ThrottleDimension.Account -> "accountThrottle"
                is ThrottleDimension.Device -> { historyShapeV2(dimension.deviceId == coordinates.deviceId); "deviceThrottle" }
            }
        }
        is LocalBranchInstallationReceiptV2 -> "receipt"
        else -> runtimeHistoryMalformed()
    }
    historyShapeV2(originalSeedDigests.put(name, sha256(bytes)) == null)
}

internal fun RuntimeHistoryScanner.requireOriginalSeeds(receipt: LocalBranchInstallationReceiptV2) {
    val seed = receipt.core.seeds
    val expected = mapOf("account" to seed.account, "policy" to seed.policy, "configuration" to seed.configuration,
        "admission" to seed.admission, "accountThrottle" to seed.accountThrottle, "deviceThrottle" to seed.deviceThrottle)
    historyShapeV2(originalSeedDigests.keys == expected.keys + "receipt")
    for ((key, digest) in expected) historyShapeV2(originalSeedDigests[key] == digest)
    val encoded = LocalBranchInstallationCodecV2.encodeEvent(receipt)
    try { historyShapeV2(originalSeedDigests["receipt"] == sha256(encoded) && encoded.contentEquals(requireNotNull(originalReceiptBytes))) }
    finally { encoded.fill(0) }
    val branch = requireNotNull(c1Branch)
    val recovery = RoomBranchInstallationStorage.recoveryJson(scope)
    historyShapeV2(branch.scope == scopeKey && branch.assignmentId == coordinates.assignmentId.value &&
        branch.deviceId == coordinates.deviceId.value && branch.epoch == definition.definition.authorityEpoch.value && branch.revision == 0L &&
        branch.sequence == 0L && branch.journalHash == receipt.genesis.value && branch.writable && branch.recoveryJson == recovery)
    val raw = recovery.encodeToByteArray(throwOnInvalidSequence = true)
    try { historyShapeV2(sha256(raw) == seed.recoveryState) } finally { raw.fill(0) }
    historyShapeV2(firstEventDigest == firstChild.historyDigest)
}

internal fun RuntimeHistoryScanner.captureOriginalAuthenticationCensus(value: Any, bytes: ByteArray) {
    when (value) {
        is ProtectedLocalAccount -> if (value.state.actorId == coordinates.firstActorId) {
            historyShapeV2(censusOriginalAccountDigest == null); censusOriginalAccountDigest = sha256(bytes)
            if (!session.hasChronologicalAccountImageTraversal) {
                historyShapeV2(censusOriginalAccount == null); censusOriginalAccount = value
            }
        }
        is ActivatedLocalPolicy -> if (value.actorId == coordinates.firstActorId) {
            historyShapeV2(censusOriginalPolicy == null); censusOriginalPolicy = value
        }
        is LocalDeviceAdmission -> if (value.deviceId == coordinates.deviceId) {
            historyShapeV2(censusOriginalAdmission == null); censusOriginalAdmission = value
            if (!value.admitted) holds += RuntimeHistoryReadHold.ORIGINAL_COHOST_DEVICE_REVOKED
        }
        is LocalAuthConfiguration -> if (value.actorId == coordinates.firstActorId) {
            historyShapeV2(censusOriginalConfiguration == null); censusOriginalConfiguration = value
        }
        is PersistentThrottleState -> if (value.key.actorId == coordinates.firstActorId) when (value.key.dimension) {
            ThrottleDimension.Account -> { historyShapeV2(censusOriginalAccountThrottle == null); censusOriginalAccountThrottle = value }
            ThrottleDimension.Device(coordinates.deviceId) -> { historyShapeV2(censusOriginalDeviceThrottle == null); censusOriginalDeviceThrottle = value }
            else -> Unit
        }
    }
}

internal fun RuntimeHistoryScanner.captureHeldSourceCensusPlaintext(value: Any) {
    if (earlierTarget != null || pendingOriginalRecovery || heldSnapshotOverflow) return
    when (value) {
        is ProtectedLocalAccount -> if (heldAccounts.size < 1024) heldAccounts[value.state.actorId] = value else heldSnapshotOverflow = true
        is LocalAuthConfiguration -> if (heldConfigurationsByLogin.size < 1024) heldConfigurationsByLogin[value.loginKey] = value else heldSnapshotOverflow = true
        is ActivatedLocalPolicy -> if (heldPolicies.size < 1024) heldPolicies[value.actorId] = value else heldSnapshotOverflow = true
        is LocalDeviceAdmission -> if (heldAdmissions.size < 1024) heldAdmissions[value.deviceId] = value else heldSnapshotOverflow = true
        is PersistentThrottleState -> if (heldThrottles.size < 2048) heldThrottles[value.key] = value else heldSnapshotOverflow = true
        is LocalAccessIssuance -> if (heldAccessIssuances.size < 2048) heldAccessIssuances[value.sessionId] = value else heldSnapshotOverflow = true
    }
}

internal fun RuntimeHistoryScanner.consumeCensus(item: RuntimeHistoryReadItem.Row) {
    val row = item.row
    historyShapeV2(expectedRoots[rootAt].second == row.table)
    censusRowId?.let { historyShapeV2(row.rowId > it) }; censusRowId = row.rowId
    census[row.table.ordinal] = addCount(count(row.table))
    censusBytes = historyAddV2(censusBytes, item.encodedBytes, RuntimeHistoryProfileV2.MAX_DATASET_BYTES)
    when (row.table) {
        RuntimeHistoryTableV2.BRANCH -> { historyShapeV2(currentBranch == null); currentBranch = row.branch() }
        RuntimeHistoryTableV2.HEAD -> { historyShapeV2(head == null); head = row.head() }
        RuntimeHistoryTableV2.AGGREGATE -> {
            val kind = row.text("kind")
            if (kind == RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND)
                censusReceiptEvents = addCount(censusReceiptEvents)
            if (earlierTarget == null && !pendingOriginalRecovery && !heldSnapshotOverflow &&
                kind in HELD_PURCHASING_AGGREGATE_KINDS
            ) {
                if (heldPurchasingAggregates.size < 1024) {
                    val key = AggregateKey(kind, DomainId(row.text("id")))
                    val storedPayload = row.bytes("payload")
                    val payloadBytes = try { StorageBlobCompressionV1.decodeHistoryAggregate(storedPayload) }
                    catch (failure: Throwable) { storedPayload.fill(0); throw failure }
                    if (payloadBytes !== storedPayload) storedPayload.fill(0)
                    val stored = try {
                        StoredAggregate(key, Revision(row.number("revision")), row.text("schema"),
                            StoredBytes(payloadBytes), PayloadDigest(row.text("payloadHash")))
                    } finally { payloadBytes.fill(0) }
                    heldPurchasingAggregates[key] = stored
                } else heldSnapshotOverflow = true
            }
        }
        RuntimeHistoryTableV2.CLAIM -> {
            if (earlierTarget == null && !pendingOriginalRecovery && !heldSnapshotOverflow) {
                val claim = row.claim()
                if (claim.namespace in HELD_PURCHASING_CLAIM_NAMESPACES) {
                    if (heldPurchasingClaims.size < 4096) heldPurchasingClaims[ClaimKey(claim.namespace, claim.key)] = DomainId(claim.ownerId)
                    else heldSnapshotOverflow = true
                }
            }
        }
        RuntimeHistoryTableV2.WRITE_FRAME -> requireReadmissionSourceFrame(row)
        RuntimeHistoryTableV2.CAPTURE -> historyShapeV2(false)
        else -> Unit
    }
}

internal fun RuntimeHistoryScanner.requirePass(pass: NativeHistoryReadPassV2) {
    val root = expectedRoots[rootAt].first
    val allowed = when (root) {
        NativeHistoryReadPassV2.CENSUS -> pass == root
        NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENTS -> pass == root ||
            pass == NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENT_MUTATIONS ||
            pass == NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENT_IMAGE || pass == NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENT_CHUNKS
        NativeHistoryReadPassV2.EVENTS -> pass == root || pass == NativeHistoryReadPassV2.EVENT_MUTATIONS ||
            pass == NativeHistoryReadPassV2.EVENT_CHUNKS
        NativeHistoryReadPassV2.LINEAGE -> pass == root || pass == NativeHistoryReadPassV2.LINEAGE_EVENT ||
            pass == NativeHistoryReadPassV2.LINEAGE_IMAGE || pass == NativeHistoryReadPassV2.LINEAGE_TIP ||
            pass == NativeHistoryReadPassV2.LINEAGE_CURRENT || pass == NativeHistoryReadPassV2.LINEAGE_EVENT_CHUNKS
        NativeHistoryReadPassV2.COMMANDS -> pass == root || pass == NativeHistoryReadPassV2.COMMAND_OPERATION ||
            pass == NativeHistoryReadPassV2.COMMAND_AUDIT || pass == NativeHistoryReadPassV2.COMMAND_OUTBOX ||
            pass == NativeHistoryReadPassV2.COMMAND_FRAGMENT
        NativeHistoryReadPassV2.STOCK_AGGREGATES -> pass == root || pass == NativeHistoryReadPassV2.STOCK_PROJECTION
        NativeHistoryReadPassV2.STOCK_REVERSE -> pass == root || pass == NativeHistoryReadPassV2.STOCK_REVERSE_AGGREGATE
        NativeHistoryReadPassV2.ACCOUNT_RELATIONS -> pass == root || pass == NativeHistoryReadPassV2.ACCOUNT_POLICY ||
            pass == NativeHistoryReadPassV2.ACCOUNT_CONFIGURATION || pass == NativeHistoryReadPassV2.ACCOUNT_THROTTLES
        NativeHistoryReadPassV2.ACCESS_RELATIONS -> pass == root || pass == NativeHistoryReadPassV2.ACCESS_REFRESH ||
            pass == NativeHistoryReadPassV2.ACCESS_ARCHIVE || pass == NativeHistoryReadPassV2.ACCESS_ACCOUNTS ||
            pass == NativeHistoryReadPassV2.ACCESS_ADMISSIONS || pass == NativeHistoryReadPassV2.ACCESS_CONFIGURATIONS
        NativeHistoryReadPassV2.ARCHIVE_RELATIONS -> pass == root || pass == NativeHistoryReadPassV2.ARCHIVE_ACCESS
        NativeHistoryReadPassV2.APPROVAL_RELATIONS -> pass == root || pass == NativeHistoryReadPassV2.APPROVAL_OPERATIONS
        else -> false
    }
    historyShapeV2(allowed)
}

internal fun RuntimeHistoryScanner.buildHeldFiniteSourceSnapshot(): RuntimeHistoryHeldSourceSnapshot? =
    if (holds == setOf(RuntimeHistoryReadHold.FINITE_PURCHASE_APPROVAL_FINAL_DECISION_UNAVAILABLE) &&
        !heldSnapshotOverflow && cold == null && readmissionSource == null && !pendingOriginalRecovery &&
        native.issuerAcknowledgement != null && native.roleIntent?.role == NativeHistoryDesiredRoleV2.RUN
    ) {
        RuntimeHistoryHeldSourceSnapshot(
            scope = scope, coordinates = coordinates, originalRecordDigest = original.recordDigest,
            accounts = heldAccounts.toMap(), configurationsByLogin = heldConfigurationsByLogin.toMap(),
            policies = heldPolicies.toMap(), admissions = heldAdmissions.toMap(),
            throttles = heldThrottles.toMap(), accessIssuances = heldAccessIssuances.toMap(),
            purchasingAggregates = heldPurchasingAggregates.toMap(), purchasingClaims = heldPurchasingClaims.toMap(),
            purchasingProducers = heldPurchasingProducers.toMap(), committedOperationIds = checkNotNull(business).operationIds(),
        )
    } else null

internal fun RuntimeHistoryScanner.clearSharedTransientState() {
    originalReceiptBytes?.fill(0); originalReceiptBytes = null; originalReceipt = null
    event?.clear(); event = null
    lineage?.clear(); lineage = null
    authenticationReplay?.clear(); authenticationReplay = null
    masterLifecycleEvidence.clear(); masterLifecycleImages.clear()
    policies.clear(); deviceAdmissions.clear(); approvals.clear(); serialPublications.clear()
    protectedFinalRequestKeys.clear()
    branchPolicyUpdateEvents.values.forEach { it.clear() }; branchPolicyUpdateEvents.clear()
    deviceRevocationEvent?.clear(); deviceRevocationEvent = null
    censusOriginalAccount = null; censusOriginalPolicy = null; censusOriginalAdmission = null; censusOriginalConfiguration = null
    censusOriginalAccountDigest = null; censusOriginalAccountThrottle = null; censusOriginalDeviceThrottle = null
    heldAccounts.clear(); heldConfigurationsByLogin.clear(); heldPolicies.clear()
    heldAdmissions.clear(); heldThrottles.clear(); heldAccessIssuances.clear()
    heldPurchasingAggregates.clear(); heldPurchasingClaims.clear(); heldPurchasingProducers.clear(); heldSnapshotOverflow = false
    command?.clear(); command = null
    expectedPlaintext = null; currentBranch = null; c1Branch = null; head = null
    previousEvent = null; previousEventDigest = null; firstEventDigest = null
    originalSeedDigests.clear(); holds.clear(); census.fill(0); liveTips.fill(0)
    observedFirstChild = null; stockAggregate = null; stockIndex = null
    accountRelations = null; accessRelations = null; archiveRelations = null; approvalRelations = null
    coldScanMemory?.memory?.release(lineageHeaders.size * RuntimeHistoryScanner.LINEAGE_HEADER_BYTES)
    lineageHeaders.clear()
}
