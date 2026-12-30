package it.andreaferra.hybridcoach.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import it.andreaferra.hybridcoach.summary.CachedSummary
import it.andreaferra.hybridcoach.summary.SummaryCache
import it.andreaferra.hybridcoach.summary.readinessBand
import it.andreaferra.hybridcoach.ui.MainActivity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Widget della prontezza (Glance = Compose per i widget). Legge l'ultimo riepilogo in cache:
 * non va in rete. Lo aggiornano l'app e il lavoro in background (RefreshService).
 */
class ReadinessWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val cached = SummaryCache(context).load()
        provideContent { Content(cached) }
    }

    @Composable
    private fun Content(cached: CachedSummary?) {
        val r = cached?.summary?.readiness
        val updated = cached?.let { Instant.ofEpochMilli(it.savedAtMillis).atZone(ZoneId.systemDefault()) }
        val isToday = updated?.toLocalDate() == LocalDate.now()
        val muted = ColorProvider(Color(0xFF9AA0AA))

        Column(
            modifier = GlanceModifier.fillMaxSize()
                .background(Color(0xFF15171C))
                .cornerRadius(20.dp)
                .padding(12.dp)
                .clickable(actionStartActivity<MainActivity>()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("PRONTEZZA", style = TextStyle(color = muted, fontSize = 11.sp, fontWeight = FontWeight.Medium))
            if (r == null) {
                Text("—", style = TextStyle(color = ColorProvider(Color.White), fontSize = 40.sp, fontWeight = FontWeight.Bold))
                Text("Apri l'app per calcolarla", style = TextStyle(color = muted, fontSize = 11.sp))
            } else {
                val band = readinessBand(r.score)
                Text(
                    "${r.score}",
                    style = TextStyle(color = ColorProvider(bandColor(band.level)), fontSize = 44.sp, fontWeight = FontWeight.Bold),
                )
                Text(r.level, style = TextStyle(color = ColorProvider(Color.White), fontSize = 14.sp, fontWeight = FontWeight.Bold))
                Text(band.advice, style = TextStyle(color = muted, fontSize = 11.sp), maxLines = 2)
                Text(
                    when {
                        !isToday -> "dati non di oggi"
                        !cached?.summary?.failedSources.isNullOrEmpty() -> "dati incompleti"
                        else -> "agg. ${updated!!.format(DateTimeFormatter.ofPattern("HH:mm"))}"
                    },
                    style = TextStyle(color = muted, fontSize = 10.sp),
                )
            }
        }
    }

    private fun bandColor(level: String) = when (level) {
        "Ottima" -> Color(0xFF8E44AD)
        "Alta" -> Color(0xFF2E86DE)
        "Moderata" -> Color(0xFF27AE60)
        "Bassa" -> Color(0xFFE67E22)
        else -> Color(0xFFC0392B)
    }
}

class ReadinessWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ReadinessWidget()
}
