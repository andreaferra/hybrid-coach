package it.andreaferra.hybridcoach.summary

/*
 * Tutte le costanti delle formule di carico, doppioni e prontezza in un solo posto.
 * Le formule che le usano sono documentate nei rispettivi file (Load.kt, Dedup.kt, Readiness.kt);
 * qui c'è il "perché" di ogni numero. Cambiare un valore cambia i calcoli di tutto lo storico
 * (i carichi si ricalcolano sempre dai dati grezzi): ricordati di aggiornare anche i testi in Help.
 */
object CoachConfig {

    /**
     * Versione delle formule. I carichi non sono salvati nel DB (si ricalcolano sempre da 8 settimane di dati
     * grezzi e da 74 giorni di recupero), ma il riepilogo in cache e il widget contengono valori già calcolati:
     * quando cambia una formula si incrementa questo numero e la cache con una versione diversa si scarta
     * (migrazione di SummaryCache), così tutto lo storico mostrato viene ricalcolato con le regole nuove.
     *   1 = formule fino a dicembre 2026 (nessuna versione salvata = 0/1)
     *   2 = doppioni per sovrapposizione, session-RPE, prontezza su baseline 60 gg, export esteso
     *   3 = livello di forma aerobico e palestra (CTL separati per disciplina)
     *   4 = prontezza con fattori limitanti e punteggio del sonno dell'orologio
     *   5 = stato dell'allenamento aerobico come Garmin (al posto del punteggio aerobico)
     *   6 = VO2max stimato dalla potenza quando Garmin non lo manda
     *   7 = HRV da una sola fonte; VO2max Garmin "ultimo valore noto" e trend stimato da FC e potenza
     *   8 = prontezza "100 meno penalità" tarata su Garmin, tempo di recupero, baseline HRV di 180 giorni
     *   9 = ritaratura con un giorno a HRV bilanciata: sonno meno severo, HRV bassa più pesante, DS settimanale
     *  10 = Load Focus pesato per intensità (un minuto sopra soglia carica più di uno di fondo) e obiettivi per fascia
     *  11 = calcoli stile WHOOP: strain 0-21, strain target, bisogno di sonno dinamico, recovery %
     *  12 = sonnellini separati, Load Focus tarato su Garmin e assegnato per beneficio principale dell'uscita,
     *       stato HRV come Garmin, correzioni dal controllo dei calcoli (carico stimato nel Load Focus, prontezza
     *       senza dati fisiologici, partenza della forma, FC a riposo 0, sonno profondo 0, sonnellino nel debito)
     *       (le versioni 12 e 13 annunciate in precedenza non erano state applicate)
     *  13 = beneficio principale come Garmin: bassa/alta dalle zone di FC, anaerobico dalle zone di potenza
     *  14 = Load Focus tarato uscita per uscita su Garmin (3-30/12): palestra inclusa, camminate escluse,
     *       aerobico alto se FC media ≥ 85,5% della FC di soglia (o 80% della massima)
     *  15 = Load Focus con la palestra registrata solo nell'app; "quanto manca" tiene conto del totale che cresce
     */
    const val FORMULA_VERSION = 15

    /** Aggiornamenti in background con una fonte che non risponde (DataSources.kt). */
    object Refresh {
        /** Tentativi in più prima di mandare la notifica con dati incompleti: con le attese di WorkManager (30 s, 60 s, 120 s) sono pochi minuti. */
        const val NOTIFY_MAX_RETRIES = 3
    }

    /** Export per AI: vedi ExportFormatter.kt. */
    object Export {
        /** Dopo quanti giorni l'ultimo peso è considerato vecchio (avviso nell'export). */
        const val WEIGHT_STALE_DAYS = 14
    }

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

