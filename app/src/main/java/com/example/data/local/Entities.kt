package com.example.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "student_profiles")
data class StudentProfileEntity(
    @PrimaryKey val id: Int = 1,
    val name: String,
    val educationLevel: String,
    val grade: Int,
    val vocationalMajor: String = "",
    val selectedSubjectsCsv: String,
    val preferredDifficulty: String = "Sedang",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "exam_sessions")
data class ExamSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Int = 1,
    val title: String,
    val subject: String,
    val educationLevel: String,
    val grade: Int,
    val vocationalMajor: String = "",
    val examType: String,
    val topicFocus: String = "",
    val difficulty: String,
    val totalQuestions: Int,
    val durationMinutes: Int, // 0 = tanpa batas waktu
    val startedAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val elapsedSeconds: Int = 0,
    val correctCount: Int = 0,
    val score: Int = 0,
    val status: String = STATUS_IN_PROGRESS
) {
    companion object {
        const val STATUS_IN_PROGRESS = "IN_PROGRESS"
        const val STATUS_COMPLETED = "COMPLETED"
    }
}

@Entity(
    tableName = "exam_questions",
    foreignKeys = [
        ForeignKey(
            entity = ExamSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["sessionId"])]
)
data class QuestionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val questionIndex: Int,
    val questionText: String,
    val optionA: String,
    val optionB: String,
    val optionC: String,
    val optionD: String,
    val optionE: String? = null,
    val correctOptionIndex: Int,
    val explanation: String,
    val topicTag: String = "",
    val selectedOptionIndex: Int? = null,
    val isFlagged: Boolean = false
) {
    fun optionsList(): List<String> = listOfNotNull(
        optionA,
        optionB,
        optionC,
        optionD,
        optionE?.takeIf { it.isNotBlank() }
    )
}

data class ExamSessionWithQuestions(
    @Embedded val session: ExamSessionEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "sessionId"
    )
    val questions: List<QuestionEntity>
)
