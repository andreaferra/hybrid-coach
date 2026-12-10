package it.andreaferra.hybridcoach.summary

/*
 * Tutte le costanti delle formule di carico, doppioni e prontezza in un solo posto.
 * Le formule che le usano sono documentate nei rispettivi file (Load.kt, Dedup.kt, Readiness.kt);
 * qui c'è il "perché" di ogni numero. Cambiare un valore cambia i calcoli di tutto lo storico
 * (i carichi si ricalcolano sempre dai dati grezzi): ricordati di aggiornare anche i testi in Help.
 */
object CoachConfig {

    /** Doppioni: vedi Dedup.kt. */
    object Dedup {
        /** Due sedute senza durata nota sono la stessa se iniziano entro questo intervallo (minuti). */
        const val START_TOLERANCE_MIN = 10L
        /** Durate "quasi uguali": differenza entro questi secondi... */
        const val DURATION_TOLERANCE_SEC = 180
        /** ...oppure entro questa frazione della più lunga. */
        const val DURATION_TOLERANCE_FRACTION = 0.15
        /**
         * Sovrapposizione: due sedute dello stesso tipo con durata nota sono la stessa se si sovrappongono
         * per più di questi minuti (tolleranza per orologi non allineati e per il riscaldamento che
         * "sconfina" di qualche minuto nella seduta successiva)...
         */
        const val OVERLAP_TOLERANCE_MIN = 5L
        /** ...oppure per almeno questa frazione della più corta (serve per sedute più brevi della tolleranza). */
        const val OVERLAP_MIN_FRACTION = 0.5
        /** Sedute dello stesso tipo separate da al massimo questi minuti: possibile riscaldamento + seduta. */
        const val CONSECUTIVE_GAP_MIN = 10L
    }

    /** Carico per attività (scala tipo TSS, 1 h alla soglia ≈ 100): vedi Load.kt, prima parte. */
    object Load {
        /** Frazione della riserva cardiaca considerata soglia (≈ FC di soglia lattato di un amatore). */
        const val THRESHOLD_HRR = 0.85
        /** Coefficienti del TRIMP di Banister (valori per uomo). */
        const val TRIMP_A = 0.64
        const val TRIMP_B = 1.92
        /** Un'ora di bici senza alcun dato: un'uscita moderata (IF ~0,75). */
        const val RIDE_LOAD_PER_HOUR = 55.0
        /** RPE di riserva per gli sport aerobici senza alcun dato (la forza usa Gym.FALLBACK_RPE). */
        const val FALLBACK_RPE_OTHER = 5
    }

    /** Palestra / forza: carico da session-RPE, vedi Load.kt. */
    object Gym {
        /**
         * Session-RPE (Foster): carico = minuti × RPE(1-10) × k.
         * k = 47,5 / (60 × 7) ≈ 0,113: un'ora a RPE 7 ≈ 47 punti, come un'ora in Z2 in bici
         * (IF ~0,7 → 49 TSS). Lineare nell'RPE (non al quadrato come gli sport aerobici):
         * in palestra la fatica cresce con la durata delle serie, non con la "velocità".
         */
        const val SRPE_K = 0.113
        /** Minuti stimati per una serie, recupero compreso (la palestra dell'app non ha una durata). */
        const val MINUTES_PER_SET = 3
        /** RPE quando non c'è né l'RPE né nulla per stimarlo (né FC né serie). */
        const val FALLBACK_RPE = 6.0
        /**
         * Stima dell'RPE dalla FC media in % della riserva cardiaca (HRR). In palestra la FC media resta
         * bassa anche quando la seduta è dura (pause tra le serie): una media al 55% della riserva è già
         * una seduta pesante. Punti (HRR, RPE) interpolati linearmente.
         */
        val RPE_FROM_HRR = listOf(0.25 to 4.0, 0.40 to 6.0, 0.55 to 8.0, 0.70 to 9.5)
        /** Stima dell'RPE dal numero di serie allenanti della seduta: punti (serie, RPE). */
        val RPE_FROM_SETS = listOf(6.0 to 5.0, 15.0 to 6.5, 25.0 to 8.0)
        /** Peso della stima da FC rispetto a quella dalle serie quando ci sono entrambe. */
        const val HR_ESTIMATE_WEIGHT = 0.6
    }

    /** Fatica e forma (modello di Banister / PMC): vedi Load.kt, seconda parte. */
    object Pmc {
        /** Costante di tempo della fatica (ATL), giorni. */
        const val ATL_DAYS = 7.0
        /** Costante di tempo della forma (CTL), giorni. */
        const val CTL_DAYS = 42.0
        /**
         * Costante di tempo della fatica muscolare (solo forza), giorni. La fatica neuromuscolare
         * (DOMS, recupero delle fibre) si smaltisce in 2-4 giorni, diversamente da quella aerobica.
         */
        const val MUSCLE_ATL_DAYS = 3.5
    }

    /** Prontezza: vedi Readiness.kt. Pesi dei componenti (si ridistribuiscono se manca un dato). */
    object Readiness {
        const val W_SLEEP_NIGHT = 0.20
        const val W_SLEEP_3 = 0.10
        const val W_HRV = 0.25
        const val W_RHR = 0.15
        const val W_LOAD = 0.20
        const val W_STRENGTH = 0.10
        /** Componenti minimi con dati per dare un punteggio. */
        const val MIN_COMPONENTS = 2
        /** Giorni minimi di storico per confrontare HRV e FC a riposo con la media. */
        const val MIN_HISTORY = 4
        /** Sonno: ore per punteggio 0 e 100. */
        const val SLEEP_ZERO_H = 5.0
        const val SLEEP_FULL_H = 8.0
        /** Forma minima (CTL) perché il rapporto ATL/CTL abbia senso. */
        const val MIN_CTL = 5.0
    }
}
