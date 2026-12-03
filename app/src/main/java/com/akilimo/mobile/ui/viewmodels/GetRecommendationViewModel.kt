package com.akilimo.mobile.ui.viewmodels

import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akilimo.mobile.R
import com.akilimo.mobile.database.AppDatabase
import com.akilimo.mobile.config.AppConfig
import com.akilimo.mobile.network.dto.ReportKind
import com.akilimo.mobile.network.cappedBody
import com.akilimo.mobile.network.logRecommendationFailureEvent
import com.akilimo.mobile.network.reportRecommendationFailure
import com.akilimo.mobile.network.technicalDetail
import io.sentry.SentryLevel
import com.akilimo.mobile.network.dto.downloadLinks
import com.akilimo.mobile.data.AppSettingsDataStore
import com.akilimo.mobile.network.dto.UserFeedBackRequest
import com.akilimo.mobile.enums.EnumServiceType
import com.akilimo.mobile.enums.EnumUseCase
import com.akilimo.mobile.data.account.AccountSessionStore
import com.akilimo.mobile.network.AkilimoApi
import com.akilimo.mobile.network.dto.RecommendationResponse
import com.akilimo.mobile.network.dto.RecommendationPollResponse
import com.akilimo.mobile.network.dto.parsePollResponse
import com.akilimo.mobile.data.PendingRecommendation
import com.akilimo.mobile.network.request.RecommendationRequest
import com.akilimo.mobile.repos.account.SavedAdviceRepo
import com.akilimo.mobile.network.ApiClient
import com.akilimo.mobile.network.parseApiError
import com.akilimo.mobile.repos.AkilimoUserRepo
import com.akilimo.mobile.repos.RecommendationBuilder
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.sentry.Sentry
import kotlinx.coroutines.CancellationException
import com.akilimo.mobile.data.ReadingTextScale
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

