package it.andreaferra.hybridcoach.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class BackupTest {

    private val backup = BackupFile(
        exportedAt = "2026-12-08T17:30",
        settings = BackupSettings("i123", "Granfondo", "a@b.it"),
        gym = listOf(GymRow(20430, "Squat", 4, 6, 100.0, 8), GymRow(20430, "Stacco", 3, 5, 120.0)),
        manual = listOf(ManualRow(20429, 1080, "RIDE", "Uscita", 90, 45.0, 6)),
        templates = listOf(TemplateRow("Gambe", """[{"exercise":"Squat","sets":4,"reps":6}]""")),
    )

    @Test
    fun `andata e ritorno in JSON`() {
        val text = encodeBackup(backup)
        assertFalse("niente segreti nel file", text.contains("apiKey", ignoreCase = true) || text.contains("token", ignoreCase = true))
        assertEquals(backup, decodeBackup(text))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `file sbagliato`() {
        decodeBackup("""{"ciao": 1}""")
    }

    @Test
    fun `il ripristino aggiunge solo cio che manca`() {
        val plan = planRestore(
            backup,
            existingGym = listOf(GymRow(20430, "Squat", 4, 6, 100.0, 8)),
            existingManual = emptyList(),
            existingTemplates = listOf(TemplateRow("gambe", "[]")),
        )
        assertEquals(listOf("Stacco"), plan.gym.map { it.exercise })
        assertEquals(1, plan.manual.size)
        assertEquals(0, plan.templates.size)
        assertEquals(2, plan.total)
    }
}

class UpdateTagTest {
    @org.junit.Test
    fun `numero di build dal tag`() {
        org.junit.Assert.assertEquals(12, it.andreaferra.hybridcoach.update.buildNumberFromTag("build-12"))
        org.junit.Assert.assertEquals(null, it.andreaferra.hybridcoach.update.buildNumberFromTag("v1.0"))
    }

    @org.junit.Test
    fun `sceglie la build con il numero piu alto, non la prima`() {
        val r = it.andreaferra.hybridcoach.update.latestOf(listOf("build-9" to "u9", "build-14" to "u14", "build-12" to "u12", "altro" to "x"))
        org.junit.Assert.assertEquals(14, r?.buildNumber)
        org.junit.Assert.assertEquals("u14", r?.url)
    }
}
