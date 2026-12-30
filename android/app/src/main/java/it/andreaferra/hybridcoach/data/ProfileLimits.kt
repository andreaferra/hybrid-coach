package it.andreaferra.hybridcoach.data

/** Intervalli plausibili del Profilo atleta: gli stessi per le impostazioni e per il ripristino di un backup. */
object ProfileLimits {
    val FTP_W = 50..600
    val MAX_HR = 120..230
    val LTHR = 100..210
    /** Bisogno di sonno in minuti: tra 5 e 11 ore. */
    val SLEEP_NEED_MIN = 5 * 60..11 * 60
    val MINUTE_OF_DAY = 0 until 24 * 60
}
