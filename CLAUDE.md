# CLAUDE.md

Istruzioni per Claude Code su questo repository. Rispondi e commenta il codice in **italiano**.

## Cos'è

**Hybrid Coach**: app Android personale per chi fa sport aerobici (bici, corsa, nuoto, camminata…) + palestra. Mostra un riepilogo giorno per giorno (ultimi 14 giorni) che unisce:

- **Attività** da Intervals.icu (API key), MyWhoosh (login, API non ufficiali), Hevy (API key, serve Hevy Pro), Health Connect (qualsiasi app, es. Garmin) e inserite a mano, senza doppioni
- **Palestra** registrata a mano nell'app (database locale Room) o importata da Hevy
- **Recupero** da Health Connect e dal benessere Intervals (HRV, FC a riposo, sonno, fatica/forma)

Nessun backend: tutti i dati restano sul telefono. Un coach AI (Claude via Supabase Edge Function) esisteva nel primo commit (`badbd63`) ed è stato **tolto di proposito** in `66840d7`: non reintrodurlo se non richiesto esplicitamente.

## Chi ci lavora

L'autore è uno sviluppatore Java/backend, **nuovo allo sviluppo Android**. Spiega le scelte specifiche di Android/Compose quando non sono ovvie e preferisci soluzioni semplici a pattern sofisticati.

## Stack

- Kotlin 2.0.21, Jetpack Compose (BOM 2024.10.01), Material 3
- AGP 8.9.1, Gradle 8.14.3 (wrapper), JDK 17+, compileSdk 36 (richiesto da Health Connect 1.1.0), targetSdk 35, minSdk 28
- Room 2.6.1 (con KSP), DataStore Preferences, Health Connect `connect-client` 1.1.0
- OkHttp 4 + kotlinx.serialization per la rete
- **Niente Hilt**: dipendenze create a mano in `AppContainer` (`HybridCoachApp.kt`)
- Versioni scritte direttamente nei `build.gradle.kts` (nessun version catalog)

## Struttura

Tutto il codice è in `android/app/src/main/java/it/andreaferra/hybridcoach/`:

