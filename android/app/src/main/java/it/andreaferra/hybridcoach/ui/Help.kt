package it.andreaferra.hybridcoach.ui

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Spiegazioni dei campi e dei valori. Su telefono un tooltip "al passaggio del mouse" non esiste e quello
 * a pressione lunga non lo scopre nessuno: si usa un'icona ⓘ che apre una finestrina, come nella card Prontezza.
 * Tutti i testi sono qui, così si correggono in un posto solo.
 */

data class HelpText(val title: String, val body: String)

/** Icona ⓘ che apre la spiegazione. [boxSize] piccolo per stare dentro i campi di testo. */
@Composable
fun InfoButton(help: HelpText, modifier: Modifier = Modifier, boxSize: Dp = 32.dp) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = modifier.size(boxSize)) {
        Icon(Icons.Outlined.Info, contentDescription = "Spiegazione: ${help.title}", tint = HcColors.Muted, modifier = Modifier.size(18.dp))
    }
    if (open) HelpDialog(help) { open = false }
}

@Composable
fun HelpDialog(help: HelpText, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HcColors.Card,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Chiudi") } },
        title = { Text(help.title) },
        // Scorrevole: alcune spiegazioni (es. la legenda delle attività) sono lunghe
        text = { Text(help.body, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.verticalScroll(rememberScrollState())) },
    )
}

object Help {

    // ── Impostazioni: Intervals.icu ──

    val INTERVALS = HelpText(
        "Intervals.icu",
        "Sito gratuito di analisi degli allenamenti, collegabile a Garmin, Wahoo, Zwift e altri. " +
            "Da qui l'app legge le attività (con potenza, FC e carico), l'HRV, il sonno e la forma/fatica.\n\n" +
            "Se non lo usi puoi lasciarlo vuoto: le attività arrivano comunque da Health Connect.",
    )
    val INTERVALS_ID = HelpText(
        "ID atleta",
        "Il codice del tuo profilo Intervals.icu: inizia con \"i\" seguito da numeri (es. i123456).\n\n" +
            "Lo trovi su intervals.icu in Settings > Developer Settings, sotto \"Athlete ID\".",
    )
    val INTERVALS_KEY = HelpText(
        "API key Intervals",
        "Chiave personale che permette all'app di leggere i tuoi dati. Si crea su intervals.icu in Settings > " +
            "Developer Settings > API key.\n\n" +
            "Viene salvata cifrata sul telefono e non viene mai mostrata. Per cambiarla incolla la nuova; " +
            "lascia il campo vuoto per tenere quella salvata.",
    )

    // ── Impostazioni: MyWhoosh ──

    val MYWHOOSH = HelpText(
        "MyWhoosh",
        "Legge le uscite sui rulli direttamente da MyWhoosh, utile se non le carichi su Intervals o Garmin. " +
            "Se la stessa uscita arriva anche da un'altra fonte, l'app ne tiene una sola.\n\n" +
            "Usa API non ufficiali: MyWhoosh può cambiarle e il collegamento può smettere di funzionare.",
    )
    val MYWHOOSH2GARMIN = HelpText(
        "Sincronizza su Garmin",
        "Chiede all'app MyWhoosh2Garmin di caricare subito su Garmin Connect le nuove uscite MyWhoosh (come il suo controllo " +
            "automatico, ma adesso). L'esito arriva con una notifica di MyWhoosh2Garmin. Dopo qualche minuto Garmin le passa " +
            "a Intervals: aggiorna il riepilogo per vederle con potenza e carico.\n\n" +
            "Serve MyWhoosh2Garmin installata, aggiornata e con l'accesso a MyWhoosh e Garmin fatto. Il login a MyWhoosh di " +
            "questa schermata è separato: serve solo a Hybrid Coach per leggere le uscite."
    )
    val MYWHOOSH_EMAIL = HelpText("Email MyWhoosh", "L'email con cui accedi all'app MyWhoosh.")
    val MYWHOOSH_PASSWORD = HelpText(
        "Password MyWhoosh",
        "Serve solo per l'accesso e non viene salvata: l'app conserva un token di sessione cifrato. " +
            "Se la sessione scade, ti verrà chiesto di accedere di nuovo.",
    )

