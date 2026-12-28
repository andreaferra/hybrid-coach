package it.andreaferra.hybridcoach.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.andreaferra.hybridcoach.summary.BandTarget
import it.andreaferra.hybridcoach.summary.IntensitySplit
import it.andreaferra.hybridcoach.summary.Summary
import it.andreaferra.hybridcoach.summary.ZoneBand
import it.andreaferra.hybridcoach.summary.ZoneTargets
import it.andreaferra.hybridcoach.summary.formatDuration
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

// Colori delle tre fasce, uguali in tutti i grafici
val ZoneLow = Color(0xFF4DD0E1)
val ZoneHigh = Color(0xFFF5B041)
val ZoneAnaerobic = Color(0xFFE056A0)
private val TargetOk = Color(0xFF7CD992)

fun ZoneBand.color() = when (this) {
    ZoneBand.LOW -> ZoneLow
    ZoneBand.HIGH -> ZoneHigh
    ZoneBand.ANAEROBIC -> ZoneAnaerobic
}

/** Stato di una fascia rispetto all'obiettivo della settimana: testo breve e colore. */
private fun BandTarget.status(): Pair<String, Color> = when {
    over && band != ZoneBand.LOW -> "Oltre" to HcColors.Warning
    missingSec < 5 * 60 -> "Raggiunto ✓" to TargetOk
    else -> "Manca ${formatDuration(missingSec)}" to HcColors.Muted
}

/**
 * Obiettivi della settimana per fascia: per ognuna il tempo fatto da lunedì contro il range consigliato
 * (barra con la zona obiettivo evidenziata) e l'equilibrio delle ultime 4 settimane.
 */
@Composable
fun ZoneTargetsCard(t: ZoneTargets) {
    val reached = t.bands.count { it.missingSec < 5 * 60 && !(it.over && it.band != ZoneBand.LOW) }
    HcCard(title = "Obiettivi per zona", icon = Icons.Outlined.Flag, help = Help.ZONE_TARGETS) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "$reached su 3 zone a obiettivo",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    color = if (reached == 3) TargetOk else HcColors.Text,
                )
                Text(
                    "Questa settimana · " + if (t.daysLeft == 1) "ultimo giorno" else "restano ${t.daysLeft} giorni",
                    style = MaterialTheme.typography.labelMedium, color = HcColors.Muted,
                )
            }
            ReachedDots(t.bands)
        }
        t.bands.forEach { b -> BandRow(b) }
        Text(
            t.message,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.fillMaxWidth().background(HcColors.Tile, RoundedCornerShape(12.dp)).padding(12.dp),
        )
        Text(
            "Carico aerobico: ${t.weekLoad} di ${t.weekLoadMin}-${t.weekLoadMax} consigliati (forma aerobica ${t.ctl})",
            style = MaterialTheme.typography.labelSmall, color = HcColors.Muted,
        )
    }
}

/** Tre pallini: pieni per le zone a obiettivo. */
@Composable
private fun ReachedDots(bands: List<BandTarget>) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        bands.forEach { b ->
            val ok = b.status().second == TargetOk
            Box(Modifier.size(14.dp).background(if (ok) b.band.color() else b.band.color().copy(alpha = 0.22f), CircleShape))
        }
    }
}

@Composable
private fun BandRow(b: BandTarget) {
    val (statusText, statusColor) = b.status()
    val color = b.band.color()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(color, CircleShape))
            Text("  ${b.band.label}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(statusText, style = MaterialTheme.typography.labelLarge, color = statusColor, fontWeight = FontWeight.SemiBold)
        }
        RangeBar(b.weekSec, b.weekMinSec, b.weekMaxSec, color)
        Row {
            Text(
                "${formatDuration(b.weekSec)} di ${formatDuration(b.weekMinSec)}–${formatDuration(b.weekMaxSec)}",
                style = MaterialTheme.typography.labelSmall, color = HcColors.Muted, modifier = Modifier.weight(1f),
            )
            val inRange = b.share4w in b.shareRange
            Text(
                "4 sett. ${(b.share4w * 100).roundToInt()}% (ok ${(b.shareRange.start * 100).roundToInt()}-${(b.shareRange.end * 100).roundToInt()}%)",
                style = MaterialTheme.typography.labelSmall,
                color = if (inRange) HcColors.Muted else HcColors.Warning,
            )
        }
    }
}