    /**
     * Livello di forma per disciplina (quanto sei allenato, non quanto sei riposato): vedi Fitness.kt.
     * Punteggi 0-100 con punti (x, punteggio) interpolati linearmente.
     */
    object Fitness {
        /**
         * Palestra, costanza: CTL del solo carico di forza (session-RPE). Una seduta da 60' a RPE 7 a settimana
         * ≈ 7, due ≈ 14, tre ≈ 20.
         */
        val STRENGTH_CTL_POINTS = listOf(0.0 to 0.0, 4.0 to 25.0, 8.0 to 45.0, 14.0 to 65.0, 20.0 to 80.0, 28.0 to 95.0, 35.0 to 100.0)
        /** Palestra, progressi: variazione media del 1RM stimato (ultime 4 settimane contro le 4 prima). */
        val PROGRESS_POINTS = listOf(-0.10 to 20.0, -0.05 to 40.0, 0.0 to 60.0, 0.05 to 80.0, 0.10 to 100.0)
        const val W_STRENGTH_CTL = 0.6
        const val W_PROGRESS = 0.4
        /** Finestra dei progressi (giorni): si confronta il miglior 1RM di questa finestra con quello della precedente. */
        const val PROGRESS_WINDOW_DAYS = 28L
        /** Oltre queste ripetizioni la formula di Epley sovrastima: le serie più lunghe non contano per il 1RM. */
        const val MAX_REPS_FOR_1RM = 12
        /** Andamento: confronto con il livello di questi giorni fa. */
        const val TREND_DAYS = 28L
    }

    /**
     * Stato dell'allenamento aerobico, sulla logica del Training Status di Garmin: vedi TrainingStatus.kt.
     */
    object TrainingStatus {
        /** Carico acuto (ATL) / forma (CTL): sotto 0,8 basso, fino a 1,3 ottimale, fino a 1,5 alto, oltre molto alto. */
        const val RATIO_LOW = 0.8
        const val RATIO_HIGH = 1.3
        const val RATIO_VERY_HIGH = 1.5
        /** Picco: carico in calo (rapporto tra 0,8 e 0,95) dopo aver costruito la forma. */
        const val RATIO_PEAK_MAX = 0.95
        /** Detraining: forma scesa sotto il 75% di quella di 4 settimane fa, con carico basso. */
        const val DETRAINING_CTL_FRACTION = 0.75
        /**
         * Stato HRV come Garmin, con la DS delle medie settimanali (la stessa della prontezza): sotto −1,5 DS = "Bassa"
         * (come la penalità "HRV bassa" della prontezza); tra −1,5 e −1 o sopra +1,5 = "Sbilanciata"; altrimenti
         * "Bilanciata". Con le soglie di prima (±0,5 / +1) a 37 ms in un range 31-37 l'app diceva "Sbilanciata",
         * Garmin "Bilanciato".
         */
        const val HRV_LOW_Z = -1.5
        const val HRV_UNBALANCED_LOW_Z = -1.0
        const val HRV_UNBALANCED_HIGH_Z = 1.5

        /**
         * Load Focus per **beneficio principale** dell'uscita, come Garmin (Base → aerobico basso, Tempo/Soglia →
         * aerobico alto, VO2max/Anaerobico → anaerobico): tutto il carico dell'uscita va in una sola fascia.
         * Anaerobica: almeno 3 minuti e il 10% del tempo sopra soglia **di potenza** (oltre il 105% dell'FTP; senza
         * potenza di FC); aerobica alta: almeno il 25% del tempo in Z3 o più **di FC**; altrimenti aerobica bassa.
         */
        const val BENEFIT_ANAEROBIC_MIN_SEC = 180
        const val BENEFIT_ANAEROBIC_SHARE = 0.10
        const val BENEFIT_HIGH_SHARE = 0.25

