package com.ukkera.pos.database

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.ceil

/**
 * Machine-readable local capacity/load qualification report (#38, #198, #471).
 * Keeps exercised boundaries, workload mixes, dataset profiles, exact percentiles (p50/p95/p99/max),
 * reconciliation status, and separately tracked device/Central states explicit so empty or mismatched
 * metrics fail reporting validation.
 */
@Serializable
public data class LocalCapacityPercentileSummary(
    public val count: Int,
    public val p50Ms: Double,
    public val p95Ms: Double,
    public val p99Ms: Double,
    public val maxMs: Double,
)

@Serializable
public data class LocalCapacityMetricEntry(
    public val gateId: String,
    public val boundary: String,
    public val workloadMix: Map<String, Int>,
    public val datasetProfile: String,
    public val skuCount: Int,
    public val journalEventsRecorded: Long,
    public val journalEventsPerTransaction: Double?,
    public val summary: LocalCapacityPercentileSummary,
    public val provisionalTargetP95Ms: Double?,
    public val provisionalTargetP99Ms: Double?,
    public val withinProvisionalTarget: Boolean?,
    public val reconciliationExact: Boolean,
)

@Serializable
public data class LocalCapacityEnvironment(
    public val osName: String,
    public val osArch: String,
    public val runtimeName: String,
    public val buildMode: String,
    public val executionClass: String,
)

@Serializable
public data class LocalCapacityDeferredTracking(
    public val deviceHardwareExecution: String = "DEFERRED_TO_ISSUES_63_AND_61",
    public val centralSyncThroughput: String = "HELD_PENDING_CENTRAL_AUTHORIZATION",
)

@Serializable
public data class LocalCapacityQualificationReport(
    public val schemaVersion: Int = 1,
    public val sourceRevision: String,
    public val environment: LocalCapacityEnvironment,
    public val loadMetrics: List<LocalCapacityMetricEntry>,
    public val separateTracking: LocalCapacityDeferredTracking = LocalCapacityDeferredTracking(),
)

public object LocalCapacityQualificationCodec {
    public const val OUTPUT_PREFIX: String = "LOAD_METRICS_JSON="
    private val json: Json = Json { encodeDefaults = true; ignoreUnknownKeys = false }

    public fun summarize(latenciesMs: List<Double>): LocalCapacityPercentileSummary {
        require(latenciesMs.isNotEmpty()) { "capacity.metrics.empty_samples" }
        require(latenciesMs.all { it.isFinite() && it >= 0.0 }) { "capacity.metrics.invalid_latency" }
        val sorted = latenciesMs.sorted()
        fun nearestRank(percentile: Int): Double {
            val rank = ceil((percentile / 100.0) * sorted.size).toInt().coerceIn(1, sorted.size)
            return round2(sorted[rank - 1])
        }
        return LocalCapacityPercentileSummary(
            count = sorted.size,
            p50Ms = nearestRank(50),
            p95Ms = nearestRank(95),
            p99Ms = nearestRank(99),
            maxMs = round2(sorted.last()),
        )
    }

    public fun encode(report: LocalCapacityQualificationReport): String {
        requireValidReport(report)
        return json.encodeToString(report)
    }

    public fun decode(rawJson: String): LocalCapacityQualificationReport {
        val parsed = json.decodeFromString<LocalCapacityQualificationReport>(rawJson)
        requireValidReport(parsed)
        return parsed
    }

    public fun parseAndRequireFromOutput(stdout: String): List<LocalCapacityQualificationReport> {
        val lines = stdout.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith(OUTPUT_PREFIX) }
            .map { it.removePrefix(OUTPUT_PREFIX).trim() }
            .toList()
        require(lines.isNotEmpty()) { "capacity.report.missing_load_metrics_output" }
        return lines.map(::decode)
    }

    public fun requireValidReport(report: LocalCapacityQualificationReport) {
        require(report.schemaVersion == 1) { "capacity.report.unsupported_schema" }
        require(report.sourceRevision.isNotBlank()) { "capacity.report.missing_source_revision" }
        require(report.environment.osName.isNotBlank() && report.environment.osArch.isNotBlank() &&
            report.environment.runtimeName.isNotBlank() && report.environment.buildMode.isNotBlank() &&
            report.environment.executionClass.isNotBlank()) { "capacity.report.incomplete_environment" }
        require(report.loadMetrics.isNotEmpty()) { "capacity.report.empty_load_metrics" }
        require(report.separateTracking.deviceHardwareExecution.isNotBlank() &&
            report.separateTracking.centralSyncThroughput.isNotBlank()) { "capacity.report.missing_separate_tracking" }
        for (entry in report.loadMetrics) {
            require(entry.gateId.isNotBlank() && entry.boundary.isNotBlank() && entry.datasetProfile.isNotBlank()) {
                "capacity.report.missing_metric_identity"
            }
            require(entry.workloadMix.isNotEmpty() && entry.workloadMix.values.all { it > 0 }) {
                "capacity.report.empty_workload_mix"
            }
            require(entry.skuCount >= 0 && entry.journalEventsRecorded >= 0L) {
                "capacity.report.negative_counts"
            }
            val s = entry.summary
            require(s.count > 0 && s.p50Ms.isFinite() && s.p95Ms.isFinite() && s.p99Ms.isFinite() && s.maxMs.isFinite()) {
                "capacity.report.invalid_percentiles"
            }
            require(s.p50Ms >= 0.0 && s.p50Ms <= s.p95Ms && s.p95Ms <= s.p99Ms && s.p99Ms <= s.maxMs) {
                "capacity.report.non_monotonic_percentiles"
            }
            if (entry.provisionalTargetP95Ms != null) {
                require(entry.provisionalTargetP95Ms > 0.0 && entry.withinProvisionalTarget != null) {
                    "capacity.report.incomplete_target_comparison"
                }
            }
            if (entry.provisionalTargetP99Ms != null) {
                require(entry.provisionalTargetP99Ms > 0.0 && entry.withinProvisionalTarget != null) {
                    "capacity.report.incomplete_target_comparison"
                }
            }
            if (entry.provisionalTargetP95Ms == null && entry.provisionalTargetP99Ms == null) {
                require(entry.withinProvisionalTarget == null) {
                    "capacity.report.untargeted_metric_must_not_claim_target_verdict"
                }
            }
            require(entry.reconciliationExact) { "capacity.report.reconciliation_not_exact" }
        }
    }

    private fun round2(value: Double): Double = kotlin.math.round(value * 100.0) / 100.0
}