| File | Ruolo |
|---|---|
| `HybridCoachApp.kt` | `Application` + `AppContainer` (DI manuale: OkHttp, settings, DAO, repository) |
| `data/GymDatabase.kt` | Room v2: `GymEntry` (esercizio di palestra) e `ManualActivity` (attività inserita a mano, ora facoltativa); migrazione 1→2 |
| `data/SettingsStore.kt` | DataStore: ID atleta Intervals, obiettivo, email MyWhoosh, FTP e FC max; API key Intervals e token MyWhoosh **cifrati** con `SecretBox` (migra la vecchia API key in chiaro) |
| `data/SecretBox.kt` | Cifratura AES-GCM con chiave nell'Android Keystore (EncryptedSharedPreferences è deprecato) |
| `hevy/HevyClient.kt`, `HevyMapping.kt` | API pubblica Hevy (`GET /v1/workouts`, header `api-key`, max 10 per pagina, dal più recente); righe esercizio leggibili, durata e RPE medio (funzioni pure, testate in `HevyMappingTest`) |
| `mywhoosh/MyWhooshClient.kt`, `MyWhooshParser.kt` | Login e elenco attività MyWhoosh, portati da `andreaferra/mywhoosh2garmin`; parser tollerante testato |
| `summary/Activities.kt` | Modello unico `ActivityItem` (fonte, tipo, ora, metriche) e `mergeActivities` per unire tutte le fonti senza doppioni |
| `summary/Load.kt` | Carico su scala unica tipo TSS: `powerLoad` (bici), `hrLoad` (hrTSS da TRIMP), `withComputedLoad`; testato in `LoadTest` |
| `health/HealthRepository.kt` | Permessi e letture Health Connect, con paginazione; legge ogni tipo solo se il suo permesso è concesso; `diagnostics()` per la verifica fonti; aggrega per giorno (HRV media, FC riposo minima, sonno attribuito al giorno del risveglio) |
| `intervals/IntervalsClient.kt` | `GET .../activities` e `GET .../wellness` (HRV Garmin, sonno, FC riposo, fatica `atl` e forma `ctl`), Basic auth con utente `API_KEY` |
| `summary/Readiness.kt` | Punteggio di prontezza 0-100 e fasce `READINESS_BANDS` con consiglio (funzioni pure, testate in `ReadinessTest`) |
| `summary/SummaryRepository.kt` | Unisce le tre fonti in `Summary`/`DaySummary`; raccoglie gli errori come `warnings` invece di fallire |
| `summary/ExportFormatter.kt` | `exportMarkdown`: dati in Markdown (obiettivo, prontezza, attività, palestra, recupero, domanda finale) per un assistente AI; testato in `ExportFormatterTest` |
| `ui/ViewModels.kt` | `TodayViewModel`, `GymViewModel`, `SettingsViewModel`, `ExportViewModel` + factory `appViewModelFactory` |
| `ui/ExportViews.kt` | Riquadro "Esporta per AI" (7/14/28 giorni, domanda facoltativa, condividi o copia) e `HandleExportResult` (menù di condivisione Android / appunti) |
| `ui/Theme.kt` | Tema scuro (sempre), colori `HcColors`, componenti `HcCard`, `StatTile`, `SectionTitle` (tutti con parametro `help` facoltativo) |
| `ui/Help.kt` | Spiegazioni di campi e valori: `HelpText`, `InfoButton` (icona ⓘ che apre una finestrina), `HelpDialog` e l'oggetto `Help` con **tutti** i testi |
| `ui/MainActivity.kt` | Scaffold con bottom bar e Navigation Compose (Oggi, Registra, Impostazioni). Niente menù laterale: con 3 sezioni la barra in basso è più comoda |
| `ui/ReadinessViews.kt` | Card prontezza: spiegazione (icona ⓘ), grafico 14 giorni con fasce colorate (Canvas, tocco per il valore), legenda macro stati |
| `ui/TodayScreen.kt` | Riepilogo settimanale, recupero di oggi rispetto alla media, schede dei 14 giorni |
| `ui/GymScreen.kt` | Scheda "Registra": sottoschede Attività (inserimento manuale) e Palestra |
| `ui/SettingsScreen.kt` | Riquadri Intervals, MyWhoosh (login), Hevy, Obiettivo, Profilo atleta (FTP, FC max), Export per AI, Verifica fonti |
| `ui/PrivacyActivity.kt` | Spiegazione dell'uso dei dati, richiesta da Health Connect (intent `ACTION_SHOW_PERMISSIONS_RATIONALE` e alias per Android 14+ nel manifest) |

## Regole del dominio da rispettare

- **Doppioni** (`summary/Dedup.kt` + `summary/Activities.kt`, testati in `DedupTest` e `ActivitiesTest`):
  - tutte le attività (Intervals, MyWhoosh, Health Connect, manuali) passano da `mergeActivities`: due sedute dello **stesso tipo** sono la stessa se iniziano a meno di 10 minuti e la durata differisce al massimo del 15% o di 3 minuti;
  - tra i doppioni si tiene quella con più dati (`richness`); a parità vince la fonte con rank più alto (Intervals > MyWhoosh = Hevy > Health Connect > Manuale) e, dentro Intervals, la copia col nome "MyWhoosh";
  - le attività senza ora (manuali senza ora) non si scartano mai;
  - se Intervals è configurato, da Health Connect si escludono comunque le attività di ciclismo (`EXERCISE_TYPE_BIKING`, `BIKING_STATIONARY`).
- **Tipi di attività** (`ActivityKind`): RIDE, RUN, SWIM, WALK, STRENGTH, OTHER. Tutti tranne STRENGTH sono `endurance` e si sommano nel **carico aerobico** settimanale (anche diviso per sport). I nomi dell'enum sono salvati nel DB per le attività manuali: non rinominarli. Mappatura da Intervals (`intervalsKind`) e da Health Connect in `SummaryRepository`.
- **Carico** (`summary/Load.kt`), un'ora alla soglia ≈ 100 per ogni sport:
  - bici: **potenza** (TSS da NP, o potenza media, e FTP); se manca, cardio;
  - altri sport aerobici: **solo cardio** (hrTSS: TRIMP di Banister con FC media, FC max e FC a riposo; soglia = 85% della riserva cardiaca), mai la potenza;
  - senza dati: si tiene l'RPE (manuali, "≈") o il carico di Intervals (`LoadBasis.SOURCE`);
  - forza: niente cardio, solo RPE;
  - FTP e FC max dal **Profilo atleta** nelle impostazioni, altrimenti quelli di Intervals (`icu_ftp`, `athlete_max_hr`); FC a riposo = media personale dal recupero, altrimenti `icu_resting_hr`;
  - la UI e l'export mostrano sempre come è stato calcolato (`loadBasis`).