    // ── Impostazioni: Hevy ──

    val HEVY = HelpText(
        "Hevy",
        "App per registrare la palestra. Con la sua API key l'app importa da sola gli allenamenti: " +
            "esercizi, serie, ripetizioni e pesi (le serie di riscaldamento non contano).\n\n" +
            "Se segni l'RPE delle serie in Hevy, l'app stima anche il carico della seduta.",
    )
    val HEVY_KEY = HelpText(
        "API key Hevy",
        "Serve un abbonamento Hevy Pro. Su hevy.com vai in Settings > Developer e crea la chiave, poi incollala qui.\n\n" +
            "Viene salvata cifrata sul telefono e non viene mai mostrata.",
    )

    // ── Impostazioni: obiettivo e profilo ──

    val GOAL = HelpText(
        "Obiettivo",
        "Cosa stai preparando e per quando (es. \"granfondo di 120 km a maggio, mantenere la forza in palestra\").\n\n" +
            "Viene inserito nell'export per l'AI, che lo usa per i consigli. Non cambia i calcoli dell'app.",
    )
    val PROFILE = HelpText(
        "Profilo atleta",
        "Valori personali per calcolare il carico degli allenamenti su una scala unica: un'ora al massimo " +
            "sostenibile (alla soglia) vale circa 100, in qualsiasi sport.\n\n" +
            "• Bici: si usa la potenza rispetto alla FTP.\n" +
            "• Corsa, nuoto, camminata e altri: si usa la frequenza cardiaca rispetto a FC massima e FC a riposo.\n\n" +
            "Lasciando i campi vuoti si usano i valori impostati su Intervals.icu, se ci sono. " +
            "La FC a riposo non si inserisce: è la tua media misurata dall'orologio.",
    )
    val FTP = HelpText(
        "FTP (W)",
        "Functional Threshold Power: la potenza media che riesci a tenere per circa un'ora.\n\n" +
            "Se non la conosci, usa quella stimata da Garmin o Intervals, oppure fai un test di 20 minuti a tutta " +
            "e moltiplica la potenza media per 0,95.\n\n" +
            "Valori accettati: 50-600 W. Aggiornala dopo ogni test: con una FTP troppo bassa il carico risulta gonfiato.",
    )
    val SLEEP_NEED = HelpText(
        "Bisogno di sonno",
        "Quante ore di sonno effettivo ti servono per sentirti riposato (di solito 7-9). La prontezza confronta il " +
            "sonno di ogni notte con questo valore: al bisogno o oltre il punteggio della durata è pieno, all'80% vale metà.\n\n" +
            "Vuoto = 7,5 ore. Valori accettati: 5-11 ore, con la virgola (es. 7,5).",
    )
    val EXPORT_GOAL = HelpText(
        "Obiettivo",
        "Senza obiettivo l'AI può solo commentare i numeri. Scrivi cosa vuoi ottenere e per quando " +
            "(es. \"granfondo di 120 km a maggio\", \"perdere 3 kg mantenendo la forza\"). " +
            "Si salva nelle impostazioni (riquadro Obiettivo) e si usa per tutti gli export.",
    )
    val LTHR = HelpText(
        "FC di soglia (bpm)",
        "La frequenza cardiaca alla soglia anaerobica: su Garmin è la \"SAFC\" (Profilo utente → Zone FC e potenza). " +
            "Mettila uguale a Garmin: decide quando un'uscita è \"Tempo\" (aerobico alto) nel Load Focus, cioè FC media " +
            "almeno l'85,5% della soglia, come le uscite che Garmin classifica Tempo.\n\n" +
            "Vuota = stimata come FC a riposo + 85% della riserva (FC max − riposo). Valori accettati: 100-210 bpm.",
    )
    val MAX_HR = HelpText(
        "FC massima (bpm)",
        "La frequenza cardiaca più alta che hai registrato in uno sforzo massimale (es. fine di una salita a tutta, " +
            "sprint finale di una corsa).\n\n" +
            "Meglio un valore misurato della formula 220 − età, che può sbagliare di 10-15 battiti. " +
            "Valori accettati: 120-230 bpm.",
    )

