package com.example.data.repository

import com.example.data.ai.GeminiExamGenerator
import com.example.data.local.ExamDao
import com.example.data.local.ExamSessionEntity
import com.example.data.local.ExamSessionWithQuestions
import com.example.data.local.QuestionEntity
import com.example.data.local.StudentProfileDao
import com.example.data.local.StudentProfileEntity
import com.example.domain.DifficultyLevel
import com.example.domain.EducationCatalog
import com.example.domain.EducationLevel
import com.example.domain.ExamType
import kotlinx.coroutines.flow.Flow

class CbtRepository(
    private val profileDao: StudentProfileDao,
    private val examDao: ExamDao,
    private val geminiGenerator: GeminiExamGenerator
) {

    fun observeProfile(): Flow<StudentProfileEntity?> = profileDao.observeProfile()

    suspend fun getProfileOnce(): StudentProfileEntity? = profileDao.getProfileOnce()

    suspend fun saveProfile(
        name: String,
        educationLevel: EducationLevel,
        grade: Int,
        vocationalMajor: String,
        selectedSubjects: List<String>,
        preferredDifficulty: DifficultyLevel
    ) {
        val safeSubjects = selectedSubjects.ifEmpty {
            EducationCatalog.subjectsFor(educationLevel, grade, vocationalMajor).take(4)
        }
        profileDao.upsertProfile(
            StudentProfileEntity(
                id = 1,
                name = name.trim().ifBlank { "Siswa" },
                educationLevel = educationLevel.name,
                grade = grade,
                vocationalMajor = if (educationLevel == EducationLevel.SMK) vocationalMajor else "",
                selectedSubjectsCsv = EducationCatalog.encodeSubjectsCsv(safeSubjects),
                preferredDifficulty = preferredDifficulty.label,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    fun observeAllSessions(): Flow<List<ExamSessionEntity>> = examDao.observeAllSessions()

    fun observeActiveSession(): Flow<ExamSessionEntity?> = examDao.observeActiveSession()

    fun observeSessionWithQuestions(sessionId: Long): Flow<ExamSessionWithQuestions?> =
        examDao.observeSessionWithQuestions(sessionId)

    suspend fun generateAndSaveExam(
        profile: StudentProfileEntity,
        subject: String,
        examType: ExamType,
        difficulty: DifficultyLevel,
        questionCount: Int,
        durationMinutes: Int,
        topicFocus: String,
        onProgress: (String) -> Unit
    ): Long {
        val level = EducationLevel.fromName(profile.educationLevel)
        val generated = geminiGenerator.generateExam(
            educationLevel = level,
            grade = profile.grade,
            vocationalMajor = profile.vocationalMajor,
            subject = subject,
            examType = examType,
            difficulty = difficulty,
            questionCount = questionCount,
            topicFocus = topicFocus,
            onProgress = onProgress
        )

        val session = ExamSessionEntity(
            profileId = profile.id,
            title = generated.title,
            subject = subject,
            educationLevel = level.name,
            grade = profile.grade,
            vocationalMajor = profile.vocationalMajor,
            examType = examType.label,
            topicFocus = topicFocus.trim(),
            difficulty = difficulty.label,
            totalQuestions = generated.questions.size,
            durationMinutes = durationMinutes,
            startedAt = System.currentTimeMillis(),
            status = ExamSessionEntity.STATUS_IN_PROGRESS
        )

        val questionEntities = generated.questions.mapIndexed { idx, q ->
            QuestionEntity(
                sessionId = 0L,
                questionIndex = idx,
                questionText = q.questionText,
                optionA = q.options.getOrElse(0) { "" },
                optionB = q.options.getOrElse(1) { "" },
                optionC = q.options.getOrElse(2) { "" },
                optionD = q.options.getOrElse(3) { "" },
                optionE = q.options.getOrNull(4),
                correctOptionIndex = q.correctOptionIndex,
                explanation = q.explanation,
                topicTag = q.topicTag
            )
        }

        return examDao.insertSessionWithQuestions(session, questionEntities)
    }

    suspend fun retakeSessionFromSqlite(sourceSessionId: Long): Long {
        val original = examDao.getSessionOnce(sourceSessionId)
            ?: throw IllegalStateException("Paket soal tidak ditemukan di database SQLite.")
        val questions = examDao.getQuestionsForSessionOnce(sourceSessionId)
        if (questions.isEmpty()) {
            throw IllegalStateException("Daftar soal tidak ditemukan.")
        }

        val newSession = original.copy(
            id = 0L,
            startedAt = System.currentTimeMillis(),
            completedAt = null,
            elapsedSeconds = 0,
            correctCount = 0,
            score = 0,
            status = ExamSessionEntity.STATUS_IN_PROGRESS
        )

        val resetQuestions = questions.mapIndexed { idx, q ->
            q.copy(
                id = 0L,
                sessionId = 0L,
                questionIndex = idx,
                selectedOptionIndex = null,
                isFlagged = false
            )
        }

        return examDao.insertSessionWithQuestions(newSession, resetQuestions)
    }

    suspend fun selectAnswer(questionId: Long, selectedIndex: Int?) {
        examDao.updateAnswer(questionId, selectedIndex)
    }

    suspend fun toggleFlag(questionId: Long, flagged: Boolean) {
        examDao.updateFlag(questionId, flagged)
    }

    suspend fun saveElapsedSeconds(sessionId: Long, elapsedSeconds: Int) {
        examDao.updateElapsedSeconds(sessionId, elapsedSeconds)
    }

    suspend fun finishExam(sessionId: Long, elapsedSeconds: Int) {
        val questions = examDao.getQuestionsForSessionOnce(sessionId)
        val total = questions.size.coerceAtLeast(1)
        val correctCount = questions.count { q ->
            q.selectedOptionIndex != null && q.selectedOptionIndex == q.correctOptionIndex
        }
        val score = ((correctCount * 100.0) / total).toInt().coerceIn(0, 100)

        examDao.completeSession(
            sessionId = sessionId,
            status = ExamSessionEntity.STATUS_COMPLETED,
            completedAt = System.currentTimeMillis(),
            elapsedSeconds = elapsedSeconds,
            correctCount = correctCount,
            score = score
        )
    }

    suspend fun deleteSession(sessionId: Long) {
        examDao.deleteSessionById(sessionId)
    }

    suspend fun explainQuestionInDepth(
        gradeLabel: String,
        subject: String,
        question: QuestionEntity
    ): String {
        return geminiGenerator.explainQuestionInDepth(
            gradeLabel = gradeLabel,
            subject = subject,
            questionText = question.questionText,
            options = question.optionsList(),
            correctIndex = question.correctOptionIndex
        )
    }
}
