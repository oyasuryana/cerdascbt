package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.ExamSessionEntity
import com.example.data.local.ExamSessionWithQuestions
import com.example.data.local.QuestionEntity
import com.example.data.local.StudentProfileEntity
import com.example.data.repository.CbtRepository
import com.example.domain.DifficultyLevel
import com.example.domain.EducationCatalog
import com.example.domain.EducationLevel
import com.example.domain.ExamType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "CbtViewModels"

sealed interface ProfileGateState {
    data object Loading : ProfileGateState
    data object NeedsOnboarding : ProfileGateState
    data class Ready(val profile: StudentProfileEntity) : ProfileGateState
}

class MainViewModel(private val repository: CbtRepository) : ViewModel() {

    val profileGateState: StateFlow<ProfileGateState> = repository.observeProfile()
        .map { profile ->
            if (profile == null) ProfileGateState.NeedsOnboarding
            else ProfileGateState.Ready(profile)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ProfileGateState.Loading
        )

    val allSessions: StateFlow<List<ExamSessionEntity>> = repository.observeAllSessions()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val activeSession: StateFlow<ExamSessionEntity?> = repository.observeActiveSession()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null
        )

    fun saveProfile(
        name: String,
        educationLevel: EducationLevel,
        grade: Int,
        vocationalMajor: String,
        selectedSubjects: List<String>,
        preferredDifficulty: DifficultyLevel,
        onSaved: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.saveProfile(
                name = name,
                educationLevel = educationLevel,
                grade = grade,
                vocationalMajor = vocationalMajor,
                selectedSubjects = selectedSubjects,
                preferredDifficulty = preferredDifficulty
            )
            onSaved()
        }
    }

    fun retakeSession(sessionId: Long, onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            try {
                val newSessionId = repository.retakeSessionFromSqlite(sessionId)
                onCreated(newSessionId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to clone session for retake", e)
            }
        }
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            repository.deleteSession(sessionId)
        }
    }
}

sealed interface ExamGenerationUiState {
    data object Idle : ExamGenerationUiState
    data class Generating(val statusMessage: String) : ExamGenerationUiState
    data class Success(val sessionId: Long) : ExamGenerationUiState
    data class Error(val message: String) : ExamGenerationUiState
}