    // ── Impostazioni: export e verifica ──

    val EXPORT = HelpText(
        "Esporta per AI",
        "Crea un testo con obiettivo, prontezza, attività, palestra e recupero del periodo scelto, " +
            "da incollare in Claude, ChatGPT o un'altra AI per farti consigliare.\n\n" +
            "• 7 / 14 / 28 giorni: quanti giorni includere. Per un piano settimanale bastano 14; per valutare un " +
            "blocco di allenamento meglio 28.\n" +
            "• Condividi: apre il menù di Android per inviarlo a un'app.\n" +
            "• Copia: lo mette negli appunti da incollare.\n\n" +
            "Include anche FTP e FC di soglia usate, IF di ogni uscita in bici, RPE, serie e volume della palestra, " +
            "baseline di HRV e FC a riposo con il trend, e un avviso se il peso è vecchio. I dati mancanti sono scritti " +
            "\"n.d.\", diversi dallo zero. Se l'obiettivo non è impostato, te lo chiede prima.\n\n" +
            "API key, token e password non sono mai inclusi.",
    )
    val EXPORT_QUESTION = HelpText(
        "Domanda per l'AI",
        "La richiesta che viene messa in fondo al testo (es. \"preparami il piano della prossima settimana\"). " +
            "Se la lasci vuota, l'app chiede un'analisi del periodo e consigli per i prossimi 7 giorni.",
    )
    val CHECK_SOURCES = HelpText(
        "Verifica fonti",
        "Controlla, fonte per fonte, se l'app riceve dati e da quali app arrivano. " +
            "Usala quando manca qualcosa nel riepilogo: per esempio \"permesso NON concesso\" vuol dire che va " +
            "dato l'accesso in Health Connect, \"0 dati\" che l'app di origine (es. Garmin Connect) non li scrive.",
    )

    // ── Oggi: settimana ──

    val WEEK_TOTAL = HelpText(
        "Allenamenti",
        "Sedute aerobiche più giorni di forza negli ultimi 7 giorni (oggi compreso), " +
            "contando una volta sola le attività arrivate da più fonti.",
    )
    val WEEK_ENDURANCE = HelpText(
        "Aerobici",
        "Sedute di bici, corsa, nuoto, camminata e altri sport aerobici negli ultimi 7 giorni.",
    )
    val WEEK_STRENGTH = HelpText(
        "Forza",
        "Giorni con palestra negli ultimi 7: registrata nell'app, importata da Hevy o seduta di forza " +
            "dall'orologio. Si contano i giorni, non le sedute.",
    )
    val WEEK_LOAD = HelpText(
        "Carico aerobico",
        "Somma del carico delle sedute aerobiche degli ultimi 7 giorni. Un'ora alla soglia vale circa 100, " +
            "quindi bici, corsa e nuoto si possono sommare. Sotto trovi la ripartizione per sport.\n\n" +
            "Conta più l'andamento del numero: aumenti di oltre il 10-15% a settimana fanno crescere il rischio " +
            "di sovraccarico. La forza non è inclusa: il suo effetto entra nella Prontezza.",
    )

    // ── Oggi: recupero ──