        /**
         * Tarato sulla lista "Carico di esercizio" di Garmin di Andrea (3-30/12/2026), uscita per uscita:
         * - bici "Tempo" per Garmin con FC media 136-140 (11, 15, 18/12), "Base" con 132-134 (16, 30/12) e "Recupero"
         *   sotto 120: aerobico alto se la **FC media è almeno l'80% della massima** (136 su 170). Sbaglia solo il 29/12
         *   (139, Base per Garmin). Il tempo in Z3+ (25%) metteva in alto anche le uscite di fondo: resta solo come
         *   riserva senza FC media;
         * - la **palestra** conta nel Load Focus (le "0 km attività" di Garmin): Base, anaerobica se RPE della seduta
         *   ≥ 7 (20/12; il 6/12 resta Base: lunga ma a RPE 4);
         * - le **camminate** no: quelle rilevate in automatico (Health Connect) Garmin non le conta.
         * Risultato sul periodo: 57/40/3 contro 53/39/8 di Garmin (prima 49/51/0), con "manca aerobico alto" come Garmin
         * (anaerobica minima 2%: con 3% le 29 di palestra su 1003 risultavano "mancanti", Garmin le dà nel range).
         */
        const val BENEFIT_HIGH_HR_PCT = 0.80
        /**
         * Con la FC di soglia (SAFC di Garmin 158, zone "in base alla SAFC") la regola è più vicina a Garmin:
         * Tempo se la FC media è almeno l'85,5% della soglia (135); le uscite Tempo erano all'86-89%,
         * le Base all'83-85%. La regola dell'80% della FC max resta solo senza FC di soglia.
         */
        const val BENEFIT_HIGH_LTHR_PCT = 0.855
        const val BENEFIT_STRENGTH_ANAEROBIC_RPE = 7.0
        /** VO2max: variazione (media ultimi 7 gg contro media di 4-5 settimane fa) che conta come aumento/calo. */
        const val VO2_CHANGE = 1.0
        const val VO2_TREND_DAYS = 28L
        /**
         * Garmin manda il VO2max solo quando lo aggiorna: vale l'ultimo valore noto, se non più vecchio di questi giorni.
         */
        const val VO2_MAX_AGE_DAYS = 90L
        /**
         * Senza due valori Garmin da confrontare, il trend si stima da ogni uscita in bici con potenza e FC (metodo
         * della relazione FC-potenza, come Firstbeat/Garmin):
         *   VO2 all'uscita = 10,8 × W medi / kg + 7 (ACSM, cicloergometro)
         *   %HRR = (FC media − FC riposo) / (FC max − FC riposo) ≈ %VO2 di riserva (Swain)
         *   VO2max ≈ 3,5 + (VO2 − 3,5) / %HRR
         * Si usano solo uscite regolari e submassimali, dove la relazione è affidabile.
         */
        const val VO2_FROM_POWER_SLOPE = 10.8
        const val VO2_FROM_POWER_INTERCEPT = 7.0
        const val VO2_REST = 3.5
        const val VO2_EST_MIN_DURATION_SEC = 20 * 60
        val VO2_EST_HRR_RANGE = 0.40..0.90
        /** Uscite troppo irregolari (NP / potenza media oltre questo) falsano la FC media. */
        const val VO2_EST_MAX_VARIABILITY = 1.15
        val VO2_EST_PLAUSIBLE = 20.0..85.0
        /** Uscite minime per finestra (4 settimane) per fidarsi della mediana. */
        const val VO2_EST_MIN_RIDES = 2
        /** La stima è più rumorosa del valore Garmin: serve una variazione maggiore per dire aumento/calo. */
        const val VO2_EST_CHANGE = 1.5
        /**
         * Load Focus: ultime 4 settimane; quota del carico aerobico per fascia, range ottimali.
         * Tarati sul Load Focus di Garmin di Andrea (1-28/12/2026: bassa 356 in range 153-419, alta 246 in range
         * 324-597, anaerobica 73 in range ~0-266, totale 675; 3-30/12: bassa 334 in 123-334, alta 246 in 265-477,
         * anaerobica 54 in ~0-212, totale 634): per Garmin l'aerobico alto è la quota più grande,
         * non la più piccola. In quote del carico: bassa 20-55%, alta 45-75%, anaerobica 2-30%
         * (con le quote di prima, 55-75 / 20-35 / 5-15, l'app diceva "tutto ok" mentre Garmin "manca aerobico alto").
         */
        const val FOCUS_DAYS = 28L
        val FOCUS_LOW_RANGE = 0.20..0.55
        val FOCUS_HIGH_RANGE = 0.45..0.75
        val FOCUS_ANAEROBIC_RANGE = 0.02..0.30
    }

    /**
     * Obiettivi per fascia (ZoneTargets.kt). Carico per ora di ogni fascia sulla scala tipo TSS (100 × IF² all'ora):
     * fondo IF ~0,7 → 50; medio/soglia IF ~0,9 → 80; sopra soglia (ripetute, IF ~1,1) → 120.
     * Servono a dividere il carico di un'attività tra le fasce (Load Focus) e a tradurre un carico in ore.
     */
    /**
     * Calcoli stile WHOOP (Whoop.kt). Le formule di WHOOP non sono pubbliche: queste ne riproducono il comportamento
     * documentato (scale, fasce, fattori) con i dati dell'app.
     */
    object Whoop {
        /**
         * Strain = A × ln(1 + carico / B), massimo 21: logaritmica come quella di WHOOP (salire diventa sempre più
         * difficile). Ancore: 30' facili (~20) ≈ 7,5 leggero; 1 h in Z2 (~50) ≈ 11 moderato; 2 h di fondo (~120) ≈ 15
         * alto; uscita lunga e dura (~250) ≈ 18 massimale; 400 ≈ 20,4.
         */
        const val STRAIN_A = 4.65
        const val STRAIN_B = 5.0
        const val STRAIN_MAX = 21.0
        /** Fasce di WHOOP: leggero 0-9, moderato 10-13, alto 14-17, massimale 18-21. */
        const val STRAIN_MODERATE = 10.0
        const val STRAIN_HIGH = 14.0
        const val STRAIN_ALL_OUT = 18.0

