package it.andreaferra.hybridcoach.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {

    private val backup = BackupFile(
        exportedAt = "2026-12-08T17:30",
        settings = BackupSettings("i123", "Granfondo", "a@b.it", 250, 177, lthr = 158, sleepNeedMin = 450, morningNotification = true, morningMinute = 390),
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

    @Test
    fun `un backup vecchio, senza i campi nuovi, si legge ancora`() {
        val old = """{"format":"hybrid-coach-backup","version":1,"exportedAt":"2026-12-08T17:30","settings":{"intervalsAthleteId":"i123","ftpW":250}}"""
        assertEquals(BackupSettings("i123", ftpW = 250), decodeBackup(old).settings)
    }

    @Test
    fun `righe uguali nello stesso giorno tornano tutte, e ripetere il ripristino non le raddoppia`() {
        val block = GymRow(20430, "Squat", 1, 5, 100.0)
        val b = backup.copy(gym = listOf(block, block, block), manual = emptyList(), templates = emptyList())
        fun plan(existing: List<GymRow>) = planRestore(b, existing, emptyList(), emptyList()).gym.size
        assertEquals(3, plan(emptyList()))
        assertEquals(2, plan(listOf(block)))
        assertEquals(0, plan(listOf(block, block, block)))
    }

    @Test
    fun `righe impossibili scartate e contate, il resto si ripristina`() {
        val b = backup.copy(
            gym = backup.gym + GymRow(20430, "Squat", -4, 6) + GymRow(99_999_999, "Squat", 4, 6) + GymRow(20430, "Squat", 4, 6, Double.NaN),
            manual = backup.manual + ManualRow(20429, 5000, "RIDE", "Uscita", 90) + ManualRow(20429, null, "RIDE", "Uscita", Int.MAX_VALUE),
        )
        val plan = planRestore(b, emptyList(), emptyList(), emptyList())
        assertEquals(backup.gym, plan.gym)
        assertEquals(backup.manual, plan.manual)
        assertEquals(5, plan.invalid)
    }

    @Test
    fun `impostazioni fuori intervallo ignorate, quelle buone restano`() {
        val s = BackupSettings("i123", ftpW = 9999, maxHr = 177, lthr = 20, sleepNeedMin = 450, morningNotification = true, morningMinute = 5000).sanitized()
        assertEquals(BackupSettings("i123", maxHr = 177, sleepNeedMin = 450, morningNotification = true), s)
        assertEquals(backup.settings, backup.settings.sanitized())
    }

    @Test
    fun `file troppo grande rifiutato senza leggerlo tutto`() {
        assertEquals(10, readLimited(ByteArray(10).inputStream(), max = 10).size)
        val e = assertThrows(IllegalArgumentException::class.java) { readLimited(ByteArray(20_000).inputStream(), max = 10_000) }
        assertTrue(e.message!!.contains("troppo grande"))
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