    val HRV = HelpText(
        "HRV (ms)",
        "Variabilità della frequenza cardiaca misurata di notte (rMSSD, in millisecondi). Il valore è " +
            "personale: si confronta solo con la tua media, indicata sotto.\n\n" +
            "• Intorno o sopra la media: buon recupero.\n" +
            "• Nettamente sotto (oltre il 10%): stress, fatica, malattia in arrivo, alcol o poco sonno.",
    )
    val RESTING_HR = HelpText(
        "FC a riposo (bpm)",
        "Battiti al minuto più bassi a riposo, di solito durante la notte. Sotto trovi la tua media.\n\n" +
            "Qualche battito sopra la media (5 o più) indica spesso fatica, disidratazione o malattia.",
    )
    val SLEEP = HelpText(
        "Ore di sonno",
        "Tempo effettivamente dormito: somma delle fasi di sonno (leggero, profondo, REM) registrate dall'orologio, " +
            "senza i momenti in cui eri sveglio a letto. Se l'orologio non registra le fasi, si usa la durata della sessione.\n\n" +
            "Il sonno conta nel giorno in cui ti svegli: quello di stanotte appartiene a oggi. I pisolini si sommano; " +
            "se due app registrano lo stesso sonno, si tiene una sola delle due.",
    )

    // ── Oggi: legenda delle attività ──

    val ACTIVITY_LEGEND = HelpText(
        "Come leggere le attività",
        "Ogni giorno mostra le attività da tutte le fonti, senza doppioni, la palestra e il recupero.\n\n" +
            "Doppioni: due attività dello stesso tipo che si sovrappongono per più di 5 minuti sono la stessa seduta; " +
            "si tiene quella con più dati (potenza, poi FC) completata con i dati dell'altra. Le attività con durata 0 " +
            "o senza FC, potenza e distanza si scartano (lo dice un avviso). Se un'attività finisce a meno di 10 minuti " +
            "dall'inizio di un'altra dello stesso tipo, è segnata \"(riscaldamento?)\".\n\n" +
            "• min, km: durata in movimento e distanza.\n" +
            "• carico N: impegno della seduta (1 h alla soglia ≈ 100). Tra parentesi come è calcolato:\n" +
            "   – potenza: dalla potenza rispetto alla FTP (solo bici);\n" +
            "   – cardio: dalla FC media rispetto a FC max e a riposo;\n" +
            "   – RPE: stima dalla fatica percepita (il segno ≈ indica una stima);\n" +
            "   – fonte: valore calcolato da Intervals.icu;\n" +
            "   – RPE seduta (forza): minuti × fatica percepita della seduta. Se non hai segnato l'RPE (in Hevy, " +
            "Intervals o nella palestra dell'app) è stimato da FC media e numero di serie (RPE ≈).\n" +
            "• NP: potenza normalizzata, la potenza \"equivalente\" che tiene conto dei cambi di ritmo.\n" +
            "• W medi: potenza media, se manca la NP.\n" +
            "• FC: frequenza cardiaca media della seduta.\n" +
            "• Etichetta a destra: la fonte da cui arriva l'attività (Intervals, MyWhoosh, Hevy, Garmin/HC, Manuale).\n" +
            "• HRV ↑ / ↓: oltre il 10% sopra / sotto la tua media.\n" +
            "• Riposo: nessuna attività registrata quel giorno.",
    )

    // ── Registra: attività manuale ──

    val MANUAL_ACTIVITY = HelpText(
        "Nuova attività",
        "Per le attività che non arrivano da nessuna fonte (es. una nuotata senza orologio).\n\n" +
            "• Tipo: decide come si calcola il carico e dove viene conteggiata (aerobica o forza).\n" +
            "• Data: oggi, ieri o un altro giorno.\n\n" +
            "Senza dati di cuore o potenza, il carico si stima da durata e fatica (RPE).",
    )
    val MANUAL_NAME = HelpText("Nome", "Facoltativo. Se lo lasci vuoto si usa il tipo (es. \"Corsa\").")
    val MANUAL_TIME = HelpText(
        "Ora di inizio",
        "Facoltativa, nel formato 18:30. Serve a riconoscere un doppione se la stessa attività arriva anche " +
            "da Intervals, MyWhoosh o Garmin (si sovrappongono nel tempo): in quel caso si tiene quella con più dati. " +
            "Senza ora l'attività inserita a mano non viene mai scartata.",
    )
    val MANUAL_DURATION = HelpText("Durata (min)", "Minuti di attività effettiva, senza le pause lunghe. Obbligatoria.")
    val MANUAL_KM = HelpText("Km", "Distanza percorsa, facoltativa. Puoi usare la virgola (es. 5,4).")
    val RPE = HelpText(
        "Fatica percepita (RPE 1-10)",
        "Quanto è stata dura, secondo te:\n" +
            "• 1-2 molto facile\n• 3-4 facile, potresti parlare a lungo\n• 5-6 moderata\n" +
            "• 7-8 dura, frasi brevi\n• 9-10 massimale\n\n" +
            "Serve a stimare il carico quando mancano FC e potenza: un'ora a 10 vale circa 100.",
    )

