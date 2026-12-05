package com.ukkera.pos.independentqa.physicalobservation

import com.ukkera.pos.database.LocalMasterEndpoint
import com.ukkera.pos.database.LookupReply
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.database.ReadFailure
import com.ukkera.pos.database.ReadReply
import com.ukkera.pos.database.ReadRequest
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import java.util.Base64
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

public sealed interface IndependentReadCapture<out T> {
    /** T can itself be NotAvailable/NotConfigured; a decoded body is NOT a positive/empty fact. */
    public data class Decoded<T>(
        public val value: T,
        public val branchRevision: Revision,
        public val observedAt: UtcInstant,
        public val event: CapturedEvent,
    ) : IndependentReadCapture<T>
    public data class Unavailable(public val reason: ReadFailure,
        public val event: CapturedEvent) : IndependentReadCapture<Nothing>
    public data class Undecodable(public val exceptionClass: String,
        public val event: CapturedEvent) : IndependentReadCapture<Nothing>
    public data class Unprojectable(public val exceptionClass: String,
        public val event: CapturedEvent) : IndependentReadCapture<Nothing>
}

/**
 * This accepts the final concrete production endpoint (its constructor is internal to production),
 * never a caller-defined implementation of LocalMasterClient. The separately supplied real host
 * owns it. Current credentials are obtained by real authentication; they are neither created,
 * logged, serialized, refreshed nor replaced here. A label is provenance, not an actor claim.
 * Host closure/reopen, lifecycle, native capture and UI publication stay with their actual owners.
 */
