# CLAUDE.md

Istruzioni per Claude Code su questo repository. Rispondi e commenta il codice in **italiano**.

## Cos'è

**Hybrid Coach**: app Android personale per chi fa ciclismo + palestra. Mostra un riepilogo giorno per giorno (ultimi 14 giorni) che unisce:

- **Bici** da Intervals.icu (API key personale dell'utente)
- **Palestra** registrata a mano nell'app (database locale Room)
- **Recupero** da Garmin tramite Health Connect (HRV, FC a riposo, sonno, altre attività)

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
| `data/GymDatabase.kt` | Entity `GymEntry` (una riga = un esercizio in un giorno, `epochDay` come data), `GymDao`, database Room |
| `data/SettingsStore.kt` | DataStore: ID atleta e API key Intervals, obiettivo (oggi non usato) |
| `health/HealthRepository.kt` | Permessi e letture Health Connect, con paginazione; legge ogni tipo solo se il suo permesso è concesso; `diagnostics()` per la verifica fonti; aggrega per giorno (HRV media, FC riposo minima, sonno attribuito al giorno del risveglio) |
| `intervals/IntervalsClient.kt` | `GET .../activities` e `GET .../wellness` (HRV Garmin, sonno, FC riposo, fatica `atl` e forma `ctl`), Basic auth con utente `API_KEY` |
| `summary/Readiness.kt` | Punteggio di prontezza 0-100 e fasce `READINESS_BANDS` con consiglio (funzioni pure, testate in `ReadinessTest`) |
| `summary/SummaryRepository.kt` | Unisce le tre fonti in `Summary`/`DaySummary`; raccoglie gli errori come `warnings` invece di fallire |
| `ui/ViewModels.kt` | `TodayViewModel`, `GymViewModel`, `SettingsViewModel` + factory `appViewModelFactory` |
| `ui/MainActivity.kt` | Scaffold con bottom bar e Navigation Compose (Oggi, Palestra, Impostazioni) |
| `ui/ReadinessViews.kt` | Card prontezza: spiegazione (icona ⓘ), grafico 14 giorni con fasce colorate (Canvas, tocco per il valore), legenda macro stati |
| `ui/TodayScreen.kt` | Riepilogo settimanale, recupero di oggi rispetto alla media, schede dei 14 giorni |
| `ui/GymScreen.kt` | Inserimento ed elenco esercizi |
| `ui/SettingsScreen.kt` | Credenziali Intervals e obiettivo |
| `ui/PrivacyActivity.kt` | Spiegazione dell'uso dei dati, richiesta da Health Connect (intent `ACTION_SHOW_PERMISSIONS_RATIONALE` e alias per Android 14+ nel manifest) |

## Regole del dominio da rispettare

- **Doppioni** (logica in `summary/Dedup.kt`, testata in `src/test/.../DedupTest.kt`):
  - su Intervals la stessa seduta può comparire due volte (MyWhoosh la carica direttamente e la copia riscritta da mywhoosh2garmin arriva via Garmin): si tiene una copia sola, quella con più dati (a parità, quella col nome MyWhoosh);
  - se Intervals è configurato, da Health Connect si escludono le attività di ciclismo (`EXERCISE_TYPE_BIKING`, `BIKING_STATIONARY`) e ogni seduta che corrisponde a una di Intervals (es. i pesi Garmin);
  - due sedute sono la stessa se iniziano a meno di 10 minuti e la durata differisce al massimo del 15% o di 3 minuti.
- **Tipi Intervals:** solo `RIDE_TYPES` contano come bici (carico bici); le altre attività (es. `WeightTraining`) vanno tra le "altre" e i pesi contano nelle sedute di forza della settimana.
- **Recupero:** HRV preferibilmente dal benessere Intervals (Garmin non lo manda a Health Connect); FC a riposo e sonno da Health Connect, con Intervals come riserva.
- **Prontezza** (`summary/Readiness.kt`): media pesata di componenti 0-100 (sonno stanotte 20%, sonno 3 notti 10%, HRV vs media 25%, FC riposo vs media 15%, carico ATL/CTL 20%, forza ieri/l'altro ieri 10%); i componenti senza dati si escludono e il peso si ridistribuisce; servono almeno 2 componenti. Fasce come Garmin (95/75/50/25). Lo storico dei 14 giorni usa per ogni giorno le medie dei 14 giorni precedenti (per questo si leggono 28 giorni di recupero). Non è il Training Readiness di Garmin, che non è leggibile.
- **Fonti indipendenti:** se una fonte fallisce (permessi mancanti, Intervals giù), il riepilogo deve comunque mostrare le altre e un avviso.
- **Health Connect:** ogni nuovo tipo di record richiede di aggiornare *insieme* il set `permissions` in `HealthRepository` e i `<uses-permission android:name="android.permission.health.READ_...">` nel manifest. Garmin non scrive tutto (per esempio Body Battery non è un tipo di Health Connect).
- **Niente Strava:** scelta voluta per via dei termini della sua API.
- **Segreti:** l'API key di Intervals sta solo nel DataStore del telefono; non metterla in codice, log o file versionati.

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