        /** Recovery: fasce di WHOOP (verde 67-99, giallo 34-66, rosso 1-33). */
        const val RECOVERY_GREEN = 67
        const val RECOVERY_YELLOW = 34
        /**
         * Recovery % = 100 × Φ(x), con x = OFFSET + K_HRV × z(HRV di stanotte) − K_RHR × z(FC a riposo)
         * + K_SLEEP × (prestazione del sonno − SLEEP_REF). Come WHOOP conta soprattutto l'HRV della notte rispetto alla
         * tua media (30 giorni, scala logaritmica). Con tutto nella media e sonno all'85% → Φ(0,25) ≈ 60%
         * (la media dei membri WHOOP è ~58%).
         */
        const val RECOVERY_OFFSET = 0.25
        const val RECOVERY_K_HRV = 0.8
        const val RECOVERY_K_RHR = 0.35
        const val RECOVERY_K_SLEEP = 2.0
        const val RECOVERY_SLEEP_REF = 0.85
        const val RECOVERY_BASELINE_DAYS = 30
        const val RECOVERY_MIN_BASELINE = 7
        const val RECOVERY_MIN_SD_LN_HRV = 0.05
        const val RECOVERY_MIN_SD_RHR = 1.5

        /**
         * Strain target: carico consigliato oggi in proporzione alla forma (CTL = carico medio di un giorno),
         * poi convertito in strain. Verde: 1,0-1,5 × CTL (puoi spingere); giallo 0,5-1,0 (mantieni); rosso 0-0,5 (recupera).
         */
        val TARGET_GREEN = 1.0..1.5
        val TARGET_YELLOW = 0.5..1.0
        val TARGET_RED = 0.0..0.5
        /** Forma minima usata per il target (chi riparte da zero ha comunque un obiettivo sensato). */
        const val TARGET_MIN_CTL = 15.0

        /**
         * Bisogno di sonno = base (Profilo atleta) + strain del giorno + debito − sonnellini del giorno (come WHOOP).
         * Strain: +4 minuti per ogni punto oltre 10 (strain 21 = +44 min).
         * Debito: metà di quanto hai dormito in meno del bisogno di base nelle ultime 3 notti, al massimo 90 minuti.
         */
        const val SLEEP_STRAIN_FREE = 10.0
        const val SLEEP_MIN_PER_STRAIN = 4.0
        const val SLEEP_DEBT_NIGHTS = 3
        const val SLEEP_DEBT_SHARE = 0.5
        const val SLEEP_DEBT_MAX_MIN = 90.0
        /** Tempo medio per addormentarsi, aggiunto per l'ora consigliata per andare a letto. */
        const val FALL_ASLEEP_MIN = 15
    }

    object ZoneTargets {
        const val LOAD_PER_HOUR_LOW = 50.0
        const val LOAD_PER_HOUR_HIGH = 80.0
        const val LOAD_PER_HOUR_ANAEROBIC = 120.0
        /**
         * Carico aerobico consigliato nelle 4 settimane del Load Focus = forma aerobica (CTL) × 28 × questo intervallo:
         * 1,0 mantiene la forma, 1,2 la fa crescere di qualche punto al mese senza strappi (ATL/CTL ≈ 1,2).
         */
        const val WEEK_LOAD_MIN_FACTOR = 1.0
        const val WEEK_LOAD_MAX_FACTOR = 1.2
        /** Sotto questa forma aerobica (CTL) non ci sono abbastanza dati per proporre obiettivi. */
        const val MIN_CTL = 10.0
    }

