package com.example.data.ai

import android.util.Log
import com.example.domain.DifficultyLevel
import com.example.domain.EducationCatalog
import com.example.domain.EducationLevel
import com.example.domain.ExamType
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiExamGenerator"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

private val OPTION_PREFIX_REGEX = Regex("^[A-Ea-e][.)]\\s+")

data class GeneratedQuestion(
    val questionText: String,
    val options: List<String>,
    val correctOptionIndex: Int,
    val explanation: String,
    val topicTag: String
)

data class GeneratedExam(
    val title: String,
    val questions: List<GeneratedQuestion>
)

class GeminiExamGenerator {

    private val questionSchema = Schema.obj(
        properties = mapOf(
            "questionText" to Schema.string(
                description = "Pertanyaan ujian pilihan ganda dalam Bahasa Indonesia yang baku dan sesuai jenjang siswa"
            ),
            "options" to Schema.array(
                items = Schema.string(),
                description = "Daftar pilihan jawaban (tepat 4 pilihan untuk SD/SMP, tepat 5 pilihan untuk SMA/SMK), tanpa awalan huruf A./B./C."
            ),
            "correctIndex" to Schema.integer(
                description = "Indeks jawaban yang benar dimulai dari 0 (0=A, 1=B, 2=C, 3=D, 4=E)"
            ),
            "explanation" to Schema.string(
                description = "Pembahasan singkat, jelas, dan mendidik (2-3 kalimat) mengapa jawaban tersebut benar"
            ),
            "topicTag" to Schema.string(
                description = "Sub-topik atau kompetensi inti singkat dari soal ini"
            )
        )
    )

    private val examSchema = Schema.obj(
        properties = mapOf(
            "examTitle" to Schema.string(
                description = "Judul paket latihan ujian CBT yang jelas dan relevan"
            ),
            "questions" to Schema.array(
                items = questionSchema,
                description = "Daftar soal pilihan ganda CBT"
            )
        )
    )

