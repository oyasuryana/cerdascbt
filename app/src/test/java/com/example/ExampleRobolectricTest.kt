package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CbtDatabase
import com.example.data.local.ExamSessionEntity
import com.example.data.local.QuestionEntity
import com.example.data.local.StudentProfileEntity
import com.example.domain.EducationCatalog
import com.example.domain.EducationLevel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("CerdasCBT", appName)
    }

    @Test
    fun `education catalog covers SD 1 to XII SMA and SMK`() {
        assertEquals(1..6, EducationLevel.SD.grades)
        assertEquals(7..9, EducationLevel.SMP.grades)
        assertEquals(10..12, EducationLevel.SMA.grades)
        assertEquals(10..12, EducationLevel.SMK.grades)

        assertEquals(4, EducationLevel.SD.optionCount)
        assertEquals(4, EducationLevel.SMP.optionCount)
        assertEquals(5, EducationLevel.SMA.optionCount)
        assertEquals(5, EducationLevel.SMK.optionCount)

        val smkRplSubjects = EducationCatalog.subjectsFor(
            level = EducationLevel.SMK,
            grade = 11,
            vocationalMajor = "Rekayasa Perangkat Lunak (RPL / PPLG)"
        )
        assertTrue(smkRplSubjects.any { it.contains("Basis Data") })
    }

    @Test
    fun `sqlite room database stores profile and exam session with questions`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, CbtDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val profileDao = db.studentProfileDao()
            val examDao = db.examDao()

            profileDao.upsertProfile(
                StudentProfileEntity(
                    name = "Siti Aminah",
                    educationLevel = EducationLevel.SMP.name,
                    grade = 8,
                    selectedSubjectsCsv = EducationCatalog.encodeSubjectsCsv(
                        listOf("Matematika", "IPA (Ilmu Pengetahuan Alam)")
                    )
                )
            )
            val savedProfile = profileDao.getProfileOnce()
            assertNotNull(savedProfile)
            assertEquals("Siti Aminah", savedProfile?.name)

            val sessionId = examDao.insertSessionWithQuestions(
                session = ExamSessionEntity(
                    title = "Ulangan Harian Matematika",
                    subject = "Matematika",
                    educationLevel = EducationLevel.SMP.name,
                    grade = 8,
                    examType = "Ulangan Harian",
                    difficulty = "Sedang",
                    totalQuestions = 1,
                    durationMinutes = 15
                ),
                questions = listOf(
                    QuestionEntity(
                        sessionId = 0L,
                        questionIndex = 0,
                        questionText = "Hasil dari 2x + 4 = 10 adalah...",
                        optionA = "2",
                        optionB = "3",
                        optionC = "4",
                        optionD = "5",
                        correctOptionIndex = 1,
                        explanation = "2x = 6 sehingga x = 3."
                    )
                )
            )

            val savedQuestions = examDao.getQuestionsForSessionOnce(sessionId)
            assertEquals(1, savedQuestions.size)
            examDao.updateAnswer(savedQuestions.first().id, 1)
            examDao.completeSession(
                sessionId = sessionId,
                status = ExamSessionEntity.STATUS_COMPLETED,
                completedAt = System.currentTimeMillis(),
                elapsedSeconds = 42,
                correctCount = 1,
                score = 100
            )

            val completed = examDao.getSessionOnce(sessionId)
            assertEquals(100, completed?.score)
            assertEquals(ExamSessionEntity.STATUS_COMPLETED, completed?.status)
        } finally {
            db.close()
        }
    }
}