- **Recupero:** HRV preferibilmente dal benessere Intervals (Garmin non lo manda a Health Connect); FC a riposo e sonno da Health Connect, con Intervals come riserva.
- **Prontezza** (`summary/Readiness.kt`): media pesata di componenti 0-100 (sonno stanotte 20%, sonno 3 notti 10%, HRV vs media 25%, FC riposo vs media 15%, carico ATL/CTL 20%, forza ieri/l'altro ieri 10%); i componenti senza dati si escludono e il peso si ridistribuisce; servono almeno 2 componenti. Fasce come Garmin (95/75/50/25). Lo storico dei 14 giorni usa per ogni giorno le medie dei 14 giorni precedenti (per questo si leggono 28 giorni di recupero). Non è il Training Readiness di Garmin, che non è leggibile.
- **Fonti indipendenti:** se una fonte fallisce (permessi mancanti, Intervals giù), il riepilogo deve comunque mostrare le altre e un avviso.
- **Health Connect:** la FC media di una seduta si calcola dai campioni `HeartRateRecord` dentro l'intervallo della seduta (permesso `READ_HEART_RATE`; senza permesso la seduta arriva senza FC). Ogni nuovo tipo di record richiede di aggiornare *insieme* il set `permissions` in `HealthRepository` e i `<uses-permission android:name="android.permission.health.READ_...">` nel manifest. Garmin non scrive tutto (per esempio Body Battery non è un tipo di Health Connect).
- **Hevy:** ogni allenamento diventa un'attività di forza (passa dai doppioni, carico ≈ da durata e RPE medio se presente) e i suoi esercizi finiscono **sempre** nella palestra del giorno (`DaySummary.gym`), anche se tra i doppioni vince la seduta dell'orologio. Le serie di riscaldamento non contano. API key cifrata con `SecretBox` come quella di Intervals.
- **Niente Strava:** scelta voluta per via dei termini della sua API.
- **Segreti:** API key Intervals e Hevy e token MyWhoosh solo cifrati con `SecretBox` nel DataStore; la password MyWhoosh non si salva; la UI non mostra mai la chiave salvata. Niente segreti in codice, log o file versionati.
- **MyWhoosh:** API non ufficiali, possono cambiare. Su 401 la sessione si cancella e l'utente rifà l'accesso.
- **Spiegazioni:** ogni campo di inserimento e ogni valore mostrato ha la sua ⓘ. Un campo o valore nuovo va aggiunto insieme al suo testo in `Help` (campi di testo: `trailingIcon = { InfoButton(...) }`; riquadri e titoli: parametro `help`). I testi devono restare coerenti con i calcoli: se cambi una regola, aggiorna anche la spiegazione.
- **Export per AI:** mai includere credenziali o token; solo dati di allenamento e obiettivo. Condivisione tramite `Intent.ACTION_SEND` (testo), così l'utente sceglie l'app.
- **Attività manuali:** carico stimato da durata e RPE (`estimatedLoad`, ~TSS), mostrato con "≈" e non usato per scegliere tra doppioni.

## Comandi

Dalla cartella `android/`:

```bash
./gradlew assembleDebug        # build APK debug
./gradlew installDebug         # installa sul dispositivo collegato
./gradlew testDebugUnitTest    # test JUnit
./gradlew lint                 # lint Android
```

Serve `android/local.properties` con `sdk.dir=...` (lo crea Android Studio; è in `.gitignore`).

## Stato e attenzioni

- Il codice è stato scritto **senza poter compilare** (ambiente senza Android SDK): il primo build potrebbe avere errori. Se li correggi, mantieni lo stile esistente.
- Test JUnit in `android/app/src/test/` (`./gradlew testDebugUnitTest`, eseguiti anche dalla GitHub Action). Logica non banale va estratta in funzioni pure e testata.
- `room` usa `exportSchema = false` e versione 1: se cambi `GymEntry` serve una migrazione (o `fallbackToDestructiveMigration()` solo finché l'app è personale, avvisando l'utente).
- Commit in italiano, messaggi brevi che spiegano il perché.
