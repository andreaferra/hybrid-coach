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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.andreaferra.hybridcoach.summary.CoachConfig
import it.andreaferra.hybridcoach.summary.RecoveryColor
import it.andreaferra.hybridcoach.summary.SleepNeed
import it.andreaferra.hybridcoach.summary.WhoopPoint
import it.andreaferra.hybridcoach.summary.WhoopSummary
import it.andreaferra.hybridcoach.summary.formatDuration
import it.andreaferra.hybridcoach.summary.recoveryColor
import it.andreaferra.hybridcoach.summary.strainBand
import java.util.Locale

private val StrainBlue = Color(0xFF3D8BFF)
private val RecGreen = Color(0xFF16EC06)
private val RecYellow = Color(0xFFFFDE00)
private val RecRed = Color(0xFFFF0026)

private fun RecoveryColor.ui() = when (this) {
    RecoveryColor.GREEN -> RecGreen
    RecoveryColor.YELLOW -> RecYellow
    RecoveryColor.RED -> RecRed
}

private fun oneDecimal(v: Double) = "%.1f".format(Locale.ITALIAN, v)
private fun clock(min: Int) = "%d:%02d".format(min / 60, min % 60)

/** Riquadro stile WHOOP: recovery %, strain con il target di oggi, sonno di stanotte e storico 14 giorni. */
@Composable
fun WhoopCard(w: WhoopSummary) {
    val t = w.today
    HcCard(title = "Recovery e strain", icon = Icons.Outlined.Bolt, help = Help.WHOOP) {
        Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
            val rec = t.recovery
            Ring(
                fraction = (rec?.pct ?: 0) / 100f,
                color = rec?.color?.ui() ?: HcColors.Border,
                value = rec?.let { "${it.pct}%" } ?: "–",
                label = "Recovery",
                sub = rec?.color?.label ?: "serve l'HRV",
            )
            Ring(
                fraction = (t.strain / CoachConfig.Whoop.STRAIN_MAX).toFloat(),
                color = StrainBlue,
                value = oneDecimal(t.strain),
                label = "Strain",
                sub = strainBand(t.strain).label,
                targetFrom = t.targetMin?.let { (it / CoachConfig.Whoop.STRAIN_MAX).toFloat() },
                targetTo = t.targetMax?.let { (it / CoachConfig.Whoop.STRAIN_MAX).toFloat() },
            )
        }
        // Strain target
        if (t.targetMin != null && t.targetMax != null) {
            val advice = when {
                t.strain > t.targetMax -> "Sei oltre il target: per oggi basta così."
                (t.minutesToTarget ?: 0) <= 0 -> "Target raggiunto."
                else -> "Per entrarci: ≈ ${formatDuration(t.minutesToTarget!! * 60)} di fondo (o meno, più intenso)."
            }
            InfoBox("Strain target oggi ${oneDecimal(t.targetMin)}–${oneDecimal(t.targetMax)}. $advice")
        }
        // Sonno
        val need = t.sleepNeedTonight
        Text("Sonno", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(
            "Stanotte ti servono ${formatDuration(need.totalMin * 60)}" + needDetail(need) +
                (t.bedtimeMin?.let { b -> ". A letto entro le ${clock(b)} per svegliarti alle ${clock(t.wakeMin!!)}" } ?: "") + ".",
            style = MaterialTheme.typography.bodySmall,
        )
        val perf = t.recovery?.sleepPerformance
        if (t.lastNightSleptH != null && t.lastNightNeed != null) {
            Text(
                "La notte scorsa: ${formatDuration((t.lastNightSleptH * 3600).toInt())} su ${formatDuration(t.lastNightNeed.totalMin * 60)} " +
                    "necessarie" + (perf?.let { " · prestazione ${(it * 100).toInt()}%" } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = HcColors.Muted,
            )
        }
        Text("Ultimi ${w.history.size} giorni", style = MaterialTheme.typography.labelMedium, color = HcColors.Muted)
        StrainRecoveryChart(w.history)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LegendDot("strain", StrainBlue); LegendDot("recovery", RecGreen)
        }
    }
}

