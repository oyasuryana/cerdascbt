package com.example.domain

enum class EducationLevel(
    val shortName: String,
    val fullName: String,
    val grades: IntRange,
    val optionCount: Int,
    val description: String
) {
    SD(
        shortName = "SD",
        fullName = "Sekolah Dasar (SD)",
        grades = 1..6,
        optionCount = 4,
        description = "Kelas 1 – 6 (4 Pilihan A–D)"
    ),
    SMP(
        shortName = "SMP",
        fullName = "Sekolah Menengah Pertama (SMP)",
        grades = 7..9,
        optionCount = 4,
        description = "Kelas VII – IX (4 Pilihan A–D)"
    ),
    SMA(
        shortName = "SMA",
        fullName = "Sekolah Menengah Atas (SMA)",
        grades = 10..12,
        optionCount = 5,
        description = "Kelas X – XII (5 Pilihan A–E)"
    ),
    SMK(
        shortName = "SMK",
        fullName = "Sekolah Menengah Kejuruan (SMK)",
        grades = 10..12,
        optionCount = 5,
        description = "Kelas X – XII Kejuruan (5 Pilihan A–E)"
    );

    companion object {
        fun fromName(value: String?): EducationLevel =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: SD
    }
}

enum class ExamType(val label: String, val subtitle: String) {
    ULANGAN_HARIAN("Ulangan Harian", "Fokus materi bab tertentu"),
    PTS("PTS / UTS", "Penilaian Tengah Semester"),
    PAS("PAS / UAS", "Penilaian Akhir Semester"),
    TRY_OUT("Latihan Ujian / HOTS", "Soal penalaran & evaluasi akhir");

    companion object {
        fun fromName(value: String?): ExamType =
            entries.firstOrNull { it.name == value || it.label == value } ?: ULANGAN_HARIAN
    }
}

enum class DifficultyLevel(val label: String) {
    MUDAH("Mudah"),
    SEDANG("Sedang"),
    SULIT("Sulit / HOTS");

    companion object {
        fun fromLabel(value: String?): DifficultyLevel =
            entries.firstOrNull { it.label == value || it.name.equals(value, ignoreCase = true) } ?: SEDANG
    }
}

object EducationCatalog {

    val smkMajors: List<String> = listOf(
        "Umum / Semua Jurusan",
        "Rekayasa Perangkat Lunak (RPL / PPLG)",
        "Teknik Komputer & Jaringan (TJKT)",
        "Akuntansi & Keuangan Lembaga (AKL)",
        "Desain Komunikasi Visual (DKV)",
        "Manajemen Perkantoran (MPLB)",
        "Bisnis Digital & Pemasaran",
        "Teknik Otomotif (TKR / TSM)"
    )

    fun formatGrade(level: EducationLevel, grade: Int): String {
        val roman = when (grade) {
            7 -> "VII"
            8 -> "VIII"
            9 -> "IX"
            10 -> "X"
            11 -> "XI"
            12 -> "XII"
            else -> grade.toString()
        }
        return "Kelas $roman ${level.shortName}"
    }

    fun subjectsFor(
        level: EducationLevel,
        grade: Int,
        vocationalMajor: String? = null
    ): List<String> {
        return when (level) {
            EducationLevel.SD -> {
                if (grade <= 3) {
                    listOf(
                        "Matematika",
                        "Bahasa Indonesia",
                        "Pendidikan Pancasila (PPKn)",
                        "Pendidikan Agama & Budi Pekerti",
                        "Bahasa Inggris",
                        "PJOK",
                        "Seni & Budaya"
                    )
                } else {
                    listOf(
                        "Matematika",
                        "Bahasa Indonesia",
                        "IPAS (IPA & IPS)",
                        "Pendidikan Pancasila (PPKn)",
                        "Bahasa Inggris",
                        "Pendidikan Agama & Budi Pekerti",
                        "PJOK",
                        "Seni & Budaya"
                    )
                }
            }

            EducationLevel.SMP -> listOf(
                "Matematika",
                "Bahasa Indonesia",
                "Bahasa Inggris",
                "IPA (Ilmu Pengetahuan Alam)",
                "IPS (Ilmu Pengetahuan Sosial)",
                "Pendidikan Pancasila (PPKn)",
                "Informatika",
                "Pendidikan Agama & Budi Pekerti",
                "PJOK",
                "Seni Budaya"
            )

            EducationLevel.SMA -> listOf(
                "Matematika Wajib",
                "Matematika Tingkat Lanjut",
                "Bahasa Indonesia",
                "Bahasa Inggris",
                "Fisika",
                "Kimia",
                "Biologi",
                "Ekonomi",
                "Sosiologi",
                "Geografi",
                "Sejarah",
                "Informatika",
                "Pendidikan Pancasila (PPKn)",
                "Pendidikan Agama & Budi Pekerti"
            )

            EducationLevel.SMK -> {
                val base = mutableListOf(
                    "Matematika",
                    "Bahasa Indonesia",
                    "Bahasa Inggris",
                    "Informatika",
                    "Projek IPAS",
                    "Sejarah",
                    "Pendidikan Pancasila (PPKn)",
                    "Pendidikan Agama & Budi Pekerti",
                    "Projek Kreatif & Kewirausahaan"
                )
                val majorSpecific = when {
                    vocationalMajor.isNullOrBlank() || vocationalMajor.startsWith("Umum") -> listOf(
                        "Dasar Kejuruan & K3LH",
                        "Pemrograman & Logika Dasar",
                        "Akuntansi & Administrasi Dasar"
                    )
                    vocationalMajor.contains("RPL") || vocationalMajor.contains("PPLG") -> listOf(
                        "Pemrograman Berorientasi Objek",
                        "Basis Data & SQL",
                        "Pemrograman Web & Mobile"
                    )
                    vocationalMajor.contains("TJKT") -> listOf(
                        "Administrasi Infrastruktur Jaringan",
                        "Teknologi Layanan Jaringan",
                        "Keamanan Jaringan & Server"
                    )
                    vocationalMajor.contains("AKL") -> listOf(
                        "Akuntansi Keuangan",
                        "Akuntansi Perusahaan Dagang & Jasa",
                        "Perpajakan & Komputer Akuntansi"
                    )
                    vocationalMajor.contains("DKV") -> listOf(
                        "Desain Grafis & Tipografi",
                        "Fotografi & Videografi",
                        "Desain Publikasi & Branding"
                    )
                    vocationalMajor.contains("MPLB") -> listOf(
                        "Korespondensi & Kearsipan",
                        "Otomatisasi Tata Kelola Perkantoran",
                        "Layanan Bisnis & Humas"
                    )
                    vocationalMajor.contains("Bisnis Digital") -> listOf(
                        "Digital Marketing & E-Commerce",
                        "Komunikasi Bisnis",
                        "Pengelolaan Usaha Ritel"
                    )
                    vocationalMajor.contains("Otomotif") -> listOf(
                        "Pemeliharaan Mesin Kendaraan",
                        "Sistem Kelistrikan Otomotif",
                        "Chasis & Pemindah Tenaga"
                    )
                    else -> emptyList()
                }
                base + majorSpecific
            }
        }
    }

    fun parseSubjectsCsv(csv: String): List<String> =
        csv.split("||").map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    fun encodeSubjectsCsv(subjects: List<String>): String =
        subjects.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("||")
}