    private fun structuredConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = examSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun tutorConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryStructuredModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = structuredConfig(ThinkingLevel.LOW),
            systemInstruction = content {
                text(
                    "Kamu adalah pembuat soal ujian CBT (Computer Based Test) profesional " +
                        "untuk kurikulum pendidikan Indonesia (Kurikulum Merdeka & K13) dari kelas 1 SD sampai kelas XII SMA/SMK. " +
                        "Selalu buat soal yang akurat secara akademis, bebas dari ambiguitas, sesuai tingkat perkembangan kognitif siswa, " +
                        "dan dalam Bahasa Indonesia yang baik dan benar (kecuali mata pelajaran Bahasa Inggris)."
                )
            }
        )
    }

    private val fallbackStructuredModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = structuredConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content {
                text(
                    "Kamu adalah pembuat soal ujian CBT (Computer Based Test) profesional " +
                        "untuk kurikulum pendidikan Indonesia (Kurikulum Merdeka & K13) dari kelas 1 SD sampai kelas XII SMA/SMK. " +
                        "Selalu buat soal yang akurat secara akademis, bebas dari ambiguitas, sesuai tingkat perkembangan kognitif siswa, " +
                        "dan dalam Bahasa Indonesia yang baik dan benar (kecuali mata pelajaran Bahasa Inggris)."
                )
            }
        )
    }

    private val primaryTutorModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = tutorConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackTutorModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = tutorConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun generateExam(
        educationLevel: EducationLevel,
        grade: Int,
        vocationalMajor: String,
        subject: String,
        examType: ExamType,
        difficulty: DifficultyLevel,
        questionCount: Int,
        topicFocus: String,
        onProgress: (String) -> Unit = {}
    ): GeneratedExam {
        val gradeLabel = EducationCatalog.formatGrade(educationLevel, grade)
        val optionCount = educationLevel.optionCount
        val majorLine = if (educationLevel == EducationLevel.SMK && vocationalMajor.isNotBlank()) {
            "- Kompetensi Keahlian SMK: $vocationalMajor\n"
        } else {
            ""
        }
        val focusLine = if (topicFocus.isNotBlank()) {
            "- Fokus Materi / Bab: $topicFocus\n"
        } else {
            "- Cakupan Materi: Menyeluruh sesuai silabus $subject $gradeLabel\n"
        }

        val prompt = """
            Buatkan paket soal latihan CBT dengan spesifikasi berikut:
            - Jenjang & Kelas: $gradeLabel
            $majorLine- Mata Pelajaran: $subject
            - Jenis Ujian: ${examType.label} (${examType.subtitle})
            - Tingkat Kesulitan: ${difficulty.label}
            $focusLine- Jumlah Soal: tepat $questionCount soal pilihan ganda
            - Jumlah Pilihan Jawaban per Soal: tepat $optionCount pilihan (jangan sertakan huruf A., B., C. di awal teks pilihan)

            Aturan penting:
            1. Pastikan tingkat bahasa dan kompleksitas soal benar-benar cocok untuk siswa $gradeLabel.
            2. Untuk soal hitungan atau sains, verifikasi ulang perhitungan agar tepat 1 pilihan yang benar (correctIndex 0 sampai ${optionCount - 1}).
            3. Berikan variasi sub-topik yang seimbang jika fokus materi bersifat umum.
            4. Tulis pembahasan yang padat dan langsung pada inti konsep (2-3 kalimat).
            5. Jika mata pelajaran adalah Bahasa Inggris, gunakan teks soal & pilihan dalam Bahasa Inggris yang sesuai level kelas, sementara pembahasan boleh menggunakan Bahasa Indonesia agar mudah dipahami siswa.
        """.trimIndent()

        onProgress("Menyusun soal $subject untuk $gradeLabel...")

        val jsonString = runWithFallback(
            primary = primaryStructuredModel,
            fallback = fallbackStructuredModel
        ) { model ->
            val buffer = StringBuilder()
            var chunkCounter = 0
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    chunkCounter++
                    if (chunkCounter % 4 == 0) {
                        val approxQuestions = "\"questionText\"".toRegex().findAll(buffer).count()
                        if (approxQuestions > 0) {
                            onProgress("Menghasilkan soal ke-$approxQuestions dari $questionCount...")
                        }
                    }
                }
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Gemini AI mengembalikan respons kosong.")
        }

        val json = JSONObject(jsonString)
        val examTitle = json.optString("examTitle").ifBlank {
            "${examType.label} $subject - $gradeLabel"
        }
        val questionsArray = json.getJSONArray("questions")
        val parsedQuestions = mutableListOf<GeneratedQuestion>()

        for (i in 0 until questionsArray.length()) {
            val item = questionsArray.getJSONObject(i)
            val questionText = item.getString("questionText").trim()
            val rawOptions = item.getJSONArray("options")
            val cleanedOptions = (0 until rawOptions.length()).map { idx ->
                rawOptions.getString(idx).trim().replace(OPTION_PREFIX_REGEX, "")
            }.filter { it.isNotEmpty() }

            if (questionText.isBlank() || cleanedOptions.size < 4) {
                continue
            }

            val finalOptions = cleanedOptions.take(optionCount)
            val rawCorrectIndex = item.optInt("correctIndex", 0)
            val safeCorrectIndex = rawCorrectIndex.coerceIn(0, finalOptions.lastIndex)
            val explanation = item.optString("explanation").trim()
                .ifBlank { "Jawaban yang tepat adalah pilihan ${'A' + safeCorrectIndex}." }
            val topicTag = item.optString("topicTag").trim().ifBlank { subject }

            parsedQuestions.add(
                GeneratedQuestion(
                    questionText = questionText,
                    options = finalOptions,
                    correctOptionIndex = safeCorrectIndex,
                    explanation = explanation,
                    topicTag = topicTag
                )
            )
        }

        if (parsedQuestions.isEmpty()) {
            throw IllegalStateException("Gagal memproses soal yang dihasilkan AI. Silakan coba lagi.")
        }

        return GeneratedExam(
            title = examTitle,
            questions = parsedQuestions
        )
    }

    suspend fun explainQuestionInDepth(
        gradeLabel: String,
        subject: String,
        questionText: String,
        options: List<String>,
        correctIndex: Int
    ): String {
        val optionsText = options.mapIndexed { idx, opt ->
            "${'A' + idx}. $opt"
        }.joinToString("\n")
        val correctLetter = ('A' + correctIndex).toString()

        val prompt = """
            Siswa $gradeLabel sedang mempelajari mata pelajaran $subject dan ingin memahami soal berikut lebih dalam:

            Pertanyaan:
            $questionText

            Pilihan Jawaban:
            $optionsText

            Kunci Jawaban: $correctLetter

            Berikan penjelasan langkah demi langkah yang ramah untuk siswa $gradeLabel:
            1. Konsep dasar yang diuji.
            2. Cara menyelesaikan atau menganalisis soal hingga mendapat jawaban $correctLetter.
            3. Mengapa pilihan lainnya kurang tepat (secara singkat).
            Gunakan Bahasa Indonesia yang jelas dan mudah dicerna.
        """.trimIndent()

        return runWithFallback(
            primary = primaryTutorModel,
            fallback = fallbackTutorModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString().ifBlank {
                throw IllegalStateException("Penjelasan AI kosong.")
            }
        }
    }
}