    // ── Registra: palestra ──

    val GYM_EXERCISE = HelpText("Esercizio", "Nome dell'esercizio (es. Squat, Panca, Stacco). Resta compilato dopo l'aggiunta, per registrare più blocchi dello stesso.")
    val GYM_SETS = HelpText("Serie", "Numero di serie allenanti, senza contare quelle di riscaldamento.")
    val GYM_REPS = HelpText("Ripetizioni", "Ripetizioni per serie. Se cambiano tra una serie e l'altra, aggiungi un blocco per ogni gruppo.")
    val GYM_KG = HelpText("Kg", "Peso usato, facoltativo (vuoto per esercizi a corpo libero). Puoi usare la virgola (es. 82,5).")
    val GYM_RPE = HelpText(
        "RPE",
        "Fatica percepita della serie, da 1 a 10. In palestra si legge anche come ripetizioni rimaste: " +
            "8 = ne avresti fatte ancora 2, 10 = cedimento. Facoltativo.",
    )

    // ── Oggi: carico totale, peso ──

    val LOAD_CARD = HelpText(
        "Carico totale",
        "Somma il carico di tutti gli sport aerobici (bici da potenza, gli altri da cardio) e della palestra " +
            "(minuti × RPE della seduta: un'ora a RPE 7 ≈ 47, come un'ora tranquilla in bici), giorno per giorno, " +
            "sulle ultime 8 settimane.\n\n" +
            "Da qui si calcolano fatica e forma con lo stesso modello di Intervals e TrainingPeaks, ma includendo la palestra, " +
            "che Intervals non conta. La prontezza usa questi valori."
    )
    val ATL = HelpText(
        "Fatica (ATL)",
        "Media del carico degli ultimi ~7 giorni, pesata verso i giorni più recenti. Sale in fretta dopo sedute dure " +
            "e scende in fretta con il riposo."
    )
    val FITNESS_CARD = HelpText(
        "Stato di forma",
        "Quanto ti stai allenando bene, nell'arco di settimane. È diverso dalla prontezza, che dice se oggi sei riposato.\n\n" +
            "Sport aerobici: lo stato dell'allenamento, con la stessa logica del Training Status di Garmin (tocca ⓘ accanto all'etichetta).\n" +
            "Palestra: un livello 0-100 da costanza e progressi, con l'andamento a 4 settimane."
    )
    val TRAINING_STATUS = HelpText(
        "Stato dell'allenamento",
        "Riproduce la logica del Training Status di Garmin con i dati dell'app (il valore di Garmin non si può leggere).\n\n" +
            "Fattori: VO2max di Garmin (via Intervals; vale l'ultimo valore ricevuto, Garmin lo manda solo quando cambia). " +
            "Il trend su 4 settimane viene da due letture Garmin diverse; se non ci sono, è stimato dalle tue uscite in bici " +
            "regolari con potenza e FC (a parità di watt, FC più bassa = VO2max più alto), mediana delle ultime 4 settimane " +
            "contro le 4 prima. Poi stato HRV (media 7 giorni contro la tua norma, come Garmin: bassa sotto −1,5 DS, " +
            "sbilanciata tra −1,5 e −1 o sopra +1,5), carico acuto (somma 7 giorni; fatica/forma sotto 0,8 basso, fino a 1,3 ottimale, oltre 1,5 " +
            "molto alto) e Load Focus (come si divide il carico aerobico delle ultime 4 settimane: ogni uscita va tutta nella " +
            "zona del suo beneficio principale (dalla FC, come Garmin; lo vedi su ogni attività come \"beneficio\"); range ottimali aerobico basso 20-55%, alto 45-75%, anaerobico 2-30%).\n\n" +
            "Stato, nell'ordine: HRV bassa o sbilanciata → Sbilanciato; carico molto alto → Overreaching; forma calata di un quarto " +
            "con carico basso → Detraining; carico basso → Recupero; carico in calo dopo aver costruito la forma → Picco; " +
            "poi dal VO2max: in aumento → Produttivo, in calo → Improduttivo, stabile → Mantenimento. " +
            "Senza VO2max lo stato è al massimo Mantenimento."
    )
    val FITNESS_STRENGTH = HelpText(
        "Livello palestra",
        "• Costanza (60%): la forma (CTL su 42 giorni) del solo carico di palestra. Una seduta da un'ora a RPE 7 a settimana " +
            "≈ 7 (40 punti), due ≈ 14 (65), tre ≈ 20 (80).\n" +
            "• Progressi (40%): come è cambiato il massimale stimato (1RM, formula di Epley) di ogni esercizio: miglior valore " +
            "delle ultime 4 settimane contro le 4 prima, in media. Contano le serie con peso e al massimo 12 ripetizioni, " +
            "dalla palestra dell'app e da Hevy. Stabile = 60, +5% = 80, −5% = 40. " +
            "Se nessun esercizio è stato fatto in entrambi i periodi, conta solo la costanza."
    )
    val MUSCLE_ATL = HelpText(
        "Fatica muscolare",
        "Come la fatica, ma solo con il carico della palestra e su ~3-4 giorni invece di 7: la fatica dei muscoli " +
            "dopo i pesi si smaltisce più in fretta di quella aerobica, ma non dipende da quanto pedali. " +
            "Una seduta da un'ora a RPE 7 la porta a circa 12; tre giorni di fila verso 27."
    )
    val CTL = HelpText(
        "Forma (CTL)",
        "Media del carico degli ultimi ~42 giorni: rappresenta quanto sei allenato. Cresce lentamente con la costanza; " +
            "se scende per settimane stai perdendo condizione."
    )
    val TSB = HelpText(
        "Freschezza (TSB)",
        "Forma meno fatica.\n\n• Sopra +5: riposato, buono per una gara o un test.\n• Tra −10 e +5: equilibrio normale.\n" +
            "• Tra −25 e −10: stai caricando (va bene per qualche giorno).\n• Sotto −25: accumulo di fatica, valuta un giorno facile."
    )
    val WEIGHT = HelpText(
        "Peso",
        "Ultimo peso registrato e differenza rispetto alla prima misura delle ultime 8 settimane. " +
            "Arriva da Health Connect (es. bilancia Garmin) o, se manca, da Intervals.icu."
    )

