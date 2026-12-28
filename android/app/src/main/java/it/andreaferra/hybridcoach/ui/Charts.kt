package it.andreaferra.hybridcoach.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Una linea del grafico: punti (data, valore). */
data class ChartSeries(val label: String, val color: Color, val points: List<Pair<LocalDate, Double>>)

private val axisDate = DateTimeFormatter.ofPattern("d MMM", Locale.ITALIAN)

/**
 * Grafico a linee (una o più serie sulle stesse date): griglia tratteggiata con i valori a sinistra,
 * prima/ultima data sotto, area sfumata sotto la prima serie. Un tocco mostra la data e i valori del punto più vicino.
 * Usato per carico, peso e progressi in palestra.
 */
@Composable
fun LineChart(series: List<ChartSeries>, modifier: Modifier = Modifier, height: Dp = 140.dp, decimals: Int = 0) {
    val all = series.flatMap { it.points }
    if (all.size < 2) return
    val dates = all.map { it.first }.distinct().sorted()
    val minV = all.minOf { it.second }
    val maxV = all.maxOf { it.second }
    val pad = ((maxV - minV) * 0.1).coerceAtLeast(if (decimals > 0) 0.5 else 1.0)
    val lo = minV - pad
    val hi = maxV + pad
    val measurer = rememberTextMeasurer()
    val label = TextStyle(fontSize = 10.sp, color = HcColors.Muted)
    val tipStyle = TextStyle(fontSize = 11.sp, color = HcColors.Text)
    fun fmt(v: Double) = if (decimals == 0) "${v.roundToInt()}" else "%.${decimals}f".format(Locale.ITALIAN, v)
    var selected by remember(series) { mutableStateOf<Int?>(null) }
    val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))

    Canvas(
        modifier.fillMaxWidth().height(height).pointerInput(dates) {
            detectTapGestures { pos ->
                val left = 34.dp.toPx()
                val w = size.width - left
                val i = if (dates.size == 1) 0 else (((pos.x - left) / w) * (dates.size - 1)).roundToInt().coerceIn(0, dates.size - 1)
                selected = if (selected == i) null else i
            }
        },
    ) {
        val left = 34.dp.toPx()
        val bottom = 16.dp.toPx()
        val w = size.width - left
        val h = size.height - bottom
        fun x(d: LocalDate) = left + if (dates.size == 1) w / 2 else w * dates.indexOf(d) / (dates.size - 1).toFloat()
        fun y(v: Double) = (h * (1 - (v - lo) / (hi - lo))).toFloat()

        // Griglia tratteggiata: tre linee orizzontali con il valore
        listOf(lo + pad, (lo + hi) / 2, hi - pad).forEach { v ->
            drawLine(HcColors.Border, Offset(left, y(v)), Offset(size.width, y(v)), strokeWidth = 1.dp.toPx(), pathEffect = dash)
            val m = measurer.measure(fmt(v), label)
            drawText(m, topLeft = Offset(left - m.size.width - 4.dp.toPx(), (y(v) - m.size.height / 2).coerceIn(0f, h - m.size.height)))
        }
        series.forEachIndexed { si, s ->
            val pts = s.points.sortedBy { it.first }
            if (pts.isEmpty()) return@forEachIndexed
            val path = Path()
            pts.forEachIndexed { i, (d, v) -> if (i == 0) path.moveTo(x(d), y(v)) else path.lineTo(x(d), y(v)) }
            // Area sfumata sotto la prima serie
            if (si == 0) {
                val area = Path().apply {
                    addPath(path)
                    lineTo(x(pts.last().first), h)
                    lineTo(x(pts.first().first), h)
                    close()
                }
                drawPath(area, Brush.verticalGradient(listOf(s.color.copy(alpha = 0.28f), Color.Transparent), startY = 0f, endY = h))
            }
            drawPath(path, s.color, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            val (d, v) = pts.last()
            drawCircle(HcColors.Card, 5.dp.toPx(), Offset(x(d), y(v)))
            drawCircle(s.color, 3.5.dp.toPx(), Offset(x(d), y(v)))
        }
        listOf(dates.first(), dates.last()).distinct().forEach { d ->
            val m = measurer.measure(d.format(axisDate), label)
            drawText(m, topLeft = Offset((x(d) - m.size.width / 2).coerceIn(left, size.width - m.size.width), h + 2.dp.toPx()))
        }
        // Punto toccato: linea verticale, pallini e riquadro con data e valori
        selected?.let { i ->
            val d = dates[i]
            drawLine(HcColors.Muted, Offset(x(d), 0f), Offset(x(d), h), strokeWidth = 1.dp.toPx())
            val values = series.mapNotNull { s -> s.points.firstOrNull { it.first == d }?.let { s to it.second } }
            values.forEach { (s, v) -> drawCircle(s.color, 4.dp.toPx(), Offset(x(d), y(v))) }
            val text = d.format(axisDate) + "  " + values.joinToString("  ") { (s, v) -> (if (series.size > 1) "${s.label} " else "") + fmt(v) }
            val m = measurer.measure(text, tipStyle)
            val padPx = 6.dp.toPx()
            val bx = (x(d) - m.size.width / 2 - padPx).coerceIn(left, size.width - m.size.width - 2 * padPx)
            drawRoundRect(HcColors.Tile, Offset(bx, 0f), Size(m.size.width + 2 * padPx, m.size.height + padPx), CornerRadius(6.dp.toPx()))
            drawText(m, topLeft = Offset(bx + padPx, padPx / 2))
        }
    }
    if (series.size > 1) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { series.forEach { LegendDot(it.label, it.color) } }
    }
}