private fun needDetail(n: SleepNeed): String {
    val extra = listOfNotNull(
        n.strainMin.takeIf { it > 0 }?.let { "sforzo +$it min" },
        n.debtMin.takeIf { it > 0 }?.let { "debito +$it min" },
        n.napMin.takeIf { it > 0 }?.let { "sonnellino −$it min" },
    )
    return if (extra.isEmpty()) "" else " (base ${formatDuration(n.baseMin * 60)}, ${extra.joinToString(", ")})"
}

@Composable
private fun InfoBox(text: String) {
    Text(
        text, style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.fillMaxWidth().background(HcColors.Tile, RoundedCornerShape(12.dp)).padding(12.dp),
    )
}

/**
 * Anello con il valore al centro; [targetFrom]/[targetTo] (0-1) disegnano un arco sottile esterno con il range consigliato.
 */
@Composable
private fun Ring(
    fraction: Float, color: Color, value: String, label: String, sub: String,
    targetFrom: Float? = null, targetTo: Float? = null, size: Dp = 116.dp,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size)) {
            Canvas(Modifier.size(size)) {
                val stroke = 10.dp.toPx()
                val inset = 8.dp.toPx()
                val arcSize = Size(this.size.width - 2 * inset, this.size.height - 2 * inset)
                val topLeft = Offset(inset, inset)
                // Gli anelli partono in basso a sinistra e girano per 270°, come un quadrante
                val start = 135f
                val sweep = 270f
                drawArc(HcColors.Tile, start, sweep, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                if (fraction > 0f) {
                    drawArc(color, start, sweep * fraction.coerceIn(0f, 1f), false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                }
                if (targetFrom != null && targetTo != null) {
                    val outer = 2.dp.toPx()
                    drawArc(
                        HcColors.Text.copy(alpha = 0.8f), start + sweep * targetFrom, (sweep * (targetTo - targetFrom)).coerceAtLeast(2f), false,
                        Offset(outer, outer), Size(this.size.width - 2 * outer, this.size.height - 2 * outer),
                        style = Stroke(3.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(sub, style = MaterialTheme.typography.labelSmall, color = HcColors.Muted)
            }
        }
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

/** Storico: barre di strain (scala 0-21) e pallini di recovery (0-100%) colorati verde/giallo/rosso. */
@Composable
private fun StrainRecoveryChart(points: List<WhoopPoint>, height: Dp = 120.dp) {
    if (points.isEmpty()) return
    val measurer = rememberTextMeasurer()
    val label = TextStyle(fontSize = 9.sp, color = HcColors.Muted)
    Canvas(Modifier.fillMaxWidth().height(height)) {
        val bottom = 14.dp.toPx()
        val h = size.height - bottom
        val slot = size.width / points.size
        val barW = (slot * 0.5f).coerceAtMost(16.dp.toPx())
        points.forEachIndexed { i, p ->
            val cx = i * slot + slot / 2
            val bh = (h * p.strain / CoachConfig.Whoop.STRAIN_MAX).toFloat()
            drawRoundRect(HcColors.Tile, Offset(cx - barW / 2, 0f), Size(barW, h), CornerRadius(4.dp.toPx()))
            if (bh > 0) drawRoundRect(StrainBlue, Offset(cx - barW / 2, h - bh), Size(barW, bh), CornerRadius(4.dp.toPx()))
            p.recoveryPct?.let { r ->
                val y = h * (1 - r / 100f)
                drawCircle(HcColors.Card, 5.dp.toPx(), Offset(cx, y))
                drawCircle(recoveryColor(r).ui(), 3.5.dp.toPx(), Offset(cx, y))
            }
            if (i % 2 == points.size % 2 || i == points.lastIndex) {
                val m = measurer.measure("${p.date.dayOfMonth}", label)
                drawText(m, topLeft = Offset(cx - m.size.width / 2, h + 1.dp.toPx()))
            }
        }
    }
}