class ExamConfigViewModel(
    private val repository: CbtRepository,
    private val appCheckDiagnosticProvider: suspend (String) -> String = { it },
    private val appCheckPreflightCheck: suspend () -> String? = { null }
) : ViewModel() {

    private val _generationState = MutableStateFlow<ExamGenerationUiState>(ExamGenerationUiState.Idle)
    val generationState: StateFlow<ExamGenerationUiState> = _generationState.asStateFlow()

    fun generateExam(
        profile: StudentProfileEntity,
        subject: String,
        examType: ExamType,
        difficulty: DifficultyLevel,
        questionCount: Int,
        durationMinutes: Int,
        topicFocus: String
    ) {
        if (_generationState.value is ExamGenerationUiState.Generating) return

        viewModelScope.launch {
            _generationState.value = ExamGenerationUiState.Generating(
                "Menghubungkan ke Gemini AI..."
            )
            try {
                val preflightError = appCheckPreflightCheck()
                if (preflightError != null) {
                    _generationState.value = ExamGenerationUiState.Error(preflightError)
                    return@launch
                }
                val sessionId = repository.generateAndSaveExam(
                    profile = profile,
                    subject = subject,
                    examType = examType,
                    difficulty = difficulty,
                    questionCount = questionCount,
                    durationMinutes = durationMinutes,
                    topicFocus = topicFocus,
                    onProgress = { progressText ->
                        _generationState.value = ExamGenerationUiState.Generating(progressText)
                    }
                )
                _generationState.value = ExamGenerationUiState.Success(sessionId)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Gemini exam generation timed out", e)
                _generationState.value = ExamGenerationUiState.Error(
                    "Waktu pembuatan soal habis. Periksa koneksi internet dan coba lagi (coba kurangi jumlah soal)."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini exam generation failed", e)
                val rawMessage = e.localizedMessage ?: "Gagal membuat soal dengan Gemini AI. Silakan coba lagi."
                val finalMessage = if ("app check" in rawMessage.lowercase()) {
                    appCheckDiagnosticProvider(rawMessage)
                } else {
                    rawMessage
                }
                _generationState.value = ExamGenerationUiState.Error(finalMessage)
            }
        }
    }

    fun resetState() {
        _generationState.value = ExamGenerationUiState.Idle
    }
}

sealed interface TutorUiState {
    data object Idle : TutorUiState
    data class Loading(val questionId: Long) : TutorUiState
    data class Ready(val questionId: Long, val explanation: String) : TutorUiState
    data class Error(val questionId: Long, val message: String) : TutorUiState
}

class ExamSessionViewModel(
    private val repository: CbtRepository,
    private val sessionId: Long,
    private val appCheckDiagnosticProvider: suspend (String) -> String = { it },
    private val appCheckPreflightCheck: suspend () -> String? = { null }
) : ViewModel() {

    val sessionData: StateFlow<ExamSessionWithQuestions?> =
        repository.observeSessionWithQuestions(sessionId)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = null
            )

    private val _currentIndex = MutableStateFlow(0)
    val currentIndex: StateFlow<Int> = _currentIndex.asStateFlow()

    private val _elapsedSeconds = MutableStateFlow(0)
    val elapsedSeconds: StateFlow<Int> = _elapsedSeconds.asStateFlow()

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    private val _tutorState = MutableStateFlow<TutorUiState>(TutorUiState.Idle)
    val tutorState: StateFlow<TutorUiState> = _tutorState.asStateFlow()

    private var timerJob: Job? = null
    private var timerInitialized = false

    init {
        viewModelScope.launch {
            sessionData.collect { data ->
                if (data != null && !timerInitialized) {
                    timerInitialized = true
                    _elapsedSeconds.value = data.session.elapsedSeconds
                    if (data.session.status == ExamSessionEntity.STATUS_IN_PROGRESS) {
                        startTimer(data.session.durationMinutes)
                    }
                } else if (data?.session?.status == ExamSessionEntity.STATUS_COMPLETED) {
                    timerJob?.cancel()
                }
            }
        }
    }

    private fun startTimer(durationMinutes: Int) {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            val maxSeconds = if (durationMinutes > 0) durationMinutes * 60 else Int.MAX_VALUE
            while (true) {
                delay(1_000L)
                val next = _elapsedSeconds.value + 1
                _elapsedSeconds.value = next
                if (next % 5 == 0) {
                    repository.saveElapsedSeconds(sessionId, next)
                }
                if (next >= maxSeconds) {
                    submitExam()
                    break
                }
            }
        }
    }

    fun goToQuestion(index: Int) {
        val total = sessionData.value?.questions?.size ?: 0
        if (total > 0) {
            _currentIndex.value = index.coerceIn(0, total - 1)
        }
    }

    fun nextQuestion() {
        goToQuestion(_currentIndex.value + 1)
    }

    fun previousQuestion() {
        goToQuestion(_currentIndex.value - 1)
    }

    fun selectAnswer(questionId: Long, optionIndex: Int) {
        viewModelScope.launch {
            repository.selectAnswer(questionId, optionIndex)
        }
    }

    fun toggleFlag(questionId: Long, currentlyFlagged: Boolean) {
        viewModelScope.launch {
            repository.toggleFlag(questionId, !currentlyFlagged)
        }
    }

    fun submitExam(onCompleted: () -> Unit = {}) {
        if (_isSubmitting.value) return
        _isSubmitting.value = true
        timerJob?.cancel()
        viewModelScope.launch {
            try {
                repository.finishExam(sessionId, _elapsedSeconds.value)
                onCompleted()
            } finally {
                _isSubmitting.value = false
            }
        }
    }

    fun askDeepExplanation(session: ExamSessionEntity, question: QuestionEntity) {
        if (_tutorState.value is TutorUiState.Loading) return
        viewModelScope.launch {
            _tutorState.value = TutorUiState.Loading(question.id)
            try {
                val preflightError = appCheckPreflightCheck()
                if (preflightError != null) {
                    _tutorState.value = TutorUiState.Error(question.id, preflightError)
                    return@launch
                }
                val gradeLabel = EducationCatalog.formatGrade(
                    EducationLevel.fromName(session.educationLevel),
                    session.grade
                )
                val reply = repository.explainQuestionInDepth(
                    gradeLabel = gradeLabel,
                    subject = session.subject,
                    question = question
                )
                _tutorState.value = TutorUiState.Ready(question.id, reply)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Tutor explanation timed out", e)
                _tutorState.value = TutorUiState.Error(
                    question.id,
                    "Permintaan penjelasan waktu habis. Silakan coba lagi."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Tutor explanation failed", e)
                val rawMessage = e.localizedMessage ?: "Gagal memuat penjelasan AI."
                val finalMessage = if ("app check" in rawMessage.lowercase()) {
                    appCheckDiagnosticProvider(rawMessage)
                } else {
                    rawMessage
                }
                _tutorState.value = TutorUiState.Error(question.id, finalMessage)
            }
        }
    }

    fun dismissTutor() {
        _tutorState.value = TutorUiState.Idle
    }

    override fun onCleared() {
        timerJob?.cancel()
        super.onCleared()
    }
}

class CbtViewModelFactory(
    private val repository: CbtRepository,
    private val sessionId: Long? = null,
    private val appCheckDiagnosticProvider: suspend (String) -> String = { it },
    private val appCheckPreflightCheck: suspend () -> String? = { null }
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return when {
            modelClass.isAssignableFrom(MainViewModel::class.java) -> MainViewModel(repository) as T
            modelClass.isAssignableFrom(ExamConfigViewModel::class.java) -> {
                ExamConfigViewModel(repository, appCheckDiagnosticProvider, appCheckPreflightCheck) as T
            }
            modelClass.isAssignableFrom(ExamSessionViewModel::class.java) -> {
                ExamSessionViewModel(
                    repository = repository,
                    sessionId = requireNotNull(sessionId),
                    appCheckDiagnosticProvider = appCheckDiagnosticProvider,
                    appCheckPreflightCheck = appCheckPreflightCheck
                ) as T
            }
            else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