    /** Prontezza: vedi Readiness.kt. Pesi dei componenti (si ridistribuiscono se manca un dato). */
    /**
     * Prontezza: vedi Readiness.kt. Come il Training Readiness di Garmin si parte da 100 e ogni fattore toglie punti
     * (un fattore cattivo non si compensa con gli altri). Coefficienti tarati sul confronto con Garmin del 12-24/12 e
     * 27/12/2026 (14 giorni, Garmin da 1 a 63; il 27 con HRV bilanciata): errore medio ~6 punti. La prima taratura
     * (solo giorni con HRV bassa) dava al sonno anche l'effetto dell'HRV ed era troppo severa dopo una notte storta.
     */
    object Readiness {
        /** Componenti minimi con dati per dare un punteggio. */
        const val MIN_COMPONENTS = 2
        /** Almeno uno tra sonno di stanotte, HRV e FC a riposo: senza dati fisiologici la prontezza non si calcola. */
        val PHYSIO_COMPONENTS = setOf("Sonno stanotte", "HRV", "FC a riposo")

        /** Sonno di stanotte (punteggio 0-100, Garmin o calcolato): penalità = 0,97 × (82 − punteggio), se sotto 82. */
        const val SLEEP_REF = 82.0
        const val SLEEP_K = 0.97
        /** Sonno delle ultime 3 notti (media dei punteggi): penalità = 0,6 × (85 − media), se sotto 85. */
        const val SLEEP3_REF = 85.0
        const val SLEEP3_K = 0.6

        /**
         * Tempo di recupero stimato alle 6 del mattino (come il "Tempo di recupero" di Garmin): ogni seduta impegnativa
         * aggiunge 0,45 h per punto di carico, che si smaltiscono un'ora per ora. Contano solo le sedute con FC media
         * almeno al 40% della riserva (le camminate e i pesi leggeri non lasciano debito di recupero, come in Garmin).
         * Penalità = 0,35 × ore, al massimo 40.
         */
        const val RECOVERY_H_PER_LOAD = 0.45
        const val RECOVERY_MIN_HRR = 0.40
        const val RECOVERY_LOOKBACK_DAYS = 4L
        const val RECOVERY_WAKE_HOUR = 6
        const val RECOVERY_K = 0.35
        const val RECOVERY_MAX_PENALTY = 40.0

        /**
         * HRV: media 7 gg di ln(rMSSD) contro la baseline lunga (180 gg, come Garmin che non "si abitua" a un periodo
         * basso). La deviazione standard è quella delle medie a 7 giorni (come il "range bilanciato" di Garmin, che
         * riguarda la media settimanale), non dei singoli giorni: molto più stretta. Penalità: HRV "Bassa" di Garmin
         * (≈ −1,5 DS) = 34 punti, il fattore che pesa di più dopo il sonno.
         */
        val HRV_PENALTY = listOf(-2.5 to 40.0, -1.5 to 34.0, -1.0 to 25.0, -0.5 to 10.0, 0.0 to 0.0)
        /** Senza abbastanza medie a 7 giorni, DS delle medie ≈ DS giornaliera × questo fattore. */
        const val WEEKLY_SD_FACTOR = 0.5
        const val MIN_WEEKLY_MEANS = 5
        /** FC a riposo sopra la baseline (z positivo = peggio). */
        val RHR_PENALTY = listOf(0.0 to 0.0, 0.5 to 3.0, 1.0 to 8.0, 2.0 to 15.0)
        /** Trend HRV/FC (7 gg contro 28 precedenti, z negativo = peggioramento). Piccola: il calo è già nell'HRV. */
        val TREND_PENALTY = listOf(-1.5 to 5.0, -1.0 to 3.0, -0.5 to 1.0, 0.0 to 0.0)
        /** Carico acuto: ATL/CTL oltre 1,3 = carico più alto del solito. */
        val LOAD_PENALTY = listOf(1.3 to 0.0, 1.5 to 10.0, 2.0 to 25.0)
        /** Forza: penalità = 0,15 × (100 − punteggio forza), fino a 15 (tre giorni di fila di pesi). */
        const val STRENGTH_K = 0.15

