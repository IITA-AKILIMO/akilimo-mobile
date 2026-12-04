package com.akilimo.mobile.network.dto

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class RecommendationResponse(
    @param:Json(name = "request_id")
    val requestId: String,

    @param:Json(name = "status")
    val status: String,

    @param:Json(name = "version")
    val version: String,

    @param:Json(name = "data")
    val data: RecommendationData,

    /** Signed PDF download links, or null when the API made no report for this request. */
    @param:Json(name = "report")
    val report: ReportDto? = null,
)

@JsonClass(generateAdapter = true)
data class RecommendationData(
    @param:Json(name = "rec_type")
    val recType: String,

    @param:Json(name = "recommendation")
    val recommendation: String,
)


/**
 * Error body of the AKILIMO API. Laravel validation errors (422) carry only `message` and
 * `errors` (field → messages), so every field is optional.
 */
@JsonClass(generateAdapter = true)
data class ApiErrorResponse(
    @param:Json(name = "error") val error: String? = null,
    @param:Json(name = "status") val status: Int? = null,
    @param:Json(name = "message") val message: String? = null,
    @param:Json(name = "errors") val errors: Map<String, List<String>>? = null,
    /** Machine-readable reason of the account endpoints, e.g. `consent_required` or `email_unverified`. */
    @param:Json(name = "code") val code: String? = null,
    /** True on the 503 the compute call answers when the compute service is down and the request was queued. */
    @param:Json(name = "queued") val queued: Boolean? = null,
    @param:Json(name = "request_id") val requestId: String? = null,
    /** Seconds the API suggests waiting before asking for the result. */
    @param:Json(name = "retry_after") val retryAfter: Int? = null,
) {
    /** True when the API queued the request: [message] is a sentence for the farmer and [requestId] names the request. */
    val isQueued: Boolean
        get() = queued == true && !requestId.isNullOrBlank()

    /**
     * True when the API refused the farm location as outside the supported area: either with the machine code
     * `outside_coverage` (HTTP 400), or as a validation error on the farm's latitude (HTTP 422).
     */
    val isOutsideCoverage: Boolean
        get() = code == OUTSIDE_COVERAGE_CODE ||
            errors.orEmpty().keys.any { it.endsWith("farmInformation.map_lat") }

    companion object {
        const val OUTSIDE_COVERAGE_CODE = "outside_coverage"
    }
}

/**
 * `GET v1/recommendations/{request_id}`: the compute answer once finished, or a queued / failed notice before that.
 * Everything can be absent, and `data` is `[]` (a JSON array) when empty, so it is kept raw and read through
 * [recType] / [recommendation]; parsing never throws (see [parsePollResponse]).
 */
@JsonClass(generateAdapter = true)
data class RecommendationPollResponse(
    @param:Json(name = "request_id") val requestId: String? = null,
    @param:Json(name = "status") val status: String? = null,
    @param:Json(name = "version") val version: String? = null,
    @param:Json(name = "data") val data: Any? = null,
    @param:Json(name = "report") val report: ReportDto? = null,
    @param:Json(name = "compute_status") val computeStatus: String? = null,
    @param:Json(name = "message") val message: String? = null,
    @param:Json(name = "retry_after") val retryAfter: Int? = null,
) {
    val recType: String? get() = (data as? Map<*, *>)?.get("rec_type") as? String
    val recommendation: String? get() = (data as? Map<*, *>)?.get("recommendation") as? String

    val isCompleted: Boolean
        get() = !recType.isNullOrBlank() && !recommendation.isNullOrBlank() &&
            computeStatus != STATUS_FAILED && status != STATUS_FAILED
    val isFailed: Boolean get() = !isCompleted && (computeStatus == STATUS_FAILED || status == STATUS_FAILED)

    /** The finished answer in the normal compute shape, or null while queued, failed or incomplete. */
    fun toRecommendationResponse(fallbackRequestId: String): RecommendationResponse? {
        if (!isCompleted) return null
        return RecommendationResponse(
            requestId = requestId ?: fallbackRequestId,
            status = status.orEmpty(),
            version = version.orEmpty(),
            data = RecommendationData(recType = recType.orEmpty(), recommendation = recommendation.orEmpty()),
            report = report,
        )
    }

    companion object {
        const val STATUS_FAILED = "failed"
    }
}

/** Parses a poll body; null when it is not JSON of that shape. Never throws. */
fun parsePollResponse(rawBody: String?): RecommendationPollResponse? {
    if (rawBody.isNullOrBlank()) return null
    return runCatching {
        com.squareup.moshi.Moshi.Builder().build().adapter(RecommendationPollResponse::class.java).fromJson(rawBody)
    }.getOrNull()
}
