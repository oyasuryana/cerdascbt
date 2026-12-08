package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ProfileEditorScreen(
    existingProfile: StudentProfileEntity?,
    isOnboarding: Boolean,
    onSaveProfile: (
        name: String,
        level: EducationLevel,
        grade: Int,
        vocationalMajor: String,
        subjects: List<String>,
        difficulty: DifficultyLevel
    ) -> Unit,
    modifier: Modifier = Modifier
) {
    val initialLevel = remember(existingProfile) {
        EducationLevel.fromName(existingProfile?.educationLevel)
    }
    var studentName by rememberSaveable(existingProfile) {
        mutableStateOf(existingProfile?.name.orEmpty())
    }
    var selectedLevel by rememberSaveable(existingProfile) {
        mutableStateOf(initialLevel)
    }
    var selectedGrade by rememberSaveable(existingProfile) {
        mutableIntStateOf(
            existingProfile?.grade?.takeIf { it in initialLevel.grades } ?: initialLevel.grades.first
        )
    }
    var selectedMajor by rememberSaveable(existingProfile) {
        mutableStateOf(
            existingProfile?.vocationalMajor?.takeIf { it.isNotBlank() }
                ?: EducationCatalog.smkMajors.first()
        )
    }
    var selectedSubjects by remember(existingProfile) {
        val parsed = existingProfile?.selectedSubjectsCsv
            ?.let { EducationCatalog.parseSubjectsCsv(it) }
            .orEmpty()
        mutableStateOf(
            parsed.ifEmpty {
                EducationCatalog.subjectsFor(initialLevel, initialLevel.grades.first, selectedMajor)
                    .take(4)
            }
        )
    }
    var selectedDifficulty by rememberSaveable(existingProfile) {
        mutableStateOf(DifficultyLevel.fromLabel(existingProfile?.preferredDifficulty))
    }
    var customSubjectInput by rememberSaveable { mutableStateOf("") }
    var majorMenuExpanded by remember { mutableStateOf(false) }

    val availableSubjects = remember(selectedLevel, selectedGrade, selectedMajor, selectedSubjects) {
        val base = EducationCatalog.subjectsFor(
            selectedLevel,
            selectedGrade,
            if (selectedLevel == EducationLevel.SMK) selectedMajor else null
        )
        (base + selectedSubjects).distinct()
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val content: @Composable (PaddingValues) -> Unit = { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.widthIn(max = 680.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // Header card
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(52.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.School,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isOnboarding) "Selamat Datang di CerdasCBT" else "Profil Belajar Siswa",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Atur jenjang pendidikan, kelas, dan mata pelajaran. Gemini AI akan membuat soal CBT yang tepat sesuai profilmu.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        }
                    }
                }

                // 1. Nama Siswa
                SectionCard(
                    title = "Identitas Siswa",
                    icon = Icons.Outlined.Badge
                ) {
                    OutlinedTextField(
                        value = studentName,
                        onValueChange = { studentName = it },
                        label = { Text("Nama Lengkap / Panggilan") },
                        placeholder = { Text("Contoh: Rizky Ramadhan") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("student_name_input")
                    )
                }

                // 2. Jenjang Pendidikan & Kelas
                SectionCard(
                    title = "Jenjang Pendidikan & Kelas",
                    icon = Icons.Filled.School
                ) {
                    Text(
                        text = "Pilih Jenjang (SD hingga SMA/SMK)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        EducationLevel.entries.chunked(2).forEach { rowLevels ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowLevels.forEach { level ->
                                    val isSelected = selectedLevel == level
                                    Card(
                                        onClick = {
                                            selectedLevel = level
                                            val newGrade = level.grades.first
                                            selectedGrade = newGrade
                                            selectedSubjects = EducationCatalog.subjectsFor(
                                                level,
                                                newGrade,
                                                if (level == EducationLevel.SMK) selectedMajor else null
                                            ).take(4)
                                        },
                                        shape = RoundedCornerShape(16.dp),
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
                                                MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                            }
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("level_card_${level.name}")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = level.shortName,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isSelected) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurface
                                                    }
                                                )
                                                if (isSelected) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Check,
                                                        contentDescription = "Dipilih",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = level.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Pilih Tingkat Kelas",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        selectedLevel.grades.forEach { grade ->
                            val isSelected = selectedGrade == grade
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    selectedGrade = grade
                                    val validDefaults = EducationCatalog.subjectsFor(
                                        selectedLevel,
                                        grade,
                                        if (selectedLevel == EducationLevel.SMK) selectedMajor else null
                                    )
                                    val retained = selectedSubjects.filter { it in validDefaults }
                                    selectedSubjects = retained.ifEmpty { validDefaults.take(4) }
                                },
                                label = {
                                    Text(
                                        text = EducationCatalog.formatGrade(selectedLevel, grade),
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                leadingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                modifier = Modifier.testTag("grade_chip_$grade")
                            )
                        }
                    }

                    AnimatedVisibility(visible = selectedLevel == EducationLevel.SMK) {
                        Column(modifier = Modifier.padding(top = 16.dp)) {
                            Text(
                                text = "Kompetensi Keahlian / Jurusan SMK",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            ExposedDropdownMenuBox(
                                expanded = majorMenuExpanded,
                                onExpandedChange = { majorMenuExpanded = !majorMenuExpanded }
                            ) {
                                OutlinedTextField(
                                    value = selectedMajor,
                                    onValueChange = {},
                                    readOnly = true,
                                    trailingIcon = {
                                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = majorMenuExpanded)
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                        .fillMaxWidth()
                                        .testTag("smk_major_dropdown")
                                )
                                ExposedDropdownMenu(
                                    expanded = majorMenuExpanded,
                                    onDismissRequest = { majorMenuExpanded = false }
                                ) {
                                    EducationCatalog.smkMajors.forEach { major ->
                                        DropdownMenuItem(
                                            text = { Text(major) },
                                            onClick = {
                                                selectedMajor = major
                                                majorMenuExpanded = false
                                                selectedSubjects = EducationCatalog.subjectsFor(
                                                    EducationLevel.SMK,
                                                    selectedGrade,
                                                    major
                                                ).take(5)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Mata Pelajaran yang Diujikan
                SectionCard(
                    title = "Mata Pelajaran yang Diujikan",
                    icon = Icons.Outlined.AutoStories
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${selectedSubjects.size} mapel dipilih",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = { selectedSubjects = availableSubjects }
                            ) {
                                Text("Pilih Semua")
                            }
                            TextButton(
                                onClick = {
                                    selectedSubjects = availableSubjects.take(2)
                                }
                            ) {
                                Text("Reset")
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        availableSubjects.forEach { subject ->
                            val isSelected = subject in selectedSubjects
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    selectedSubjects = if (isSelected) {
                                        if (selectedSubjects.size > 1) selectedSubjects - subject else selectedSubjects
                                    } else {
                                        selectedSubjects + subject
                                    }
                                },
                                label = { Text(subject) },
                                leadingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = customSubjectInput,
                            onValueChange = { customSubjectInput = it },
                            label = { Text("Tambah mapel lain (opsional)") },
                            placeholder = { Text("Contoh: Bahasa Sunda") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("custom_subject_input")
                        )
                        OutlinedButton(
                            onClick = {
                                val cleaned = customSubjectInput.trim()
                                if (cleaned.isNotEmpty() && cleaned !in selectedSubjects) {
                                    selectedSubjects = selectedSubjects + cleaned
                                    customSubjectInput = ""
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .height(54.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("add_custom_subject_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = "Tambah mapel"
                            )
                        }
                    }
                }

                // 4. Tingkat Kesulitan Bawaan
                SectionCard(
                    title = "Preferensi Kesulitan Soal",
                    icon = Icons.Outlined.Tune
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DifficultyLevel.entries.forEach { difficulty ->
                            val isSelected = selectedDifficulty == difficulty
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedDifficulty = difficulty },
                                label = { Text(difficulty.label) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Save CTA
                Button(
                    onClick = {
                        val finalName = studentName.trim().ifBlank { "Siswa" }
                        onSaveProfile(
                            finalName,
                            selectedLevel,
                            selectedGrade,
                            if (selectedLevel == EducationLevel.SMK) selectedMajor else "",
                            selectedSubjects,
                            selectedDifficulty
                        )
                        if (!isOnboarding) {
                            scope.launch {
                                snackbarHostState.showSnackbar("Profil belajar tersimpan di SQLite!")
                            }
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("save_profile_button")
                ) {
                    Text(
                        text = if (isOnboarding) "Simpan & Mulai Belajar" else "Simpan Perubahan Profil",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (isOnboarding) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
            ) {
                content(innerPadding)
            }
        }
    } else {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { innerPadding ->
            content(innerPadding)
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            content()
        }
    }
}
