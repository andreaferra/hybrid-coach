package it.andreaferra.hybridcoach.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SleepCalcTest {

    private val min = 60_000L
    private fun stage(fromMin: Long, toMin: Long, type: Int) = SleepStage(fromMin * min, toMin * min, type)

    @Test
    fun `conta solo le fasi di sonno, non il tempo a letto da sveglio`() {
        // A letto 23:00-07:00 (480 min): 20 min sveglio all'inizio, 15 min sveglio a metà notte, 10 min alla fine
        val s = SleepSession(
            0, 480 * min,
            listOf(
                stage(0, 20, StageType.AWAKE_IN_BED),
                stage(20, 200, StageType.LIGHT),
                stage(200, 215, StageType.AWAKE),
                stage(215, 320, StageType.DEEP),
                stage(320, 470, StageType.REM),
                stage(470, 480, StageType.AWAKE),
            ),
            "garmin",
        )
        assertEquals(435L, asleepMinutes(s)) // 180 + 105 + 150
    }

    @Test
    fun `senza fasi usa la durata della sessione`() {
        assertEquals(480L, asleepMinutes(SleepSession(0, 480 * min, emptyList(), "x")))
    }

    @Test
    fun `fasi solo sconosciute contano come sonno`() {
        val s = SleepSession(0, 480 * min, listOf(stage(10, 460, StageType.UNKNOWN)), "x")
        assertEquals(450L, asleepMinutes(s))
    }

    @Test
    fun `due app con lo stesso sonno non si sommano, pisolino della stessa app si`() {
        val garminNotte = SleepSession(0, 480 * min, listOf(stage(0, 420, StageType.LIGHT)), "garmin")
        val garminPisolino = SleepSession(900 * min, 930 * min, listOf(stage(900, 930, StageType.SLEEPING)), "garmin")
        val samsungNotte = SleepSession(0, 480 * min, listOf(stage(0, 400, StageType.LIGHT)), "samsung")
        assertEquals(7.5, asleepHoursForDay(listOf(garminNotte, garminPisolino, samsungNotte))!!, 0.001)
        assertNull(asleepHoursForDay(emptyList()))
    }
}

class SleepStagesTest {
    private val min = 60_000L
    private fun stage(fromMin: Long, toMin: Long, type: Int) = SleepStage(fromMin * min, toMin * min, type)

    @org.junit.Test
    fun `minuti per fase e notte principale`() {
        val notte = SleepSession(
            0, 480 * min,
            listOf(stage(0, 20, StageType.AWAKE_IN_BED), stage(20, 200, StageType.LIGHT), stage(200, 320, StageType.DEEP), stage(320, 480, StageType.REM)),
            "garmin",
        )
        val pisolino = SleepSession(900 * min, 930 * min, emptyList(), "garmin")
        org.junit.Assert.assertEquals(StageMinutes(deep = 120, light = 180, rem = 160, awake = 20), stageMinutes(notte))
        org.junit.Assert.assertEquals(StageMinutes(deep = 120, light = 180, rem = 160, awake = 20, other = 30), stageMinutesForDay(listOf(notte, pisolino)))
        org.junit.Assert.assertEquals(480 * min, mainNight(listOf(pisolino, notte))!!.endMs)
    }
}