public class ProductionEndpointProbe(
    private val endpoint: LocalMasterEndpoint,
    private val credentials: LocalGatewayCredentials,
    private val evidence: PhysicalProbeEvidence,
    private val connectionAlias: String,
) {
    init { require(connectionAlias.matches(Regex("[A-Za-z0-9_.-]{1,96}"))) }

    /**
     * originalRequest must already be durably staged by the real initiating application.
     * stagingReference merely locates that nonsecret evidence; its hash is NOT proof of custody.
     * No automatic retry, new operation ID, semantic digest reconstruction or physical prompt.
     * A returned Recorded (even committed=true) is never the sole financial oracle.
     */
    public suspend fun executeOriginal(selection: FrozenObservationSelection,
        originalRequest: MutationRequest, stagingReference: LocalEvidenceReference): MutationReply {
        val begin = evidence.record(selection, "R-COMMAND", "CALL_BEGIN", buildJsonObject {
            put("connection_alias", connectionAlias)
            put("operation_id", originalRequest.operationId.value)
            put("command", originalRequest.command.name); put("version", originalRequest.command.version)
            put("wire_payload_sha256", sha256Bytes(originalRequest.payload.copyBytes()))
            put("wire_payload_bytes", originalRequest.payload.size)
            put("digest_meaning", "WIRE_BYTES_NOT_OPERATION_SEMANTIC_DIGEST")
            put("action_approval_selector_present", originalRequest.actionApprovalId != null)
            put("caller_staging_reference", stagingReference.checkedJson())
        })
        val reply = call(selection, "R-COMMAND", begin) { endpoint.execute(credentials, originalRequest) }
        evidence.record(selection, "R-COMMAND", "MUTATION_REPLY_CORROBORATION_ONLY", buildJsonObject {
            put("call_begin", begin.json()); put("connection_alias", connectionAlias)
            put("reply", mutationSummary(reply))
        })
        return reply
    }

    /** The exact original identity comes from production client custody, not a raw-body hash here. */
    public suspend fun lookupOriginal(selection: FrozenObservationSelection,
        originalIdentity: OperationIdentity): LookupReply {
        val begin = evidence.record(selection, "R-LOOKUP", "CALL_BEGIN", buildJsonObject {
            put("connection_alias", connectionAlias)
            put("branch_id", originalIdentity.branchId.value)
            put("operation_id", originalIdentity.operationId.value)
            put("original_actor_id", originalIdentity.originalActorId.value)
            put("semantic_digest_version", originalIdentity.semanticDigestVersion)
            put("semantic_sha256", originalIdentity.semanticSha256)
        })
        val reply = call(selection, "R-LOOKUP", begin) { endpoint.lookup(credentials, originalIdentity) }
        evidence.record(selection, "R-LOOKUP", "LOOKUP_REPLY", buildJsonObject {
            put("call_begin", begin.json()); put("connection_alias", connectionAlias)
            when (reply) {
                is LookupReply.Found -> { put("kind", "FOUND"); put("recorded", mutationSummary(reply.result)) }
                is LookupReply.AbsentAtCurrentWriter -> {
                    put("kind", "ABSENT_AT_CURRENT_WRITER"); put("operation_id", reply.operationId.value)
                }
                is LookupReply.Deferred -> {
                    put("kind", "DEFERRED"); put("operation_id", reply.operationId.value); put("reason", reply.reason.name)
                }
                is LookupReply.IdentityConflict -> {
                    put("kind", "IDENTITY_CONFLICT"); put("operation_id", reply.operationId.value)
                }
            }
            put("interpretation", "EXACT_REPLY_NOT_NEW_ACTION_OR_UNIVERSAL_ABSENCE_AUTHORITY")
        })
        return reply
    }

    /** Only the closed business-read adapters in this library can request captured payloads. */
    internal suspend fun <T> read(selection: FrozenObservationSelection, route: String,
        request: ReadRequest, decode: (StoredBytes) -> T,
        project: (T) -> JsonElement): IndependentReadCapture<T> {
        val begin = evidence.record(selection, route, "READ_BEGIN", buildJsonObject {
            put("connection_alias", connectionAlias)
            put("query", request.query.name); put("version", request.query.version)
            put("query_payload_sha256", sha256Bytes(request.payload.copyBytes()))
            // Closed synthetic business query, never an authentication request.
            put("query_payload_base64", Base64.getEncoder().encodeToString(request.payload.copyBytes()))
        })
        val reply = call(selection, route, begin) { endpoint.read(credentials, request) }
        return when (reply) {
            is ReadReply.Unavailable -> {
                val event = evidence.record(selection, route, "READ_UNAVAILABLE", buildJsonObject {
                    put("call_begin", begin.json()); put("connection_alias", connectionAlias)
                    put("reason", reply.reason.name); put("is_zero_or_absence_proof", false)
                })
                IndependentReadCapture.Unavailable(reply.reason, event)
            }
            is ReadReply.Data -> {
                // Save envelope metadata even if decoding fails. Do NOT persist the raw reply:
                // an unexpected/malformed reply could contain credentials. Only the closed DTO
                // projection below is retained. No Throwable.message or terminal transcripts.
                val bytes = reply.payload.copyBytes()
                val envelope = evidence.record(selection, route, "INDEPENDENT_READ_WIRE", buildJsonObject {
                    put("call_begin", begin.json()); put("connection_alias", connectionAlias)
                    put("branch_revision", reply.branchRevision.value.toString())
                    put("observed_at", reply.observedAt.canonicalString())
                    put("wire_payload_sha256", sha256Bytes(bytes))
                    put("wire_payload_bytes", bytes.size)
                    put("raw_reply_persisted", false)
                    put("interpretation", "AUTHORIZED_READ_BODY_NOT_AUTOMATIC_PRESENCE_OR_ABSENCE")
                })
                val value = try {
                    decode(reply.payload)
                } catch (cancelled: CancellationException) {
                    recordCallerFailure(selection, route, envelope, cancelled, "DECODER_CANCELLED")
                    throw cancelled
                } catch (failure: Exception) {
                    val event = recordCallerFailure(selection, route, envelope, failure, "READ_DECODER_ERROR")
                    return IndependentReadCapture.Undecodable(failure.javaClass.name, event)
                }
                val projected = try {
                    project(value)
                } catch (cancelled: CancellationException) {
                    recordCallerFailure(selection, route, envelope, cancelled, "PROJECTION_CANCELLED")
                    throw cancelled
                } catch (failure: Exception) {
                    val event = recordCallerFailure(selection, route, envelope, failure, "READ_PROJECTION_ERROR")
                    return IndependentReadCapture.Unprojectable(failure.javaClass.name, event)
                }
                val decoded = evidence.record(selection, route, "PRODUCTION_CODEC_DECODED", buildJsonObject {
                    put("wire_event", envelope.json())
                    put("decoded_public_projection", projected)
                    put("meaning", "DECODED_NOT_A_FINANCIAL_VERDICT")
                })
                IndependentReadCapture.Decoded(value, reply.branchRevision, reply.observedAt, decoded)
            }
        }
    }

    internal fun paginationEvent(selection: FrozenObservationSelection, route: String,
        details: JsonObject): CapturedEvent = evidence.record(selection, route, "PAGINATION_STOP", details)

    private suspend fun <T> call(selection: FrozenObservationSelection, route: String,
        begin: CapturedEvent, action: suspend () -> T): T = try {
        action()
    } catch (cancelled: CancellationException) {
        recordCallerFailure(selection, route, begin, cancelled, "CALLER_CANCELLED_OUTCOME_NOT_INFERRED")
        throw cancelled
    } catch (failure: Exception) {
        recordCallerFailure(selection, route, begin, failure, "CALL_FAILED_OUTCOME_NOT_INFERRED")
        throw failure
    }

    private fun recordCallerFailure(selection: FrozenObservationSelection, route: String,
        preceding: CapturedEvent, failure: Exception, kind: String): CapturedEvent = try {
        evidence.record(selection, route, kind, buildJsonObject {
            put("preceding_event", preceding.json()); put("connection_alias", connectionAlias)
            put("exception_class", failure.javaClass.name)
            put("financial_outcome", "NOT_INFERRED_RETAIN_ORIGINAL_IDENTITY")
        })
    } catch (evidenceFailure: Exception) {
        // Preserve cancellation/original failure even if its final evidence write failed. A
        // partial new file remains in the packet; never repair it or redispatch the command.
        failure.addSuppressed(evidenceFailure)
        throw failure
    }
}

private fun mutationSummary(reply: MutationReply): JsonObject = buildJsonObject {
    when (reply) {
        is MutationReply.Recorded -> {
            put("kind", "RECORDED"); put("operation_id", reply.operationId.value)
            put("original_actor_id", reply.originalActorId.value)
            put("committed", reply.committed); put("code", reply.code); put("replayed", reply.replayed)
            put("authority_epoch", reply.authorityEpoch.value.toString())
            put("sequence", reply.sequence.value.toString()); put("recorded_at", reply.recordedAt.canonicalString())
            put("result_wire_sha256", sha256Bytes(reply.result.copyBytes()))
            // Never serialize the certificate or treat its presence as an instruction/witness.
            put("physical_start_object_present", reply.physicalStart != null)
        }
        is MutationReply.Deferred -> {
            put("kind", "DEFERRED"); put("operation_id", reply.operationId.value); put("reason", reply.reason.name)
        }
        is MutationReply.IdentityConflict -> {
            put("kind", "IDENTITY_CONFLICT"); put("operation_id", reply.operationId.value)
        }
    }
}