/** Grafico a barre: una barra per etichetta (es. volume per settimana), con il valore sopra e sfumatura. */
@Composable
fun BarChart(bars: List<Pair<String, Double>>, color: Color, modifier: Modifier = Modifier, height: Dp = 120.dp) {
    if (bars.isEmpty()) return
    val maxV = bars.maxOf { it.second }.coerceAtLeast(1.0)
    val measurer = rememberTextMeasurer()
    val label = TextStyle(fontSize = 9.sp, color = HcColors.Muted)
    val valueStyle = TextStyle(fontSize = 9.sp, color = HcColors.Text)
    Canvas(modifier.fillMaxWidth().height(height)) {
        val bottom = 14.dp.toPx()
        val top = 12.dp.toPx()
        val h = size.height - bottom - top
        val slot = size.width / bars.size
        val barW = (slot * 0.55f).coerceAtMost(36.dp.toPx())
        bars.forEachIndexed { i, (name, v) ->
            val bh = (h * (v / maxV)).toFloat()
            val x = i * slot + (slot - barW) / 2
            if (bh > 0) {
                drawRoundRect(
                    Brush.verticalGradient(listOf(color, color.copy(alpha = 0.55f)), startY = top + h - bh, endY = top + h),
                    Offset(x, top + h - bh), Size(barW, bh), CornerRadius(6.dp.toPx()),
                )
                val vm = measurer.measure(compact(v), valueStyle)
                drawText(vm, topLeft = Offset(i * slot + (slot - vm.size.width) / 2, top + h - bh - vm.size.height))
            }
            drawLine(HcColors.Border, Offset(x, top + h), Offset(x + barW, top + h), strokeWidth = 1.dp.toPx())
            val m = measurer.measure(name, label)
            drawText(m, topLeft = Offset(i * slot + (slot - m.size.width) / 2, top + h + 1.dp.toPx()))
        }
    }
}

/** Numero corto per le etichette sopra le barre: 1234 → "1,2k", 3,5 → "3,5". */
private fun compact(v: Double): String = when {
    v >= 1000 -> "%.1fk".format(Locale.ITALIAN, v / 1000)
    v >= 10 -> "${v.roundToInt()}"
    else -> "%.1f".format(Locale.ITALIAN, v)
}

@Composable
fun LegendDot(text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Text("  $text", style = MaterialTheme.typography.labelSmall, color = HcColors.Muted)
    }
}

/**
 * Barre impilate: per ogni etichetta, valori nell'ordine dei colori (dal basso verso l'alto), con un piccolo stacco
 * tra i segmenti, angoli arrotondati e il totale sopra la barra ([unit] accanto al numero).
 */