/**
 * Barra orizzontale con la zona obiettivo (da [min] a [max]) evidenziata e il valore fatto pieno.
 * La scala arriva poco oltre il massimo (o oltre il fatto, se lo supera).
 */
@Composable
fun RangeBar(value: Int, min: Int, max: Int, color: Color) {
    val scale = maxOf(max, value) * 1.1f
    Canvas(Modifier.fillMaxWidth().height(14.dp)) {
        val r = CornerRadius(size.height / 2)
        fun x(v: Int) = size.width * (v / scale).coerceIn(0f, 1f)
        drawRoundRect(HcColors.Tile, Offset.Zero, size, r)
        // zona obiettivo
        drawRoundRect(color.copy(alpha = 0.22f), Offset(x(min), 0f), Size(x(max) - x(min), size.height), r)
        // fatto
        if (value > 0) drawRoundRect(color, Offset.Zero, Size(x(value).coerceAtLeast(size.height), size.height), r)
        // tacche di inizio e fine obiettivo
        listOf(min, max).forEach { v ->
            drawLine(HcColors.Text.copy(alpha = 0.7f), Offset(x(v), -2f), Offset(x(v), size.height + 2f), strokeWidth = 2.dp.toPx())
        }
    }
}

/** Tempo negli sport aerobici diviso in aerobica bassa, aerobica alta e anaerobica (ultime 4 settimane). */
@Composable
fun ZonesCard(summary: Summary) {
    val total = summary.zoneWeeks.fold(IntensitySplit()) { acc, w -> acc + w.split }
    val sum = total.totalSec.coerceAtLeast(1)
    val parts = listOf(
        Triple("Aerobica bassa", total.lowSec, ZoneLow),
        Triple("Aerobica alta", total.highSec, ZoneHigh),
        Triple("Anaerobica", total.anaerobicSec, ZoneAnaerobic),
    )
    HcCard(title = "Zone di allenamento", icon = Icons.Outlined.Speed, help = Help.ZONES) {
        Text("Ultime 4 settimane, solo sport aerobici", style = MaterialTheme.typography.labelMedium, color = HcColors.Muted)
        SegmentBar(parts.map { it.second.toFloat() to it.third })
        parts.forEach { (name, sec, color) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(color, CircleShape))
                Text("  $name", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text(formatHm(sec), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text("  ${sec * 100 / sum}%", style = MaterialTheme.typography.bodyMedium, color = HcColors.Muted)
            }
        }
        val weekLabel = DateTimeFormatter.ofPattern("d/M")
        StackedBarChart(
            summary.zoneWeeks.map { w -> w.weekStart.format(weekLabel) to listOf(w.split.lowSec / 3600.0, w.split.highSec / 3600.0, w.split.anaerobicSec / 3600.0) },
            listOf(ZoneLow, ZoneHigh, ZoneAnaerobic),
            unit = "h",
        )
        if (total.estimated) {
            Text(
                "Alcune attività non hanno il dettaglio per zona: sono stimate dall'intensità media o dalla fatica percepita.",
                style = MaterialTheme.typography.labelSmall, color = HcColors.Muted,
            )
        }
    }
}

/** Una barra divisa in segmenti proporzionali (con un piccolo stacco tra l'uno e l'altro). */
@Composable
fun SegmentBar(parts: List<Pair<Float, Color>>) {
    val total = parts.sumOf { it.first.toDouble() }.toFloat()
    if (total <= 0f) return
    Canvas(Modifier.fillMaxWidth().height(16.dp)) {
        val gap = 3.dp.toPx()
        val visible = parts.filter { it.first > 0f }
        val usable = size.width - gap * (visible.size - 1)
        var x = 0f
        visible.forEach { (v, color) ->
            val w = usable * v / total
            drawRoundRect(color, Offset(x, 0f), Size(w, size.height), CornerRadius(4.dp.toPx()))
            x += w + gap
        }
    }
}
