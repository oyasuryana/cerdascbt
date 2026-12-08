package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.StudentProfileEntity
import com.example.domain.DifficultyLevel
import com.example.domain.EducationCatalog
import com.example.domain.EducationLevel
import com.example.domain.ExamType
import com.example.ui.viewmodel.ExamGenerationUiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExamConfigScreen(
    profile: StudentProfileEntity,
    preselectedSubject: String?,
    preselectedTopic: String?,
    generationState: ExamGenerationUiState,
    onGenerateExam: (
        subject: String,
        examType: ExamType,
        difficulty: DifficultyLevel,
        questionCount: Int,
        durationMinutes: Int,
        topicFocus: String
    ) -> Unit,
    onExamGenerated: (Long) -> Unit,
    onResetGeneration: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val level = remember(profile.educationLevel) {
        EducationLevel.fromName(profile.educationLevel)
    }
    val gradeLabel = remember(level, profile.grade) {
        EducationCatalog.formatGrade(level, profile.grade)
    }
    val profileSubjects = remember(profile.selectedSubjectsCsv) {
        EducationCatalog.parseSubjectsCsv(profile.selectedSubjectsCsv)
    }
    val allCurriculumSubjects = remember(level, profile.grade, profile.vocationalMajor, profileSubjects) {
        (profileSubjects + EducationCatalog.subjectsFor(
            level,
            profile.grade,
            profile.vocationalMajor.ifBlank { null }
        )).distinct()
    }

    var showAllSubjects by rememberSaveable { mutableStateOf(false) }
    val displayedSubjects = if (showAllSubjects) allCurriculumSubjects else profileSubjects

    var selectedSubject by rememberSaveable(preselectedSubject, profile.selectedSubjectsCsv) {
        mutableStateOf(
            preselectedSubject?.takeIf { it.isNotBlank() }
                ?: profileSubjects.firstOrNull()
                ?: allCurriculumSubjects.first()
        )
    }
    var selectedExamType by rememberSaveable { mutableStateOf(ExamType.ULANGAN_HARIAN) }
    var selectedDifficulty by rememberSaveable(profile.preferredDifficulty) {
        mutableStateOf(DifficultyLevel.fromLabel(profile.preferredDifficulty))
    }
    var selectedQuestionCount by rememberSaveable { mutableIntStateOf(10) }
    var selectedDurationMinutes by rememberSaveable { mutableIntStateOf(15) }
    var topicFocus by rememberSaveable(preselectedTopic) {
        mutableStateOf(preselectedTopic.orEmpty())
    }

    LaunchedEffect(generationState) {
        if (generationState is ExamGenerationUiState.Success) {
            val sessionId = generationState.sessionId
            onResetGeneration()
            onExamGenerated(sessionId)
        }
    }

    val isGenerating = generationState is ExamGenerationUiState.Generating

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Siapkan Ujian CBT", fontWeight = FontWeight.Bold)
                        Text(
                            text = gradeLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        enabled = !isGenerating,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Kembali"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.widthIn(max = 680.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Subject Picker
                ConfigCard(title = "Mata Pelajaran") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (showAllSubjects) "Semua Mapel $gradeLabel" else "Mapel dari Profilmu",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = { showAllSubjects = !showAllSubjects },
                            enabled = !isGenerating
                        ) {
                            Text(if (showAllSubjects) "Mapel Profil Saja" else "Tampilkan Semua")
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        displayedSubjects.forEach { subject ->
                            val isSelected = selectedSubject == subject
                            FilterChip(
                                selected = isSelected,
                                onClick = { if (!isGenerating) selectedSubject = subject },
                                label = { Text(subject) },
                                leadingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null
                            )
                        }
                    }
                }

                // Exam Type
                ConfigCard(title = "Jenis Latihan / Ujian") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExamType.entries.chunked(2).forEach { rowTypes ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowTypes.forEach { type ->
                                    val isSelected = selectedExamType == type
                                    Card(
                                        onClick = { if (!isGenerating) selectedExamType = type },
                                        shape = RoundedCornerShape(14.dp),
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (isSelected) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerLow
                                            }
                                        ),
                                        border = BorderStroke(
                                            width = if (isSelected) 2.dp else 1.dp,
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                                            }
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Text(
                                                text = type.label,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = type.subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Topic Focus + Difficulty
                ConfigCard(title = "Materi & Tingkat Kesulitan") {
                    OutlinedTextField(
                        value = topicFocus,
                        onValueChange = { if (!isGenerating) topicFocus = it },
                        label = { Text("Fokus Bab / Topik (opsional)") },
                        placeholder = { Text("Kosongkan untuk materi menyeluruh") },
                        singleLine = true,
                        enabled = !isGenerating,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("topic_focus_input")
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Tingkat Kesulitan",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DifficultyLevel.entries.forEach { diff ->
                            FilterChip(
                                selected = selectedDifficulty == diff,
                                onClick = { if (!isGenerating) selectedDifficulty = diff },
                                label = { Text(diff.label) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Question count & Timer
                ConfigCard(title = "Jumlah Soal & Durasi Timer") {
                    Text(
                        text = "Jumlah Soal (${level.optionCount} opsi jawaban per soal)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(5, 10, 15, 20).forEach { count ->
                            FilterChip(
                                selected = selectedQuestionCount == count,
                                onClick = { if (!isGenerating) selectedQuestionCount = count },
                                label = { Text("$count Soal", maxLines = 1) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Timer,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Batas Waktu Ujian",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(10, 15, 30, 45, 0).forEach { mins ->
                            FilterChip(
                                selected = selectedDurationMinutes == mins,
                                onClick = { if (!isGenerating) selectedDurationMinutes = mins },
                                label = {
                                    Text(if (mins == 0) "Tanpa Batas" else "$mins Menit")
                                }
                            )
                        }
                    }
                }

                // Generation Status / Error Feedback
                if (generationState is ExamGenerationUiState.Generating) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 3.dp
                            )
                            Column {
                                Text(
                                    text = "Gemini AI sedang menyusun soal...",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = generationState.statusMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                } else if (generationState is ExamGenerationUiState.Error) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = "Gagal",
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Gagal Membuat Soal",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = generationState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }

                // Primary Generate CTA
                Button(
                    onClick = {
                        onGenerateExam(
                            selectedSubject,
                            selectedExamType,
                            selectedDifficulty,
                            selectedQuestionCount,
                            selectedDurationMinutes,
                            topicFocus
                        )
                    },
                    enabled = !isGenerating,
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .testTag("generate_exam_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isGenerating) "Menyusun Soal..." else "Generate Soal dengan Gemini AI",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun ConfigCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}
