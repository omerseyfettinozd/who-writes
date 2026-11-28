package io.whowrites.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.whowrites.core.ClientConnection
import io.whowrites.core.CoreApi
import io.whowrites.core.CoreEvent
import io.whowrites.model.ConnState
import io.whowrites.model.Me
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class OnboardingStep {
    WELCOME,
    METHOD,
    QR,
    CODE,
    SUCCESS_PRIVACY,
    SUCCESS_PERMISSIONS,
}

data class OnboardingUiState(
    val step: OnboardingStep = OnboardingStep.WELCOME,
    val qrCode: String? = null,
    val qrGeneration: Int = 0,
    val phoneInput: String = "",
    val pairCode: String? = null,
    val pairedMe: Me? = null,
    val isLoading: Boolean = false,
    val phoneInvalid: Boolean = false,
    val error: String? = null,
)

class OnboardingViewModel(
    private val api: CoreApi,
    scope: CoroutineScope? = null,
) : ViewModel() {

    private val vmScope: CoroutineScope = scope ?: viewModelScope

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    init {
        observeConnection()
        observeEvents()
    }

    private fun observeConnection() {
        vmScope.launch {
            api.connection.collect { conn ->
                when (conn) {
                    is ClientConnection.Connected,
                    is ClientConnection.Connecting,
                    -> _uiState.update { it.copy(error = null) }
                    is ClientConnection.Failed -> _uiState.update {
                        it.copy(
                            isLoading = false,
                            error = connectionFailureMessage("OnboardingViewModel", conn.reason),
                        )
                    }
                }
            }
        }
    }

    private fun observeEvents() {
        vmScope.launch {
            api.events.collect { event ->
                when (event) {
                    is CoreEvent.PairQr -> {
                        _uiState.update { state ->
                            state.copy(
                                step = OnboardingStep.QR,
                                qrCode = event.code,
                                qrGeneration = state.qrGeneration + 1,
                                isLoading = false,
                                error = null,
                            )
                        }
                    }
                    is CoreEvent.PairCode -> {
                        _uiState.update { state ->
                            state.copy(
                                step = OnboardingStep.CODE,
                                pairCode = event.code,
                                isLoading = false,
                                error = null,
                            )
                        }
                    }
                    is CoreEvent.PairSuccess -> {
                        _uiState.update { state ->
                            state.copy(
                                step = OnboardingStep.SUCCESS_PRIVACY,
                                pairedMe = event.me,
                                isLoading = false,
                                error = null,
                            )
                        }
                    }
                    is CoreEvent.StatusChanged -> {
                        val st = event.status
                        if (st.conn == ConnState.CONNECTED &&
                            (_uiState.value.step == OnboardingStep.QR || _uiState.value.step == OnboardingStep.CODE)
                        ) {
                            _uiState.update { state ->
                                state.copy(
                                    step = OnboardingStep.SUCCESS_PRIVACY,
                                    pairedMe = st.me ?: state.pairedMe,
                                    isLoading = false,
                                    error = null,
                                )
                            }
                        } else if (!st.lastError.isNullOrBlank() &&
                            (_uiState.value.step == OnboardingStep.QR || _uiState.value.step == OnboardingStep.CODE)
                        ) {
                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    error = whatsappStatusErrorMessage("OnboardingViewModel", st.lastError),
                                )
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    fun proceedFromWelcome() {
        _uiState.update { it.copy(step = OnboardingStep.METHOD, error = null) }
    }

    fun startQrPairing() {
        _uiState.update {
            it.copy(
                step = OnboardingStep.QR,
                qrCode = null,
                isLoading = true,
                error = null,
            )
        }
        vmScope.launch {
            safeCall { api.pairStartQr() }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isLoading = false, error = err.userFacingError("OnboardingViewModel", "pair.start.qr"))
                    }
                }
        }
    }

    fun selectCodeMethod() {
        _uiState.update {
            it.copy(
                step = OnboardingStep.CODE,
                pairCode = null,
                phoneInvalid = false,
                error = null,
            )
        }
    }

    fun updatePhoneInput(input: String) {
        val cleaned = input.filter { it.isDigit() || it == '+' || it == ' ' }
        _uiState.update { it.copy(phoneInput = cleaned, phoneInvalid = false, error = null) }
    }

    fun requestPairCode() {
        val digits = _uiState.value.phoneInput.filter { it.isDigit() }
        if (digits.length < 10 || digits.length > 15) {
            _uiState.update { it.copy(phoneInvalid = true) }
            return
        }
        _uiState.update {
            it.copy(
                isLoading = true,
                pairCode = null,
                phoneInvalid = false,
                error = null,
            )
        }
        vmScope.launch {
            safeCall { api.pairStartCode(digits) }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isLoading = false, error = err.userFacingError("OnboardingViewModel", "pair.start.code"))
                    }
                }
        }
    }

    fun backToMethod() {
        val prevStep = _uiState.value.step
        _uiState.update {
            it.copy(
                step = OnboardingStep.METHOD,
                qrCode = null,
                pairCode = null,
                isLoading = false,
                phoneInvalid = false,
                error = null,
            )
        }
        if (prevStep == OnboardingStep.QR || prevStep == OnboardingStep.CODE) {
            vmScope.launch {
                safeCall { api.pairCancel() }
                    .onFailure { logCoreError("OnboardingViewModel", "pair.cancel", it) }
            }
        }
    }

    fun proceedToPermissions() {
        _uiState.update { it.copy(step = OnboardingStep.SUCCESS_PERMISSIONS) }
    }

    fun reset() {
        _uiState.value = OnboardingUiState()
    }
}
