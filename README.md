# Hybrid Coach

App Android per chi fa **bici + palestra**: mette insieme in un unico riepilogo giorno per giorno

- le **uscite in bici** da Intervals.icu (durata, km, carico, NP);
- gli **allenamenti di palestra**, registrati nell'app (esercizio, serie, ripetizioni, kg, RPE);
- il **recupero** da Garmin tramite Health Connect (HRV, FC a riposo, sonno, altre attività).

Tutti i dati restano sul telefono: non c'è nessun backend.

## Struttura

| Percorso | Cosa contiene |
|---|---|
| `android/` | App Kotlin + Jetpack Compose (Room, DataStore, Health Connect, OkHttp) |
| `android/.../summary/SummaryRepository.kt` | Unisce bici, palestra e recupero giorno per giorno |
| `android/.../health/HealthRepository.kt` | Lettura da Health Connect |
| `android/.../intervals/IntervalsClient.kt` | Client API Intervals.icu |
| `android/.../data/` | Database palestra (Room) e impostazioni (DataStore) |

## Messa in funzione

1. Apri la cartella `android/` con Android Studio e avvia sul telefono.
2. **Garmin Connect** → Impostazioni → App collegate → **Health Connect**: attiva la sincronizzazione (Android 14+).
3. Nell'app, tab *Oggi* → **Concedi accesso** a Health Connect.
4. Tab *Impostazioni* → ID atleta e API key di **Intervals.icu** (intervals.icu → Settings → Developer Settings).
5. Tab *Palestra* → registra gli esercizi della seduta.

## Schermate
- **Oggi:** carico bici e sedute di palestra degli ultimi 7 giorni, recupero di oggi rispetto alla media, e una scheda per ciascuno degli ultimi 14 giorni (le frecce ↓/↑ segnalano un HRV oltre il 10% sotto o sopra la media).
- **Palestra:** inserimento ed elenco degli esercizi.
- **Impostazioni:** credenziali Intervals.icu e obiettivo.

## Note
- Se le uscite arrivano da Intervals, da Health Connect si prendono solo le altre attività, per non contarle due volte.
- Health Connect non riceve tutte le metriche Garmin (per esempio Body Battery non esiste come tipo di dato). Per l'accesso diretto serve il programma sviluppatori Garmin (livello Starter, per aziende).
- Strava non è usato: i termini della sua API sono restrittivi.
- **Stato:** prima versione, scritta senza poter compilare l'app Android nell'ambiente in cui è stata generata. Al primo build in Android Studio potrebbero servire piccole correzioni.