    // ── Palestra: schede e progressi ──

    val TEMPLATES = HelpText(
        "Schede",
        "Una scheda è un elenco di esercizi con serie, ripetizioni e peso. Registra la seduta di oggi e salvala con un nome: " +
            "la volta dopo \"Usa oggi\" aggiunge tutti gli esercizi in un tocco (puoi poi eliminare o modificare quelli che cambiano)."
    )
    val PROGRESS = HelpText(
        "Progressi",
        "Per l'esercizio scelto: massimale stimato (1RM) con la formula di Epley, peso × (1 + ripetizioni/30), " +
            "carico massimo usato e numero di sedute. Il volume settimanale è serie × ripetizioni × kg di tutti gli esercizi, " +
            "da lunedì a domenica."
    )

    // ── Impostazioni: notifica, backup, aggiornamenti ──

    val MORNING = HelpText(
        "Notifica del mattino",
        "Ogni giorno all'ora scelta l'app aggiorna i dati e ti manda la prontezza con il consiglio della giornata. " +
            "Widget e riepilogo si aggiornano comunque ogni 3 ore in background.\n\n" +
            "Per leggere Health Connect senza aprire l'app serve il permesso \"Accesso in background\", se il telefono lo prevede; " +
            "senza, in background si usano solo Intervals e MyWhoosh.\n\n" +
            "Se una fonte non risponde l'app riprova per qualche minuto, poi manda la notifica scrivendo quali dati mancano. " +
            "Il widget in quel caso tiene l'ultimo riepilogo più completo della giornata oppure mostra \"dati incompleti\"."
    )
    val BACKUP = HelpText(
        "Backup",
        "Salva su un file JSON gli esercizi di palestra, le attività inserite a mano, le schede e le impostazioni non segrete " +
            "(ID Intervals, email MyWhoosh, obiettivo, profilo atleta con FC di soglia e bisogno di sonno, notifica del mattino). Puoi salvarlo nella memoria del telefono o su Google Drive.\n\n" +
            "Il file non è cifrato: chi lo apre legge questi dati, quindi non condividerlo. Dopo il salvataggio l'app lo rilegge per controllarlo.\n\n" +
            "Il ripristino aggiunge solo ciò che manca, quindi puoi rifarlo senza creare doppioni. " +
            "API key, token e password non sono nel file: dopo un ripristino vanno reinseriti."
    )
    val UPDATES = HelpText(
        "Aggiornamenti",
        "Ogni modifica pubblicata crea una nuova build sulla pagina Releases di GitHub, che si installa sopra la precedente " +
            "senza perdere i dati.\n\n" +
            "Se Android dice \"App non installata\", la versione sul telefono è firmata con la vecchia chiave: salva il backup, " +
            "controlla che sia verificato, disinstalla, installa la nuova e ripristina.\n\n" +
            "Il repo è pubblico: il controllo funziona senza token (un token salvato si usa solo se ancora valido). " +
            "Senza token puoi sempre aprire la pagina download."
    )

