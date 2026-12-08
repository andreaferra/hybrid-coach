# Hybrid Coach

App Android per chi fa **bici + palestra**: unisce uscite (Intervals.icu), allenamenti di forza (registrati nell'app) e recupero (HRV, FC a riposo, sonno da Garmin tramite Health Connect) e chiede a **Claude** il consiglio per la seduta di oggi.

```
Telefono (Android)                         Supabase                         Anthropic
┌──────────────────────────┐   JWT    ┌────────────────────────┐  API key ┌─────────┐
│ Health Connect (Garmin)  │ ───────▶ │ Edge Function "coach"  │ ───────▶ │ Claude  │
│ Intervals.icu (API key)  │          │ - verifica utente      │          └─────────┘
│ Palestra (Room, locale)  │ ◀─────── │ - limite giornaliero   │
│ → riassunto JSON 14 gg   │ consiglio│ - chiave Anthropic     │
└──────────────────────────┘          └────────────────────────┘
```

La chiave Anthropic resta solo su Supabase: l'app usa un utente anonimo di Supabase e non contiene segreti.

## Struttura

| Percorso | Cosa contiene |
|---|---|
| `android/` | App Kotlin + Jetpack Compose (Room, DataStore, Health Connect, OkHttp) |
| `android/.../coach/ContextBuilder.kt` | Costruisce il riassunto compatto mandato a Claude |
| `android/.../coach/CoachClient.kt` | Login anonimo Supabase + chiamata alla funzione |
| `supabase/functions/coach/index.ts` | Edge Function: autenticazione, limite, chiamata a Claude, prompt del coach |
| `supabase/migrations/` | Tabella `coach_calls` per il limite giornaliero |

## Messa in funzione

### 1. Chiave Anthropic
1. Crea un account su <https://console.anthropic.com>, aggiungi un metodo di pagamento.
2. *API Keys* → crea una chiave e copiala (la vedi una volta sola).
3. Consigliato: imposta un limite di spesa mensile basso (es. 5 €) in *Limits*.

### 2. Progetto Supabase
1. Crea un account e un progetto su <https://supabase.com> (regione Europa, es. Frankfurt).
2. *Authentication → Sign In / Providers*: abilita **Anonymous sign-ins**.
3. Installa la CLI: `npm i -g supabase` (oppure `brew install supabase/tap/supabase`).
4. Dalla cartella del repo:
   ```bash
   supabase login
   supabase link --project-ref <ID_PROGETTO>      # l'ID è nell'URL del progetto
   supabase db push                               # crea la tabella coach_calls
   supabase secrets set ANTHROPIC_API_KEY=sk-ant-...
   supabase functions deploy coach
   ```
   Opzionali: `supabase secrets set COACH_MODEL=claude-sonnet-5-5` (analisi più approfondite, costa di più) e `COACH_DAILY_LIMIT=10`.

### 3. App Android
1. Apri la cartella `android/` con Android Studio.
2. Crea `android/local.properties` (non va su git) con i valori di *Project Settings → API*:
   ```properties
   sdk.dir=/percorso/Android/Sdk
   supabase.url=https://<ID_PROGETTO>.supabase.co
   supabase.anonKey=<anon public key>
   ```
3. Avvia sul telefono.

### 4. Sul telefono
- **Garmin Connect** → Impostazioni → App collegate → **Health Connect**: attiva la sincronizzazione (Android 14+).
- Nell'app, tab *Oggi* → **Concedi accesso** a Health Connect.
- Tab *Impostazioni* → ID atleta e API key di **Intervals.icu** (intervals.icu → Settings → Developer Settings) e il tuo obiettivo.
- Tab *Palestra* → registra gli esercizi della seduta.

## Come funziona il consiglio
- Una volta al giorno, all'apertura, l'app genera il consiglio; il pulsante **Rigenera** lo ricalcola.
- Il contesto contiene solo riassunti per giorno (durata, carico, NP, FC media, esercizi con serie e carichi, HRV, FC a riposo, ore di sonno) degli ultimi 14 giorni.
- Se le uscite arrivano da Intervals, da Health Connect si prendono solo le altre attività, per non contarle due volte.
- Il prompt del coach è in `supabase/functions/coach/index.ts` (`SYSTEM_PROMPT`): modificalo lì e rifai il deploy, senza aggiornare l'app.

## Note
- **Privacy:** HRV e sonno sono dati sanitari per il GDPR. Prima di distribuire l'app ad altri servono informativa, consenso esplicito e verifica dei termini Anthropic/Supabase (DPA). La schermata `PrivacyActivity` è un punto di partenza, non un'informativa legale.
- **Strava:** non è usato di proposito, perché i termini dell'API Strava limitano l'uso dei dati con l'AI.
- **Garmin:** Health Connect non riceve tutte le metriche Garmin (per esempio Body Battery non esiste come tipo di dato). Per l'accesso diretto serve il programma sviluppatori Garmin (livello Starter, per aziende).
- **Stato:** prima versione, scritta senza poter compilare l'app Android nell'ambiente in cui è stata generata. Al primo build in Android Studio potrebbero servire piccole correzioni.
