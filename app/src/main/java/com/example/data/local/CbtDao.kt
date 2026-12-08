package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface StudentProfileDao {
    @Query("SELECT * FROM student_profiles WHERE id = 1 LIMIT 1")
    fun observeProfile(): Flow<StudentProfileEntity?>

    @Query("SELECT * FROM student_profiles WHERE id = 1 LIMIT 1")
    suspend fun getProfileOnce(): StudentProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: StudentProfileEntity)
}

@Dao
interface ExamDao {
    @Query("SELECT * FROM exam_sessions ORDER BY startedAt DESC")
    fun observeAllSessions(): Flow<List<ExamSessionEntity>>

    @Query("SELECT * FROM exam_sessions WHERE status = 'IN_PROGRESS' ORDER BY startedAt DESC LIMIT 1")
    fun observeActiveSession(): Flow<ExamSessionEntity?>

    @Query("SELECT * FROM exam_sessions WHERE id = :sessionId LIMIT 1")
    fun observeSessionById(sessionId: Long): Flow<ExamSessionEntity?>

    @Query("SELECT * FROM exam_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSessionOnce(sessionId: Long): ExamSessionEntity?

    @Query("SELECT * FROM exam_questions WHERE sessionId = :sessionId ORDER BY questionIndex ASC")
    fun observeQuestionsForSession(sessionId: Long): Flow<List<QuestionEntity>>

    @Query("SELECT * FROM exam_questions WHERE sessionId = :sessionId ORDER BY questionIndex ASC")
    suspend fun getQuestionsForSessionOnce(sessionId: Long): List<QuestionEntity>

    @Transaction
    @Query("SELECT * FROM exam_sessions WHERE id = :sessionId LIMIT 1")
    fun observeSessionWithQuestions(sessionId: Long): Flow<ExamSessionWithQuestions?>

    @Insert
    suspend fun insertSession(session: ExamSessionEntity): Long

    @Insert
    suspend fun insertQuestions(questions: List<QuestionEntity>)

    @Transaction
    suspend fun insertSessionWithQuestions(
        session: ExamSessionEntity,
        questions: List<QuestionEntity>
    ): Long {
        val sessionId = insertSession(session)
        val mapped = questions.mapIndexed { idx, q ->
            q.copy(id = 0, sessionId = sessionId, questionIndex = idx)
        }
        insertQuestions(mapped)
        return sessionId
    }

    @Query("UPDATE exam_questions SET selectedOptionIndex = :selectedIndex WHERE id = :questionId")
    suspend fun updateAnswer(questionId: Long, selectedIndex: Int?)

    @Query("UPDATE exam_questions SET isFlagged = :flagged WHERE id = :questionId")
    suspend fun updateFlag(questionId: Long, flagged: Boolean)

    @Query(
        """
        UPDATE exam_sessions
        SET status = :status,
            completedAt = :completedAt,
            elapsedSeconds = :elapsedSeconds,
            correctCount = :correctCount,
            score = :score
        WHERE id = :sessionId
        """
    )
    suspend fun completeSession(
        sessionId: Long,
        status: String,
        completedAt: Long,
        elapsedSeconds: Int,
        correctCount: Int,
        score: Int
    )

    @Query("UPDATE exam_sessions SET elapsedSeconds = :elapsedSeconds WHERE id = :sessionId")
    suspend fun updateElapsedSeconds(sessionId: Long, elapsedSeconds: Int)

    @Query("DELETE FROM exam_sessions WHERE id = :sessionId")
    suspend fun deleteSessionById(sessionId: Long)
}