@HiltViewModel
class GetRecommendationViewModel @Inject constructor(
    private val userRepo: AkilimoUserRepo,
    private val appSettings: AppSettingsDataStore,
    private val database: AppDatabase,
    private val accountSession: AccountSessionStore,
    private val savedAdvice: SavedAdviceRepo,
    @param:ApplicationContext private val context: Context
) : ViewModel() {

    sealed interface UiState {
        data object Idle : UiState
        data object Loading : UiState
        data class Success(
            val title: String,
            val description: String,
            /** True when the advice was kept in the farmer's account (signed in, consent given). */
            val savedToAccount: Boolean = false,
            /** Absolute download links of the PDF report, by kind; empty when the API made none. */
            val reportLinks: Map<ReportKind, String> = emptyMap(),
        ) : UiState

        /**
         * [messageRes] is resolved by the screen so it follows the in-app locale. [technicalDetail] is the raw
         * failure (HTTP status and path, or the exception), shown small so a farmer can quote it when reporting.
         */
        data class Error(
            @param:StringRes val messageRes: Int,
            val technicalDetail: String? = null,
            val kind: ErrorKind = ErrorKind.UNKNOWN,
            /** The API's error body as sent (JSON or text), shown formatted under the details. */
            val technicalBody: String? = null,
            /** A sentence from the API, already in the farmer's language; shown instead of [messageRes] when set. */
            val messageText: String? = null,
        ) : UiState

        /** The API queued the request (compute service down); [message] is its sentence, or null for the app's own. */
        data class Queued(val message: String? = null) : UiState

        /** Why advice could not be shown; the screen picks a calm icon, title and action for each. */
        enum class ErrorKind { OUTSIDE_COVERAGE, OFFLINE, BUSY, INPUT, PROFILE, NO_ADVICE, UNKNOWN }
    }

    private val _uiState = MutableStateFlow<UiState>(UiState.Idle)
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    /** Reader-chosen text size (1.0 = default), remembered across screens and launches. */
    val textScale: StateFlow<Float> = appSettings.readingTextScaleFlow
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            ReadingTextScale.DEFAULT
        )

    fun setTextScale(scale: Float) {
        viewModelScope.launch { appSettings.setReadingTextScale(scale) }
    }

    /** Whether the reader keeps this screen in landscape; remembered across visits. */
    val landscapeLocked: StateFlow<Boolean> = appSettings.readingLandscapeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    fun setLandscapeLocked(locked: Boolean) {
        viewModelScope.launch { appSettings.setReadingLandscape(locked) }
    }

    private val _feedbackResult = MutableSharedFlow<Boolean>()
    val feedbackResult = _feedbackResult.asSharedFlow()

    /**
     * Fetch once per screen instance. The screen calls this from a LaunchedEffect, which
     * re-runs after rotation; skipping when a request is in flight or already succeeded
     * avoids discarding the result and repeating the network call. Errors can be retried.
     */
    fun fetchRecommendation(useCase: EnumUseCase) {
        val current = _uiState.value
        if (current is UiState.Loading || current is UiState.Success) return
        loadRecommendation(useCase)
    }

    /** Asks for the result of the request queued for [useCase] (the "Check now" button), if one is pending. */
    fun checkQueued(useCase: EnumUseCase) {
        if (_uiState.value is UiState.Loading) return
        loadRecommendation(useCase)
    }

    private fun loadRecommendation(useCase: EnumUseCase) =
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            try {
                // A request queued earlier for this use case is asked for before a new one is sent
                val pending = appSettings.pendingRecommendations().firstOrNull { it.useCase == useCase.name }
                if (pending != null && pollPending(pending, useCase)) return@launch

                val builder = RecommendationBuilder(database, appSettings, useCase)
                val payload = builder.build() ?: run {
                    // The only reason build() returns null is a missing farmer profile
                    _uiState.value = UiState.Error(R.string.error_rec_profile_missing, kind = UiState.ErrorKind.PROFILE)
                    return@launch
                }

                val base = AppConfig.resolveBaseUrlFor(context, EnumServiceType.AKILIMO)
                // A signed-in farmer's token goes along, so the server saves the advice in their account;
                // without one the call is anonymous, exactly as before.
                val client = ApiClient.createService<AkilimoApi>(
                    context,
                    base,
                    bearerToken = { accountSession.token })
                val result = client.computeRecommendations(payload)

                if (result.isSuccessful) {
                    val resp = result.body()
                    _uiState.value = if (resp != null) {
                        UiState.Success(
                            title = resp.data.recType,
                            description = resp.data.recommendation,
                            savedToAccount = keepInAccount(useCase, payload, resp),
                            reportLinks = resp.report.downloadLinks(base),
                        )
                    } else {
                        failure(
                            UiState.ErrorKind.NO_ADVICE,
                            R.string.lbl_no_recommendations_prompt,
                            "HTTP ${result.code()} empty response body",
                            status = result.code(),
                        )
                    }
                } else {
                    // Never show the raw server message: it is English-only and technical
                    // The body can be read once: keep the text for the technical details and parse it for the kind
                    val rawBody = runCatching { result.errorBody()?.string() }.getOrNull()
                    val errorBody = parseApiError(rawBody)
                    if (result.code() == HTTP_UNAVAILABLE && errorBody?.isQueued == true) {
                        // Not an error: the request is queued and the farmer is told by push when it is ready
                        appSettings.addPendingRecommendation(PendingRecommendation(errorBody.requestId.orEmpty(), useCase.name))
                        _uiState.value = UiState.Queued(errorBody.message?.takeIf { it.isNotBlank() })
                        return@launch
                    }
                    val outsideCoverage = errorBody?.isOutsideCoverage == true
                    val codeMessage = errorMessageForCode(errorBody?.code)
                    val kind = if (outsideCoverage) {
                        UiState.ErrorKind.OUTSIDE_COVERAGE
                    } else {
                        errorKindForCode(errorBody?.code) ?: errorKindForHttpCode(result.code())
                    }
                    _uiState.value = failure(
                        kind,
                        if (outsideCoverage) R.string.error_recommendation_outside_coverage
                        else codeMessage ?: errorMessageForHttpCode(result.code()),
                        result.technicalDetail(errorBody),
                        status = result.code(),
                        apiCode = errorBody?.code,
                        body = rawBody?.cappedBody(),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = if (e is IOException) {
                    failure(UiState.ErrorKind.OFFLINE, R.string.error_rec_network, e.technicalDetail(), cause = e)
                } else {
                    failure(UiState.ErrorKind.UNKNOWN, R.string.error_rec_unknown, e.technicalDetail(), cause = e)
                }
            }
        }

    /**
     * Fetches a queued request's result and sets the state. Returns false when the API does not know the request
     * (it is forgotten and a new one is sent); true when the state is set. A network failure keeps the request tracked.
     */
    private suspend fun pollPending(pending: PendingRecommendation, useCase: EnumUseCase): Boolean {
        val base = AppConfig.resolveBaseUrlFor(context, EnumServiceType.AKILIMO)
        val client = ApiClient.createService<AkilimoApi>(context, base, bearerToken = { accountSession.token })
        val result = try {
            client.getRecommendation(pending.requestId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            _uiState.value = failure(UiState.ErrorKind.OFFLINE, R.string.error_rec_network, e.technicalDetail(), cause = e)
            return true
        }
        if (result.code() == HTTP_NOT_FOUND) {
            appSettings.removePendingRecommendation(pending.requestId)
            return false
        }
        val raw = runCatching { (if (result.isSuccessful) result.body() else result.errorBody())?.string() }.getOrNull()
        val poll = parsePollResponse(raw)
        val finished = poll?.toRecommendationResponse(pending.requestId)
        when {
            finished != null -> {
                appSettings.removePendingRecommendation(pending.requestId)
                _uiState.value = UiState.Success(
                    title = finished.data.recType,
                    description = finished.data.recommendation,
                    savedToAccount = keepInAccount(useCase, finished),
                    reportLinks = finished.report.downloadLinks(base),
                )
            }

            poll?.isFailed == true -> {
                appSettings.removePendingRecommendation(pending.requestId)
                _uiState.value = UiState.Error(
                    messageRes = R.string.error_rec_unknown,
                    kind = UiState.ErrorKind.UNKNOWN,
                    messageText = poll.message?.takeIf { it.isNotBlank() },
                )
            }

            result.isSuccessful || poll?.status == STATUS_QUEUED -> _uiState.value = UiState.Queued()
            else -> _uiState.value = failure(
                errorKindForHttpCode(result.code()),
                errorMessageForHttpCode(result.code()),
                result.technicalDetail(),
                status = result.code(),
            )
        }
        return true
    }

    /**
     * Builds the error state and sends a copy to Sentry. The Sentry reference is added to the technical details, so
     * a farmer who reports the problem gives support the exact event. Offline and busy cases are throttled.
     */
    private fun failure(
        kind: UiState.ErrorKind,
        @StringRes messageRes: Int,
        detail: String,
        status: Int? = null,
        apiCode: String? = null,
        cause: Throwable? = null,
        body: String? = null,
    ): UiState.Error {
        val calm = kind != UiState.ErrorKind.UNKNOWN
        val reference = reportRecommendationFailure(
            kind = kind.name.lowercase(),
            detail = detail,
            level = if (calm) SentryLevel.INFO else SentryLevel.ERROR,
            status = status,
            apiCode = apiCode,
            cause = cause,
            throttle = kind == UiState.ErrorKind.OFFLINE || kind == UiState.ErrorKind.BUSY,
            body = body,
        )
        logRecommendationFailureEvent(context, kind.name.lowercase(), status, apiCode)
        val full = if (reference == null) detail else "$detail \u00B7 ref=$reference"
        return UiState.Error(messageRes, full, kind, body?.takeIf { it.isNotBlank() })
    }

    /** Keeps a copy on the phone for the saved-advice list; the server saved its own when the token was valid. */
    private suspend fun keepInAccount(
        useCase: EnumUseCase,
        payload: RecommendationRequest,
        resp: RecommendationResponse
    ): Boolean {
        val session = accountSession.session.value ?: return false
        if (session.consentRequired) return false
        savedAdvice.saveComputed(
            requestId = resp.requestId,
            useCase = useCase.name,
            countryCode = payload.computeRequest.farmInformation.countryCode,
            recType = resp.data.recType,
            recommendation = resp.data.recommendation,
        )
        return true
    }

    private suspend fun keepInAccount(useCase: EnumUseCase, resp: RecommendationResponse): Boolean {
        val session = accountSession.session.value ?: return false
        if (session.consentRequired) return false
        // The country is not known here; the server already saved the advice for the account
        savedAdvice.saveComputed(
            requestId = resp.requestId,
            useCase = useCase.name,
            countryCode = null,
            recType = resp.data.recType,
            recommendation = resp.data.recommendation,
        )
        return true
    }

    /** True while a farmer is signed in, so the screen can say the advice is saved or offer to save it. */
    val signedIn: StateFlow<Boolean> = accountSession.session
        .map { it != null && !it.consentRequired }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            accountSession.isSignedIn
        )

    fun submitFeedback(useCase: EnumUseCase, rating: Int, npsScore: Int) =
        viewModelScope.launch {
            try {
                val user = userRepo.getUser(appSettings.akilimoUser)
                if (user == null) {
                    // Without a profile there is nothing to send; tell the user it failed
                    _feedbackResult.emit(false)
                    return@launch
                }
                val base = AppConfig.resolveBaseUrlFor(context, EnumServiceType.AKILIMO)
                val client = ApiClient.createService<AkilimoApi>(context, base)
                val request = UserFeedBackRequest(
                    satisfactionRating = rating,
                    npsScore = npsScore,
                    useCase = useCase.name,
                    akilimoUsage = user.akilimoInterest.orEmpty(),
                    userType = user.akilimoInterest.orEmpty(),
                    deviceToken = user.deviceToken.orEmpty(),
                    deviceLanguage = user.languageCode.orEmpty()
                )
                val result = client.submitUserFeedback(request)
                _feedbackResult.emit(result.isSuccessful)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e !is IOException) Sentry.captureException(e)
                _feedbackResult.emit(false)
            }
        }

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L
        private const val HTTP_UNAVAILABLE = 503
        private const val HTTP_NOT_FOUND = 404
        private const val STATUS_QUEUED = "queued"
        private const val HTTP_BAD_REQUEST = 400
        private const val HTTP_UNPROCESSABLE = 422
        private const val HTTP_TIMEOUT = 408
        private const val HTTP_TOO_MANY = 429
        private const val HTTP_SERVER_MIN = 500

        /**
         * The farmer-facing message for a machine-readable reason the API passes on from the compute
         * service, or null for a reason this app does not know (the HTTP status then decides).
         */
        @StringRes
        fun errorMessageForCode(code: String?): Int? = when (code) {
            "outside_coverage" -> R.string.error_recommendation_outside_coverage
            "rec_type_unavailable" -> R.string.error_rec_type_unavailable
            "no_fertilizer" -> R.string.error_rec_no_fertilizer
            else -> null
        }

        /** The kind of failure for a known reason code, or null when the HTTP status decides. */
        fun errorKindForCode(code: String?): UiState.ErrorKind? = when (code) {
            "outside_coverage", "rec_type_unavailable" -> UiState.ErrorKind.OUTSIDE_COVERAGE
            "no_fertilizer" -> UiState.ErrorKind.INPUT
            else -> null
        }

        /** Maps an unsuccessful HTTP status to the kind of failure the screen shows. */
        fun errorKindForHttpCode(code: Int): UiState.ErrorKind = when {
            code == HTTP_BAD_REQUEST || code == HTTP_UNPROCESSABLE -> UiState.ErrorKind.INPUT
            code == HTTP_TIMEOUT || code == HTTP_TOO_MANY || code >= HTTP_SERVER_MIN -> UiState.ErrorKind.BUSY
            else -> UiState.ErrorKind.UNKNOWN
        }

        /** Maps an unsuccessful HTTP status to a farmer-friendly, translatable message. */
        @StringRes
        fun errorMessageForHttpCode(code: Int): Int = when {
            code == HTTP_BAD_REQUEST || code == HTTP_UNPROCESSABLE -> R.string.error_rec_invalid_input
            code == HTTP_TIMEOUT || code == HTTP_TOO_MANY || code >= HTTP_SERVER_MIN ->
                R.string.error_rec_server_busy

            else -> R.string.error_rec_unknown
        }
    }
}