    // ── Oggi: zone e fasi del sonno ──

    val ZONES = HelpText(
        "Zone di allenamento",
        "Il tempo passato negli sport aerobici, diviso in tre fasce come il \"focus carico\" di Garmin:\n\n" +
            "• Aerobica bassa (zone 1-2): fondo lento, sotto l'80% della FC max o fino al 75% dell'FTP. Costruisce la base.\n" +
            "• Aerobica alta (zone 3-4): medio e soglia, 80-90% della FC max o 76-105% dell'FTP.\n" +
            "• Anaerobica (zona 5 e oltre): sopra la soglia, oltre il 90% della FC max o il 105% dell'FTP.\n\n" +
            "Fonte: il tempo per zona di Intervals.icu (potenza per la bici, cardio per gli altri sport) o i campioni di FC " +
            "di Health Connect. Se mancano, l'intera attività va nella fascia della sua intensità media, o della fatica " +
            "percepita per quelle inserite a mano.\n\n" +
            "Per un amatore di solito la maggior parte del tempo (circa tre quarti) sta in aerobica bassa; " +
            "troppo tempo in alta può voler dire uscite \"sempre a metà\"."
    )
    val WHOOP = HelpText(
        "Recovery e strain (stile WHOOP)",
        "Gli stessi concetti di WHOOP calcolati con i dati dell'app (le formule di WHOOP non sono pubbliche: " +
            "si riproduce il comportamento, i valori non coincidono con quelli di un WHOOP).\n\n" +
            "• Recovery % (verde 67-99, giallo 34-66, rosso 1-33): soprattutto l'HRV di stanotte rispetto alla tua media " +
            "di 30 giorni, poi la FC a riposo e la prestazione del sonno. Con tutto nella media è intorno al 60%. " +
            "È diversa dalla prontezza stile Garmin, che guarda anche il carico e la media dell'HRV di 7 giorni.\n" +
            "• Strain 0-21: lo sforzo di oggi (sport aerobici e palestra) su scala logaritmica: più sale, più è difficile " +
            "aumentarlo. 1 h di fondo ≈ 11, 2 h ≈ 15, un'uscita lunga e dura 18+. Leggero 0-9, moderato 10-13, alto 14-17, " +
            "massimale 18-21. Conta solo gli allenamenti, non il resto della giornata.\n" +
            "• Strain target (arco bianco sull'anello): quanto sforzo fare oggi. Dipende dalla recovery (verde = da 1 a 1,5 volte " +
            "il tuo carico medio giornaliero, giallo 0,5-1, rosso 0-0,5) e dalla tua forma.\n" +
            "• Bisogno di sonno: il tuo bisogno di base (Profilo atleta) + 4 minuti per ogni punto di strain oltre 10 + metà " +
            "del sonno che ti è mancato nelle ultime 3 notti (al massimo 90 minuti) − i sonnellini di oggi. L'ora per andare a letto usa l'ora " +
            "del risveglio di stamattina e 15 minuti per addormentarsi.\n" +
            "• Prestazione del sonno: ore dormite nella notte diviso bisogno (massimo 100%).\n" +
            "• Sonnellino: sonno che inizia dalle 10 e finisce prima delle 20, lungo meno di 3 ore. Non allunga la notte " +
            "(punteggio del sonno, prontezza), ma riduce per intero il bisogno della notte dopo.\n\n" +
            "Nel grafico: barre blu = strain del giorno, pallini = recovery del mattino."
    )
    val ZONE_TARGETS = HelpText(
        "Obiettivi per zona",
        "Come il Load Focus di Garmin: dice se al tuo allenamento manca una zona, guardando il carico delle " +
            "ultime 4 settimane (finestra mobile, non riparte il lunedì).\n\n" +
            "Contano bici, corsa e gli altri sport aerobici e la palestra, anche quella registrata solo nell'app; non le camminate rilevate in automatico " +
            "(Garmin non le conta). Tutto il carico di ogni attività va nella zona del suo beneficio principale, " +
            "tarato sulla lista \"Carico di esercizio\" di Garmin:\n" +
            "• aerobico alto (Tempo) se la FC media è almeno l'85,5% della FC di soglia (senza soglia, l'80% della massima), " +
            "altrimenti aerobico basso (Base);\n" +
            "• anaerobico se almeno 3 minuti e il 10% del tempo sopra il 105% dell'FTP (senza potenza, dalla FC);\n" +
            "• palestra: Base, anaerobica se la seduta è dura (RPE ≥ 7).\n" +
            "Lo vedi su ogni attività come \"beneficio\".\n\n" +
            "Range di ogni zona = quota ottimale del carico delle 4 settimane: aerobico basso 20-55%, alto 45-75%, " +
            "anaerobico 2-30% (come Garmin, l'aerobico alto è la parte più grande). Nella barra la parte chiara tra le due " +
            "tacche è il range, quella piena il carico fatto. \"Manca ≈ 1 h\" è il tempo indicativo da aggiungere in quella zona per " +
            "arrivare al minimo, contando che così cresce anche il totale; se sostituisci uscite di un'altra zona ne basta meno " +
            "(un'ora vale circa 50 punti in aerobica bassa, 80 in alta, 120 in anaerobica). \"In eccesso\" vale " +
            "per alta e anaerobica."
    )
    val SLEEP_STAGES = HelpText(
        "Fasi del sonno",
        "Il grafico mostra come si sono alternate le fasi durante la notte, come registrate dall'orologio:\n\n" +
            "• Profondo: il sonno più ristoratore per il fisico, soprattutto nella prima parte della notte.\n" +
            "• Leggero: la parte più lunga della notte.\n• REM: legato al recupero mentale, più frequente verso il mattino.\n" +
            "• Sveglio: brevi risvegli, normali se pochi.\n\n" +
            "Le barre sotto mostrano le ore di ogni fase nelle ultime notti. Le ore dormite non contano i momenti da sveglio. " +
            "Se l'orologio non registra le fasi, il sonno compare come \"non classificato\"."
    )
}