        /** Baseline HRV lunga (giorni prima di oggi) e baseline della FC a riposo. */
        const val HRV_BASELINE_DAYS = 180
        const val BASELINE_DAYS = 60
        /** Valori minimi nella baseline per fidarsi di media e deviazione standard. */
        const val MIN_BASELINE_VALUES = 14
        /** Finestra "recente" (giorni, oggi compreso) e valori minimi richiesti. */
        const val RECENT_DAYS = 7
        const val MIN_RECENT_VALUES = 3
        /** Trend: la finestra recente si confronta con questi giorni subito prima. */
        const val TREND_PREVIOUS_DAYS = 28
        const val MIN_TREND_PREVIOUS_VALUES = 10
        /** Deviazione standard minima (evita punteggi estremi con dati molto regolari): ln(rMSSD) e bpm. */
        const val MIN_SD_LN_HRV = 0.03
        const val MIN_SD_RHR = 1.0
        /** Punteggi mostrati per HRV e FC (solo lettura, non entrano nel calcolo): alla baseline 75, −1 DS = 40. */
        val Z_SCORE_POINTS = listOf(-2.0 to 10.0, -1.0 to 40.0, -0.5 to 60.0, 0.0 to 75.0, 0.5 to 85.0, 1.0 to 95.0, 2.0 to 100.0)
        val TREND_POINTS = listOf(-1.5 to 10.0, -1.0 to 30.0, -0.5 to 55.0, 0.0 to 80.0, 0.5 to 95.0, 1.0 to 100.0)
        /** Rapporto fatica/forma mostrato come punteggio (solo lettura). */
        val LOAD_RATIO_POINTS = listOf(0.8 to 100.0, 1.0 to 80.0, 1.3 to 40.0, 1.5 to 10.0)
        /** Forma minima (CTL) perché il rapporto ATL/CTL abbia senso. */
        const val MIN_CTL = 5.0
        /** Nota "carico basso ma recupero incompleto": rapporto sotto 0,8 e penalità HRV almeno 15. */
        const val LOAD_FRESH_RATIO = 0.8
        const val PHYSIO_POOR_PENALTY = 15.0

        /** Forza: penalità per giorni consecutivi di palestra fino a ieri (0, 1, 2, 3+ giorni). */
        val STRENGTH_STREAK_PENALTY = listOf(0.0 to 0.0, 1.0 to 15.0, 2.0 to 30.0, 3.0 to 50.0)
        /**
         * Forza: penalità per il carico recente = 30 × (carico di ieri + ½ dell'altro ieri) / seduta di riferimento
         * (60' a RPE 7), al massimo 40. Una seduta standard ieri: 15 + 30 → componente 55.
         */
        const val STRENGTH_LOAD_PENALTY = 30.0
        const val STRENGTH_LOAD_PENALTY_MAX = 40.0
        const val STRENGTH_DAY_BEFORE_FACTOR = 0.5
        val STRENGTH_REFERENCE_LOAD get() = 60 * 7 * Gym.SRPE_K
    }

    /** Sonno: componente composito, vedi Readiness.kt. */
    object Sleep {
        /** Bisogno di sonno di default (ore), modificabile nel Profilo atleta. */
        const val DEFAULT_NEED_H = 7.5
        /**
         * Sonnellino: sessione che inizia dalle 10 in poi e finisce prima delle 20 dello stesso giorno, lunga meno di 3 ore.
         * Non conta come sonno della notte (punteggio, prestazione, prontezza) e si toglie dal bisogno della notte dopo.
         */
        const val NAP_START_FROM_H = 10
        const val NAP_END_BEFORE_H = 20
        const val NAP_MAX_H = 3.0
        /** Pesi dei sotto-punteggi (si ridistribuiscono se le fasi mancano). */
        const val W_DURATION = 0.50
        const val W_DEEP = 0.20
        const val W_REM = 0.15
        const val W_EFFICIENCY = 0.15
        /** Durata rispetto al bisogno (ore dormite / bisogno) → punteggio. */
        val DURATION_POINTS = listOf(0.6 to 0.0, 0.8 to 50.0, 0.9 to 75.0, 1.0 to 100.0)
        /** Minuti di sonno profondo → punteggio: penalità forte sotto i 40'. */
        val DEEP_POINTS = listOf(0.0 to 0.0, 20.0 to 15.0, 30.0 to 35.0, 40.0 to 70.0, 60.0 to 90.0, 80.0 to 100.0)
        /** Sotto [DEEP_CAP_BELOW_MIN] minuti di profondo il punteggio del sonno non supera [DEEP_CAP_SCORE]. */
        const val DEEP_CAP_BELOW_MIN = 40
        const val DEEP_CAP_SCORE = 70.0
        /** REM in frazione del tempo dormito → punteggio (normale 20-25%). */
        val REM_POINTS = listOf(0.10 to 30.0, 0.15 to 60.0, 0.20 to 85.0, 0.25 to 100.0)
        /** Efficienza = dormito / (dormito + sveglio) → punteggio. */
        val EFFICIENCY_POINTS = listOf(0.75 to 20.0, 0.85 to 70.0, 0.90 to 90.0, 0.95 to 100.0)
    }
}