@Composable
fun StackedBarChart(bars: List<Pair<String, List<Double>>>, colors: List<Color>, modifier: Modifier = Modifier, height: Dp = 130.dp, unit: String = "") {
    if (bars.isEmpty()) return
    val maxV = bars.maxOf { it.second.sum() }.coerceAtLeast(0.1)
    val measurer = rememberTextMeasurer()
    val label = TextStyle(fontSize = 9.sp, color = HcColors.Muted)
    val valueStyle = TextStyle(fontSize = 9.sp, color = HcColors.Text)
    Canvas(modifier.fillMaxWidth().height(height)) {
        val bottom = 14.dp.toPx()
        val top = 12.dp.toPx()
        val h = size.height - bottom - top
        val slot = size.width / bars.size
        val barW = (slot * 0.55f).coerceAtMost(40.dp.toPx())
        val gap = 2.dp.toPx()
        val r = CornerRadius(4.dp.toPx())
        bars.forEachIndexed { i, (name, values) ->
            val x = i * slot + (slot - barW) / 2
            var y = top + h
            values.forEachIndexed { j, v ->
                val bh = (h * (v / maxV)).toFloat()
                if (bh > gap) {
                    drawRoundRect(colors[j % colors.size], Offset(x, y - bh), Size(barW, bh - gap), r)
                    y -= bh
                }
            }
            val total = values.sum()
            if (total > 0) {
                val vm = measurer.measure(compact(total) + unit, valueStyle)
                drawText(vm, topLeft = Offset(i * slot + (slot - vm.size.width) / 2, y - vm.size.height - 1.dp.toPx()))
            }
            drawLine(HcColors.Border, Offset(x, top + h), Offset(x + barW, top + h), strokeWidth = 1.dp.toPx())
            val m = measurer.measure(name, label)
            drawText(m, topLeft = Offset(i * slot + (slot - m.size.width) / 2, top + h + 1.dp.toPx()))
        }
    }
}

/**
 * Ipnogramma: le fasi del sonno nel tempo, una riga per livello (sveglio in alto, profondo in basso),
 * come nell'app Garmin. [levels]: per ogni fase (tipo) la riga (0 = in alto) e il colore.
 */
@Composable
fun Hypnogram(
    startMs: Long,
    endMs: Long,
    stages: List<Triple<Long, Long, Int>>,
    levels: Map<Int, Pair<Int, Color>>,
    rowLabels: List<String>,
    modifier: Modifier = Modifier,
    height: Dp = 130.dp,
) {
    if (endMs <= startMs || stages.isEmpty()) return
    val measurer = rememberTextMeasurer()
    val label = TextStyle(fontSize = 9.sp, color = HcColors.Muted)
    val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
    Canvas(modifier.fillMaxWidth().height(height)) {
        val left = 52.dp.toPx()
        val bottom = 14.dp.toPx()
        val w = size.width - left
        val rows = rowLabels.size
        val rowH = (size.height - bottom) / rows
        fun x(ms: Long) = left + w * (ms - startMs) / (endMs - startMs).toFloat()
        rowLabels.forEachIndexed { r, text ->
            val m = measurer.measure(text, label)
            drawText(m, topLeft = Offset(0f, r * rowH + (rowH - m.size.height) / 2))
            drawLine(HcColors.Border, Offset(left, (r + 1) * rowH), Offset(size.width, (r + 1) * rowH), strokeWidth = 1f)
        }
        stages.forEach { (s, e, type) ->
            val (row, color) = levels[type] ?: return@forEach
            val x0 = x(s.coerceAtLeast(startMs))
            val x1 = x(e.coerceAtMost(endMs)).coerceAtLeast(x0 + 1f)
            drawRoundRect(color, Offset(x0, row * rowH + rowH * 0.15f), Size(x1 - x0, rowH * 0.7f), CornerRadius(2.dp.toPx()))
        }
        val zone = java.time.ZoneId.systemDefault()
        listOf(startMs, endMs).forEach { t ->
            val m = measurer.measure(java.time.Instant.ofEpochMilli(t).atZone(zone).format(timeFmt), label)
            drawText(m, topLeft = Offset((x(t) - m.size.width / 2).coerceIn(left, size.width - m.size.width), size.height - bottom + 1.dp.toPx()))
        }
    }
}
