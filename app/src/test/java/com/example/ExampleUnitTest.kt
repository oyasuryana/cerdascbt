package com.example

import com.example.domain.EducationCatalog
import com.example.domain.EducationLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun educationCatalog_coversAllLevelsFromSd1ToSmaSmk12() {
        assertEquals(1..6, EducationLevel.SD.grades)
        assertEquals(7..9, EducationLevel.SMP.grades)
        assertEquals(10..12, EducationLevel.SMA.grades)
        assertEquals(10..12, EducationLevel.SMK.grades)

        assertEquals("Kelas 1 SD", EducationCatalog.formatGrade(EducationLevel.SD, 1))
        assertEquals("Kelas VIII SMP", EducationCatalog.formatGrade(EducationLevel.SMP, 8))
        assertEquals("Kelas XII SMA", EducationCatalog.formatGrade(EducationLevel.SMA, 12))
        assertEquals("Kelas XII SMK", EducationCatalog.formatGrade(EducationLevel.SMK, 12))
    }

    @Test
    fun educationCatalog_returnsRelevantSubjectsAndRoundTripsCsv() {
        val sdGrade1 = EducationCatalog.subjectsFor(EducationLevel.SD, 1)
        assertTrue("Matematika" in sdGrade1)

        val smkRpl = EducationCatalog.subjectsFor(
            level = EducationLevel.SMK,
            grade = 11,
            vocationalMajor = "Rekayasa Perangkat Lunak (RPL / PPLG)"
        )
        assertTrue(smkRpl.any { it.contains("Basis Data") })

        val encoded = EducationCatalog.encodeSubjectsCsv(listOf("Matematika", "Fisika", "Matematika"))
        val decoded = EducationCatalog.parseSubjectsCsv(encoded)
        assertEquals(listOf("Matematika", "Fisika"), decoded)
    }
}
