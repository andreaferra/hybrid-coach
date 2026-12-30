# CLAUDE.md

Istruzioni per Claude Code su questo repository. Rispondi e commenta il codice in **italiano**.

## Cos'è

**Hybrid Coach**: app Android personale per chi fa sport aerobici (bici, corsa, nuoto, camminata…) + palestra. Mostra un riepilogo giorno per giorno (ultimi 14 giorni) che unisce:

- **Attività** da Intervals.icu (API key), MyWhoosh (login, API non ufficiali), Hevy (API key, serve Hevy Pro), Health Connect (qualsiasi app, es. Garmin) e inserite a mano, senza doppioni; tipi: bici, corsa, nuoto, camminata, forza, altro
- **Palestra** registrata a mano nell'app (database locale Room) o importata da Hevy
- **Recupero** da Health Connect e dal benessere Intervals (HRV, FC a riposo, sonno, peso)
- **Carico** per attività su scala unica (bici da potenza, altri sport da cardio), **carico totale** sport aerobici + palestra (fatica/forma calcolate nell'app), **prontezza** giornaliera, widget, notifica del mattino, export per AI, backup

Nessun backend: tutti i dati restano sul telefono. Un coach AI (Claude via Supabase Edge Function) esisteva nel primo commit (`badbd63`) ed è stato **tolto di proposito** in `66840d7`: non reintrodurlo se non richiesto esplicitamente.

## Chi ci lavora

L'autore è uno sviluppatore Java/backend, **nuovo allo sviluppo Android**. Spiega le scelte specifiche di Android/Compose quando non sono ovvie e preferisci soluzioni semplici a pattern sofisticati.

## Stack

- Kotlin 2.0.21, Jetpack Compose (BOM 2024.10.01), Material 3
- AGP 8.9.1, Gradle 8.14.3 (wrapper), JDK 17+, compileSdk 36 (richiesto da Health Connect 1.1.0), targetSdk 35, minSdk 28
- Room 2.6.1 (con KSP), DataStore Preferences, Health Connect `connect-client` 1.1.0
- OkHttp 4 + kotlinx.serialization per la rete
- WorkManager 2.9 (lavori in background), Glance 1.1 (widget)
- **Niente Hilt**: dipendenze create a mano in `AppContainer` (`HybridCoachApp.kt`)
- Versioni scritte direttamente nei `build.gradle.kts` (nessun version catalog)

## Struttura

Tutto il codice è in `android/app/src/main/java/it/andreaferra/hybridcoach/`:

| File | Ruolo |
|---|---|
| `HybridCoachApp.kt` | `Application` + `AppContainer` (DI manuale); all'avvio crea il canale notifiche e pianifica i lavori in background |
| `data/GymDatabase.kt` | Room **v3**: `GymEntry`, `ManualActivity`, `WorkoutTemplate` (scheda, esercizi in JSON); migrazioni 1→2 e 2→3 |
| `data/SettingsStore.kt` | DataStore: ID atleta Intervals, obiettivo, email MyWhoosh, FTP, FC max, FC di soglia (`lthr`) e bisogno di sonno, notifica del mattino; API key Intervals e Hevy, token MyWhoosh e GitHub **cifrati** con `SecretBox` (migra la vecchia API key in chiaro) |
| `hevy/HevyClient.kt`, `HevyMapping.kt` | Import degli allenamenti da Hevy (API ufficiale, serve Hevy Pro); testato in `HevyMappingTest` |
| `hevy/HevyModels.kt` | Modelli JSON dell'API Hevy (separati dal client per poterli usare nei test) |
| `health/DailyRecovery.kt` | Recupero di un giorno (HRV, FC riposo, sonno, fasi) |
| `data/SecretBox.kt` | Cifratura AES-GCM con chiave nell'Android Keystore (EncryptedSharedPreferences è deprecato) |
| `hevy/HevyClient.kt`, `HevyMapping.kt` | API pubblica Hevy (`GET /v1/workouts`, header `api-key`, max 10 per pagina, dal più recente); righe esercizio leggibili, durata e RPE medio (funzioni pure, testate in `HevyMappingTest`) |
| `integration/MyWhoosh2Garmin.kt` | Tasto "Sincronizza su Garmin" (riquadro MyWhoosh): chiede all'app `com.mywhoosh2garmin` di sincronizzare subito con l'azione `com.mywhoosh2garmin.action.SYNC_NOW`; se manca o è vecchia porta al download. Il pacchetto è in `<queries>` del manifest |
| `mywhoosh/MyWhooshClient.kt`, `MyWhooshParser.kt` | Login e elenco attività MyWhoosh, portati da `andreaferra/mywhoosh2garmin`; parser tollerante testato |
| `summary/Activities.kt` | Modello unico `ActivityItem` (fonte, tipo, ora, metriche) e `mergeActivities` per unire tutte le fonti senza doppioni |
| `summary/Load.kt` | Carico su scala unica tipo TSS: `powerLoad` (bici), `hrLoad` (hrTSS da TRIMP), `withComputedLoad`; testato in `LoadTest` |
| `health/SleepCalc.kt` | Tempo dormito dalle fasi di sonno (esclusi i momenti da sveglio), minuti per fase, notte principale per l'ipnogramma; lo stesso sonno scritto da più app non si somma; testato in `SleepCalcTest` |
| `health/HealthRepository.kt` | Permessi e letture Health Connect, con paginazione; legge ogni tipo solo se il suo permesso è concesso; `diagnostics()` per la verifica fonti; aggrega per giorno (HRV media, FC riposo minima, sonno = tempo dormito attribuito al giorno del risveglio) |
| `intervals/IntervalsClient.kt` | `GET .../activities` e `GET .../wellness` (HRV Garmin, sonno, FC riposo, fatica `atl` e forma `ctl`), Basic auth con utente `API_KEY` |
| `summary/Load.kt` | Prima parte: carico di ogni attività su scala unica (`withComputedLoad`: potenza, cardio, RPE, fonte; testato in `LoadTest`). Seconda parte: carico totale giornaliero `dailyLoads` (aerobico + forza) e `loadSeries` (ATL 7 gg, CTL 42 gg, TSB); testato in `DailyLoadTest` |
| `summary/Zones.kt` | Tre fasce di intensità (aerobica bassa Z1-2, alta Z3-4, anaerobica Z5+) da tempi per zona Intervals, campioni FC di Health Connect o stima da intensità media/RPE; `zoneWeeks`; testato in `ZonesTest` |
| `summary/TrainingStatus.kt` | **Stato dell'allenamento** aerobico sulla logica del Training Status di Garmin: etichetta (Picco, Produttivo, Mantenimento, Recupero, Improduttivo, Sbilanciato, Detraining, Overreaching) da trend VO2max (ultimo valore Garmin noto via Intervals `vo2max`; trend da due letture Garmin diverse, altrimenti stimato dalla relazione FC-potenza delle uscite in bici regolari, mediana 4 sett. vs 4 prima, `vo2maxFromRide`), stato HRV, carico acuto ATL/CTL e Load Focus 4 settimane; testato in `TrainingStatusTest` |
| `summary/ZoneTargets.kt` | **Obiettivi per zona** come il Load Focus di Garmin, **tarati uscita per uscita** sulla lista "Carico di esercizio" di Garmin (3-30/12/2026): carico delle ultime 4 settimane (finestra mobile) di sport aerobici **e palestra** (anche quella registrata solo nell'app, `withAppGymForFocus`: stesso totale di forza di `dailyLoads`), **camminate escluse** (`inLoadFocus`); tutto il carico di un'attività nella zona del suo beneficio (`benefit`/`benefitBand` calcolato in `withZones`): bici e altri sport alto se **FC media ≥ 85,5% della FC di soglia** (`enduranceBenefit`; soglia = campo "FC di soglia" del Profilo atleta, come la SAFC di Garmin, altrimenti riposo + 85% della riserva; senza nessuna delle due 80% della FC max), anaerobico dai watt (≥ 3' e 10% oltre il 105% FTP), palestra Base o anaerobica con RPE ≥ 7 (`strengthBenefit`); range = quote del carico fatto (20-55 / 45-75 / 2-30%; senza carico CTL × 28); quanto manca (`missingLoads`: il carico aggiunto alza anche il totale) anche in tempo (50/80/120 punti all'ora); risultato 57/40/3 contro 53/39/8 di Garmin; testato in `ZoneTargetsTest` |
| `summary/Whoop.kt` | **Calcoli stile WHOOP**: strain 0-21 = 4,65 × ln(1 + carico del giorno / 5) (fasce 10/14/18); recovery % = 100 × Φ(0,25 + 0,8 z HRV di stanotte − 0,35 z FC riposo + 2 × (prestazione sonno − 0,85)), baseline 30 gg, verde ≥ 67, giallo ≥ 34; strain target = strain di CTL × 1-1,5 / 0,5-1 / 0-0,5 secondo il colore; bisogno di sonno = base + 4 min per punto di strain oltre 10 + metà del debito delle ultime 3 notti (max 90'); ora per andare a letto dal risveglio di stamattina; testato in `WhoopTest` |
| `ui/WhoopViews.kt` | Riquadro "Recovery e strain": anelli recovery/strain con l'arco del target, sonno, storico 14 giorni |
| `ui/ZoneViews.kt` | Riquadri "Obiettivi per zona" (barre con range consigliato) e "Zone di allenamento"; colori delle fasce |
| `summary/Fitness.kt` | **Livello di forma palestra** 0-100: CTL forza 60% + progressi 1RM stimato (4 sett. vs 4 prima, palestra app + Hevy) 40%; andamento a 4 settimane; testato in `FitnessTest` |
| `summary/GymProgress.kt` | 1RM stimato (Epley), progressi per esercizio, volume settimanale; testato in `GymProgressTest` |
| `summary/SummaryCache.kt` | Ultimo `Summary` in JSON su file (scrittura atomica): mostrato subito all'apertura e letto dal widget; salvato con `CoachConfig.FORMULA_VERSION`, una cache di versione diversa si cancella (migrazione: tutto si ricalcola con le formule nuove) |
| `summary/DataSources.kt` | Fonti e aggiornamenti parziali: quando sostituire la cache, scartare le bici di Health Connect, riprovare la notifica; testato in `DataSourcesTest` |
| `refresh/RefreshService.kt` | Unico punto che scarica il riepilogo, aggiorna cache e widget (usato da app e worker) |
| `backup/Backup.kt`, `BackupRepository.kt` | Backup JSON (palestra, manuali, schede, impostazioni non segrete) su file scelto con SAF; il ripristino aggiunge solo ciò che manca; testato in `BackupTest` |
| `widget/ReadinessWidget.kt` | Widget Glance con la prontezza, legge solo la cache |
| `work/Work.kt` | `RefreshWorker`, `WorkScheduler` (refresh ogni 3 h; "morning" ogni 24 h all'ora scelta con notifica), canale notifiche |
| `update/UpdateChecker.kt` | Controllo nuove release su GitHub (repo privato: token facoltativo cifrato); prende il numero di build più alto |
| `util/TimeSerializers.kt` | Serializer kotlinx per `LocalDate`/`LocalDateTime` (cache e backup) |
| `summary/Readiness.kt` | Punteggio di prontezza 0-100 e fasce `READINESS_BANDS` con consiglio (funzioni pure, testate in `ReadinessTest`) |
| `summary/CoachConfig.kt` | **Tutte le costanti** di carico, doppioni, prontezza ed export, con il perché di ogni numero |
| `summary/Summary.kt` | Modello `Summary`/`DaySummary` (senza Android, in cache come JSON) |
| `summary/SummaryRepository.kt` | Unisce le fonti in `Summary`/`DaySummary`; raccoglie gli errori come `warnings` invece di fallire |
| `summary/ExportFormatter.kt` | `exportMarkdown`: dati in Markdown (obiettivo, parametri usati, baseline e trend, prontezza con note, attività con IF, palestra con RPE/serie/volume, recupero, carico con fatica muscolare, avviso peso, domanda finale) per un assistente AI; dati mancanti = "n.d."; testato in `ExportFormatterTest` |
| `ui/ViewModels.kt` | `TodayViewModel`, `GymViewModel`, `SettingsViewModel`, `ExportViewModel` + factory `appViewModelFactory` |
| `ui/ExportViews.kt` | Riquadro "Esporta per AI" (7/14/28 giorni, domanda facoltativa, condividi o copia) e `HandleExportResult` (menù di condivisione Android / appunti) |
| `ui/Theme.kt` | Tema scuro (sempre), colori `HcColors` (Warning arancione per gli avvisi, Error rosso solo per errori veri), `HcCard`, `StatTile`, `SectionTitle` (tutti con parametro `help` facoltativo), `rememberConfirm()` (Toast di conferma) |
| `ui/Help.kt` | Spiegazioni di campi e valori: `HelpText`, `InfoButton` (icona ⓘ che apre una finestrina), `HelpDialog` e l'oggetto `Help` con **tutti** i testi |
| `ui/Charts.kt` | `LineChart` (più serie, area sfumata, tocco per il valore), `BarChart` e `StackedBarChart` (valore sopra la barra), `Hypnogram` (fasi del sonno) generici su Canvas |
| `ui/MainActivity.kt` | Scaffold con bottom bar e Navigation Compose (Oggi, Registra, Impostazioni). Niente menù laterale: con 3 sezioni la barra in basso è più comoda |
| `ui/ReadinessViews.kt` | Card prontezza: spiegazione (icona ⓘ), grafico 14 giorni con fasce colorate (Canvas, tocco per il valore), legenda macro stati |
| `ui/TodayScreen.kt` | Stato di forma (stato dell'allenamento aerobico + livello palestra), riepilogo settimanale, carico totale, recupero di oggi rispetto alla media, peso, schede dei 14 giorni |
| `ui/GymScreen.kt` | Scheda "Registra": sottoschede Attività (inserimento manuale) e Palestra (esercizi, schede, progressi, storico) |
| `ui/SettingsScreen.kt` | Riquadri Intervals, MyWhoosh, Hevy, Obiettivo, Notifica del mattino, Backup, Profilo atleta (FTP, FC max, bisogno di sonno), Esporta per AI, Verifica fonti, Aggiornamenti |
| `ui/PrivacyActivity.kt` | Spiegazione dell'uso dei dati, richiesta da Health Connect (intent `ACTION_SHOW_PERMISSIONS_RATIONALE` e alias per Android 14+ nel manifest) |

## Regole del dominio da rispettare

- **Doppioni** (`summary/Dedup.kt` + `summary/Activities.kt`, testati in `DedupTest` e `ActivitiesTest`):
  - tutte le attività (Intervals, MyWhoosh, Health Connect, manuali) passano da `mergeActivitiesReport`; prima i valori 0 (FC, potenza, distanza) diventano "mancanti" e si **scartano** le attività con durata 0 o senza FC, potenza, distanza, RPE né carico della fonte (mai Hevy e manuali), con un avviso;
  - due sedute dello **stesso tipo** sono la stessa se si **sovrappongono** per più di 5 minuti o per almeno metà della più corta (`sessionRelation`); senza durata, se iniziano a meno di 10 minuti;
  - tra i doppioni vince prima la **potenza**, poi la **FC**, poi `richness`; a parità la fonte con rank più alto (Intervals > MyWhoosh = Hevy > Health Connect > Manuale) e, dentro Intervals, la copia col nome "MyWhoosh"; la vincitrice prende dall'altra FC, distanza, RPE e zone che le mancano;
  - due sedute dello stesso tipo **consecutive** (pausa ≤ 10 minuti o sovrapposizione entro i 5) restano due, ma la prima è segnata `possibleWarmup` (UI ed export);
  - le attività senza ora (manuali senza ora) non si scartano mai;
  - se Intervals è configurato **e ha risposto**, da Health Connect si escludono le attività di ciclismo (`EXERCISE_TYPE_BIKING`, `BIKING_STATIONARY`); se è giù si tengono, perché sono l'unica copia.
- **Tipi di attività** (`ActivityKind`): RIDE, RUN, SWIM, WALK, STRENGTH, OTHER. Tutti tranne STRENGTH sono `endurance` e si sommano nel **carico aerobico** settimanale (anche diviso per sport). I nomi dell'enum sono salvati nel DB per le attività manuali: non rinominarli. Mappatura da Intervals (`intervalsKind`) e da Health Connect in `SummaryRepository`.
- **Carico** (`summary/Load.kt`), un'ora alla soglia ≈ 100 per ogni sport:
  - bici: **potenza** (TSS da NP, o potenza media, e FTP); se manca, cardio;
  - altri sport aerobici: **solo cardio** (hrTSS: TRIMP di Banister con FC media, FC max e FC a riposo; soglia = 85% della riserva cardiaca), mai la potenza;
  - senza dati: si tiene l'RPE (manuali, "≈") o il carico di Intervals (`LoadBasis.SOURCE`);
  - forza: **session-RPE** = minuti × RPE × k (k = 0,113: 60' a RPE 7 ≈ 47, come 1 h in Z2), base `SESSION_RPE`, mai il carico di Intervals; RPE dall'utente (Hevy, `icu_rpe` di Intervals, palestra dell'app dello stesso giorno via `enrichStrengthWithAppGym`), altrimenti stimato da FC media in % della riserva e numero di serie (`estimateStrengthRpe`, segnato "≈"), ultima riserva RPE 6;
  - FTP e FC max dal **Profilo atleta** nelle impostazioni, altrimenti quelli di Intervals (`icu_ftp`, `athlete_max_hr`); FC a riposo = media personale dal recupero, altrimenti `icu_resting_hr`;
  - la UI e l'export mostrano sempre come è stato calcolato (`loadBasis`).
- **Zone** (`summary/Zones.kt`): solo sport aerobici; fonte in ordine: tempi per zona Intervals (bici: potenza, poi FC; altri: FC), campioni FC di Health Connect (soglie 80%/90% della FC max), stima dell'intera attività dall'intensità media (potenza/FTP 75%/105%, FC/FCmax 80%/90%) o dall'RPE (1-4, 5-7, 8-10). Le stime sono segnalate.
- **Sonno:** si conta il tempo dormito (fasi leggero, profondo, REM, "dormendo"), mai il tempo a letto; senza fasi, la durata della sessione. I **sonnellini** (`isNap`: inizio dalle 10, fine prima delle 20, meno di 3 h) restano fuori dalla notte (punteggio, prontezza, grafico) e finiscono in `DailyRecovery.napHours`; nel bisogno di sonno stile WHOOP si tolgono per intero.
- **Recupero:** HRV da **una sola fonte** per tutta la serie (`singleSourceHrv`: benessere Intervals/Garmin se ha almeno 14 giorni, altrimenti Health Connect; mai mescolate giorno per giorno); FC a riposo e sonno da Health Connect, con Intervals come riserva.
- **Carico totale** (`summary/Load.kt`, seconda parte): 8 settimane di attività da tutte le fonti + palestra; per ogni attività il carico di `withComputedLoad` (potenza/cardio/RPE/fonte), altrimenti stimato dalla durata (bici 55/h, forza sRPE a RPE 6, altri sport RPE 5); palestra app = session-RPE con durata serie × 3 min e RPE medio (o stimato dalle serie); forza Garmin e palestra app nello stesso giorno: si tiene il valore più alto, non la somma. Si parte dai valori Intervals (solo bici) del giorno prima della finestra. **Fatica muscolare** (`LoadPoint.muscleAtl`): media esponenziale del solo carico di forza, costante 3,5 giorni. **CTL per disciplina** (`enduranceCtl`, `strengthCtl`): stessa costante di 42 giorni sul solo carico aerobico o di forza; partenza dalla forma Intervals (aerobica) o dalla media giornaliera del periodo (`steadyCtlSeed`).
- **Prontezza** (`summary/Readiness.kt`, costanti in `CoachConfig.Readiness`/`.Sleep`): come il Training Readiness di Garmin, **100 meno penalità** (mai media pesata: compensava i fattori cattivi e stava +22 sopra Garmin, fino a +45 nei giorni brutti). Penalità: sonno stanotte 0,97 × (82 − punteggio) — punteggio del sonno Garmin (`sleepScore` di Intervals) se c'è, altrimenti calcolato (durata vs **bisogno** del Profilo atleta, profondo, REM, efficienza; fasi o REM = 0 = mancanti); sonno 3 notti 0,6 × (85 − media); **tempo di recupero** stimato alle 6 (`recoveryHours`: 0,45 h per punto di carico delle sedute con FC ≥ 40% della riserva, smaltite un'ora per ora) × 0,35, max 40; **HRV** media 7 gg di ln(rMSSD) vs baseline **180 gg**, z con la DS delle **medie a 7 giorni** (`weeklyMeanSd`, come il range bilanciato di Garmin; −1,5 DS = HRV bassa = −34; benessere Intervals letto per 194 giorni); FC riposo vs baseline 60 gg; trend 7 vs 28 gg (max −5); carico solo se ATL/CTL > 1,3; forza 0,15 × (100 − punteggio forza). Tarato su 14 giorni di confronto con Garmin, uno con HRV bilanciata (errore medio ~5, test `confronto con Garmin su 14 giorni`): se cambi un coefficiente, quel test deve restare verde. Componenti senza dati non tolgono nulla; servono almeno 2 componenti, di cui almeno uno tra sonno di stanotte, HRV e FC a riposo. Sonno profondo 0 e REM 0 = dati mancanti. Nota "carico basso ma recupero incompleto" con ATL/CTL < 0,8 e HRV bassa. Il `readiness` del benessere Intervals (Garmin) si mostra solo per confronto. Fasce come Garmin (95/75/50/25).
- **Fonti indipendenti:** se una fonte fallisce (permessi mancanti, Intervals giù), il riepilogo deve comunque mostrare le altre e un avviso. Le fonti fallite finiscono in `Summary.failedSources`: un riepilogo parziale non sostituisce in cache quello più completo dello stesso giorno, la notifica del mattino riprova poche volte e poi dice cosa manca, il widget scrive "dati incompleti" (`summary/DataSources.kt`).
- **Health Connect:** la FC media di una seduta si calcola dai campioni `HeartRateRecord` dentro l'intervallo della seduta (permesso `READ_HEART_RATE`; senza permesso la seduta arriva senza FC). Ogni nuovo tipo di record richiede di aggiornare *insieme* il set `permissions` in `HealthRepository` e i `<uses-permission android:name="android.permission.health.READ_...">` nel manifest. Garmin non scrive tutto (per esempio Body Battery non è un tipo di Health Connect).
- **Hevy:** ogni allenamento diventa un'attività di forza (passa dai doppioni, con serie allenanti, volume e RPE medio se presente; carico session-RPE) e i suoi esercizi finiscono **sempre** nella palestra del giorno (`DaySummary.gym`), anche se tra i doppioni vince la seduta dell'orologio. Le serie di riscaldamento non contano. API key cifrata con `SecretBox` come quella di Intervals.
- **Niente Strava:** scelta voluta per via dei termini della sua API.
- **Segreti:** API key Intervals e Hevy e token MyWhoosh solo cifrati con `SecretBox` nel DataStore; la password MyWhoosh non si salva; la UI non mostra mai la chiave salvata. Niente segreti in codice, log o file versionati.
- **MyWhoosh:** API non ufficiali, possono cambiare. Su 401 il token si cancella ma resta il segno `myWhooshExpired`: MyWhoosh conta come fonte mancante (`myWhooshNeedsLogin`) finché l'utente non rifà l'accesso o scollega.
- **Feedback all'utente:** ogni azione di salvataggio mostra una conferma (`rememberConfirm`); gli avvisi del riepilogo sono arancioni (l'app funziona comunque), il rosso è solo per operazioni fallite.
- **Spiegazioni:** ogni campo di inserimento e ogni valore mostrato ha la sua ⓘ. Un campo o valore nuovo va aggiunto insieme al suo testo in `Help` (campi di testo: `trailingIcon = { InfoButton(...) }`; riquadri e titoli: parametro `help`). I testi devono restare coerenti con i calcoli: se cambi una regola, aggiorna anche la spiegazione.
- **Storico Health Connect:** senza `READ_HEALTH_DATA_HISTORY` (facoltativo, chiesto se disponibile) si leggono solo i dati da 30 giorni prima del primo consenso, che riparte a ogni reinstallazione.
- **Background:** Health Connect in background richiede `READ_HEALTH_DATA_IN_BACKGROUND` (chiesto solo se la funzione è disponibile); senza, i worker usano solo Intervals/MyWhoosh/Hevy. Il widget non va mai in rete.
- **Backup:** mai API key, token o password nel file; il ripristino non sovrascrive impostazioni già presenti, scarta le righe impossibili (`isValid`) e conta le ripetizioni (due righe uguali nello stesso giorno sono due blocchi, `missingRows`). Un'impostazione non segreta nuova va aggiunta **anche** a `BackupSettings` (con default null) e a `restoreIfEmpty`.
- **Export per AI:** mai includere credenziali o token; solo dati di allenamento e obiettivo. Condivisione tramite `Intent.ACTION_SEND` (testo), così l'utente sceglie l'app. Se l'obiettivo è vuoto, `ExportViewModel` passa a `NeedsGoal` e `HandleExportResult` lo chiede (finestra) prima di esportare. Nelle tabelle un dato mancante è "n.d." (mai cella vuota), "–" se non si applica (es. IF per la forza).
- **Attività manuali:** carico stimato da durata e RPE (`estimatedLoad`, ~TSS), mostrato con "≈" e non usato per scegliere tra doppioni.

## Comandi

Dalla cartella `android/`:

```bash
./gradlew assembleDebug        # build APK debug (id it.andreaferra.hybridcoach.debug, convive con la release)
./gradlew assembleRelease      # build release minificata e firmata
./gradlew installDebug         # installa sul dispositivo collegato
./gradlew testDebugUnitTest    # test JUnit
./gradlew lint                 # lint Android
```

Serve `android/local.properties` con `sdk.dir=...` (lo crea Android Studio; è in `.gitignore`).

## Stato e attenzioni

- La GitHub Action compila **release minificata (R8)** firmata con la chiave nei **segreti del repo** (`SIGNING_*`, vedi `android/signing/README.md`): se mancano si ferma, mai una chiave di riserva né un keystore nel repo. Cambiarla obbliga a disinstallare. Le action sono bloccate per hash; solo i job `publish` e `report` possono scrivere nel repo. `versionCode` = numero di run della Action.
- Se la build in CI fallisce, gli errori finiscono in un **commento sul commit** (utile quando non si possono leggere i log di Actions).
- Nessun test su dispositivo nell'ambiente di sviluppo: UI e integrazioni (Health Connect, MyWhoosh, widget, notifiche) vanno verificate sul telefono.
- Test JUnit in `android/app/src/test/` (`./gradlew testDebugUnitTest`, eseguiti anche dalla GitHub Action). Logica non banale va estratta in funzioni pure e testata.
- Dopo aver cambiato `FORMULA_VERSION` **controlla che la modifica sia davvero nel file** (in passato due incrementi non erano stati applicati).
- Room usa `exportSchema = false`, versione 3: ogni modifica alle entity richiede una nuova `Migration` (mai `fallbackToDestructiveMigration()`: si perderebbero i dati della palestra).
- `Summary` e le classi che contiene sono `@Serializable` (cache): aggiungendo campi metti un valore di default, così la cache vecchia si legge ancora. Se cambi una **formula**, incrementa `CoachConfig.FORMULA_VERSION`: la cache calcolata con le regole vecchie viene scartata.
- Le costanti delle formule stanno **solo** in `summary/CoachConfig.kt` (le soglie delle zone in `Zones.kt` sono rimaste lì).
- Commit in italiano, messaggi brevi che spiegano il perché.
