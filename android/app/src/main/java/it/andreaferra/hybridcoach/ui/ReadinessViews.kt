package it.andreaferra.hybridcoach.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.andreaferra.hybridcoach.summary.READINESS_BANDS
import it.andreaferra.hybridcoach.summary.Readiness
import it.andreaferra.hybridcoach.summary.ReadinessPoint
import it.andreaferra.hybridcoach.summary.readinessBand
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** Colori delle fasce, come nella scala Garmin (rosso, arancione, verde, blu, viola). */
fun readinessColor(score: Int): Color = when (readinessBand(score).level) {
    "Ottima" -> Color(0xFF8E44AD)
    "Alta" -> Color(0xFF2E86DE)
    "Moderata" -> Color(0xFF27AE60)
    "Bassa" -> Color(0xFFE67E22)
    else -> Color(0xFFC0392B)
}

@Composable
fun ReadinessCard(r: Readiness, history: List<ReadinessPoint>, deviceReadiness: Int? = null) {
    var showInfo by remember { mutableStateOf(false) }
    val band = readinessBand(r.score)

    HcCard(
        title = "Prontezza di oggi",
        icon = Icons.Outlined.Bolt,
        trailing = {
            IconButton(onClick = { showInfo = true }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Outlined.Info, contentDescription = "Come si calcola", tint = HcColors.Muted)
            }
        },
    ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ReadinessGauge(r.score)
                Spacer(Modifier.width(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(r.level, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = readinessColor(r.score))
                    Text(band.advice, style = MaterialTheme.typography.bodyMedium, color = HcColors.Text)
                }
            }

            // Una riga per componente: barra colorata + punteggio + dato da cui nasce
            r.components.forEach { c ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(c.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text("${c.score}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                    }
                    LinearProgressIndicator(
                        progress = { c.score / 100f },
                        color = readinessColor(c.score),
                        trackColor = HcColors.Tile,
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                        strokeCap = StrokeCap.Round,
                        gapSize = 0.dp,
                        drawStopIndicator = {},
                    )
                    Text(c.detail, style = MaterialTheme.typography.bodySmall, color = HcColors.Muted)
                }
            }

            // Regole applicate e incoerenze (blocco, carico in disaccordo con HRV/FC): in arancione, come gli avvisi
            r.notes.forEach { n -> Text("⚠ $n", style = MaterialTheme.typography.bodySmall, color = HcColors.Warning) }
            // Per confronto: la prontezza dell'orologio, se Intervals la riceve nel benessere
            deviceReadiness?.let { Text("Garmin Training Readiness (da Intervals): $it", style = MaterialTheme.typography.bodySmall, color = HcColors.Muted) }

            if (history.count { it.score != null } >= 2) {
                Text("Ultimi ${history.size} giorni", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                ReadinessChart(history)
            }
            BandsLegend()
    }

    if (showInfo) ReadinessInfoDialog(r, onDismiss = { showInfo = false })
}

/** Anello colorato con il punteggio al centro (si riempie in proporzione al punteggio). */
@Composable
private fun ReadinessGauge(score: Int) {
    val color = readinessColor(score)
    Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 10.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            // Arco di 270° aperto in basso, come un contachilometri
            drawArc(HcColors.Tile, startAngle = 135f, sweepAngle = 270f, useCenter = false,
                topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            drawArc(color, startAngle = 135f, sweepAngle = 270f * score / 100f, useCenter = false,
                topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$score", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = HcColors.Text)
            Text("/ 100", style = MaterialTheme.typography.labelSmall, color = HcColors.Muted)
        }
    }
}

/** Spiegazione completa del punteggio: componenti con peso e regola, e significato delle fasce. */
@Composable
private fun ReadinessInfoDialog(r: Readiness, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HcColors.Card,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Chiudi") } },
        title = { Text("Come si calcola") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Ogni componente vale da 0 a 100. Il punteggio è la loro media pesata: se un dato manca, il suo peso passa agli altri.")
                listOf(
                    "Sonno stanotte (20%)" to "Se Intervals riceve il punteggio del sonno di Garmin si usa quello. Altrimenti: durata rispetto al tuo bisogno (Profilo atleta, 7,5 h di default) 50%, sonno profondo 20% " +
                        "(sotto i 40' il punteggio non supera 70), REM 15%, efficienza 15%. Fasi o REM mancanti non contano come zero: si usa solo ciò che c'è.",
                    "Sonno 3 notti (10%)" to "Media dei punteggi delle ultime 3 notti: misura il debito di sonno.",
                    "HRV (20%)" to "Media degli ultimi 7 giorni di ln(rMSSD) confrontata con la tua baseline di 60 giorni, in deviazioni standard (DS). " +
                        "Alla baseline 75; −1 DS = 40; −2 DS = 10; +1 DS = 95.",
                    "FC a riposo (10%)" to "Come l'HRV ma al contrario: una FC media dei 7 giorni sopra la baseline abbassa il punteggio.",
                    "Trend (10%)" to "HRV e FC degli ultimi 7 giorni contro i 28 precedenti: un calo progressivo dell'HRV (o una FC che sale) pesa anche se oggi il valore è nella norma.",
                    "Carico (15%)" to "Fatica (~7 giorni) divisa per forma (~42) del carico totale. Fino a 0,8 = fresco (100); 1,0 = 80; 1,3 = 40; oltre 1,5 = 10. " +
                        "Se il carico dice \"fresco\" ma HRV/FC dicono il contrario, il componente si abbassa e compare un avviso.",
                    "Forza (15%)" to "Giorni di palestra consecutivi fino a ieri (1 = −15, 2 = −30, 3 o più = −50) e carico delle ultime sedute " +
                        "(un'ora a RPE 7 ieri = −30, l'altro ieri vale la metà).",
                ).forEach { (title, body) ->
                    val comp = r.components.firstOrNull { title.startsWith(it.name) }
                    Column {
                        Text(title + (comp?.let { " → oggi ${it.score}" } ?: " → nessun dato oggi"), fontWeight = FontWeight.Bold)
                        Text(body, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text(
                    "Fattori limitanti: se sonno di stanotte, HRV o FC a riposo sono sotto 55, la prontezza non supera il " +
                        "peggiore + 20 (−15 per ogni altro fattore basso): come in Garmin, un fattore rosso non si compensa con gli altri.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "Regola di blocco: se l'HRV è sotto la tua norma di oltre 1 DS e la FC a riposo sopra di oltre 1 DS, " +
                        "la prontezza non supera 55, qualunque sia il carico.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text("Fasce", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
                BandsLegend()
                Text(
                    "È una stima calcolata dall'app, non il Training Readiness di Garmin (che non si può leggere). Non è un parere medico.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
    )
}

/** Legenda dei macro stati, dal più alto al più basso. */
@Composable
private fun BandsLegend() {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        READINESS_BANDS.reversed().forEach { b ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(readinessColor(b.min), CircleShape))
                Text(
                    "  ${b.level} ${b.min}–${b.max}: ${b.advice}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

private val shortDate = DateTimeFormatter.ofPattern("EEE d", Locale.ITALIAN)

/**
 * Grafico del punteggio: fasce colorate sullo sfondo, linea e punti per ogni giorno.
 * Toccando il grafico si vede il valore del giorno più vicino.
 */
@Composable
private fun ReadinessChart(points: List<ReadinessPoint>) {
    var selected by remember { mutableStateOf<Int?>(points.indexOfLast { it.score != null }.takeIf { it >= 0 }) }
    val textMeasurer = rememberTextMeasurer()
    val lineColor = HcColors.Text
    val labelStyle = TextStyle(fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

    selected?.let { i ->
        val p = points[i]
        Text(
            p.date.format(shortDate).replaceFirstChar { it.uppercase() } + ": " +
                (p.score?.let { "$it · ${readinessBand(it).level}" } ?: "nessun dato"),
            style = MaterialTheme.typography.bodyMedium,
            color = p.score?.let { readinessColor(it) } ?: MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold,
        )
    }

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(170.dp)
            .pointerInput(points) {
                detectTapGestures { tap ->
                    val left = 28.dp.toPx()
                    val step = (size.width - left) / (points.size - 1).coerceAtLeast(1)
                    selected = points.indices.minByOrNull { abs(left + it * step - tap.x) }
                }
            }
    ) {
        val left = 28.dp.toPx() // spazio per le etichette 0/25/50/75/100
        val bottomPad = 16.dp.toPx() // spazio per le date
        val chartW = size.width - left
        val chartH = size.height - bottomPad
        fun y(score: Int) = chartH * (1 - score / 100f)
        val step = chartW / (points.size - 1).coerceAtLeast(1)

        // Fasce di sfondo
        READINESS_BANDS.forEach { b ->
            val top = y(if (b.max == 100) 100 else b.max + 1)
            drawRect(
                color = readinessColor(b.min).copy(alpha = 0.15f),
                topLeft = Offset(left, top),
                size = Size(chartW, y(b.min) - top),
            )
        }
        // Etichette delle soglie
        listOf(0, 25, 50, 75, 100).forEach { v ->
            val m = textMeasurer.measure("$v", labelStyle)
            drawText(m, topLeft = Offset(left - m.size.width - 4.dp.toPx(), (y(v) - m.size.height / 2).coerceIn(0f, chartH - m.size.height)))
        }
        // Linea che unisce i giorni con dati
        val path = Path()
        var started = false
        points.forEachIndexed { i, p ->
            val s = p.score ?: return@forEachIndexed
            val pt = Offset(left + i * step, y(s))
            if (!started) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
            started = true
        }
        drawPath(path, lineColor.copy(alpha = 0.6f), style = Stroke(width = 2.dp.toPx()))
        // Punti colorati per fascia; il giorno selezionato più grande con una guida verticale
        points.forEachIndexed { i, p ->
            val s = p.score ?: return@forEachIndexed
            val c = Offset(left + i * step, y(s))
            if (i == selected) {
                drawLine(lineColor.copy(alpha = 0.3f), Offset(c.x, 0f), Offset(c.x, chartH), strokeWidth = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
                drawCircle(readinessColor(s), radius = 6.dp.toPx(), center = c)
            } else {
                drawCircle(readinessColor(s), radius = 3.5.dp.toPx(), center = c)
            }
        }
        // Date: prima, metà e ultima
        listOf(0, points.size / 2, points.size - 1).distinct().forEach { i ->
            val label = if (i == points.size - 1) "oggi" else points[i].date.format(shortDate)
            val m = textMeasurer.measure(label, labelStyle)
            val x = (left + i * step - m.size.width / 2).coerceIn(left, size.width - m.size.width)
            drawText(m, topLeft = Offset(x, chartH + 2.dp.toPx()))
        }
    }
}
