package it.andreaferra.hybridcoach.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/*
 * Tema scuro dell'app: sfondo quasi nero, riquadri grigio antracite con bordo sottile,
 * accento verde lime (stile app sportive). Usato sempre, indipendentemente dal tema del telefono.
 */

object HcColors {
    val Background = Color(0xFF0B0C0F)
    val Card = Color(0xFF15171C)
    val Tile = Color(0xFF1E2128)
    val Border = Color(0xFF2A2E37)
    val Accent = Color(0xFFC5F24A)
    val Accent2 = Color(0xFF4DD0E1)
    val Text = Color(0xFFECEDEF)
    val Muted = Color(0xFF9AA0AA)
    /** Avvisi: qualcosa manca o va configurato, ma l'app funziona lo stesso. */
    val Warning = Color(0xFFF5B041)
    /** Errori veri: un'operazione non è riuscita. */
    val Error = Color(0xFFFF6B5E)
}

private val DarkColors = darkColorScheme(
    primary = HcColors.Accent,
    onPrimary = Color.Black,
    secondary = HcColors.Accent2,
    onSecondary = Color.Black,
    background = HcColors.Background,
    onBackground = HcColors.Text,
    surface = HcColors.Card,
    onSurface = HcColors.Text,
    surfaceVariant = HcColors.Tile,
    onSurfaceVariant = HcColors.Muted,
    surfaceContainer = HcColors.Card,
    surfaceContainerHigh = HcColors.Tile,
    secondaryContainer = HcColors.Accent.copy(alpha = 0.18f),
    onSecondaryContainer = HcColors.Accent,
    outline = HcColors.Border,
    outlineVariant = HcColors.Border,
    error = Color(0xFFFF6B5E),
)

@Composable
fun HybridCoachTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkColors, content = content)
}

/** Riquadro standard: angoli arrotondati, bordo sottile, titolo facoltativo con icona e spiegazione ⓘ. */
@Composable
fun HcCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    icon: ImageVector? = null,
    help: HelpText? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = HcColors.Card,
        border = BorderStroke(1.dp, HcColors.Border),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (title != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) {
                        Icon(icon, contentDescription = null, tint = HcColors.Accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        title.uppercase(),
                        style = MaterialTheme.typography.labelLarge,
                        color = HcColors.Muted,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    if (help != null) InfoButton(help)
                    trailing?.invoke()
                }
            }
            content()
        }
    }
}

/**
 * Riquadro piccolo con un numero grande e un'etichetta (per le statistiche).
 * Con [help] l'etichetta ha una ⓘ e tutto il riquadro si può toccare per leggere la spiegazione.
 */
@Composable
fun StatTile(
    value: String, label: String, modifier: Modifier = Modifier, valueColor: Color = HcColors.Text,
    sub: String? = null, help: HelpText? = null,
) {
    var open by remember { mutableStateOf(false) }
    Column(
        modifier
            .background(HcColors.Tile, RoundedCornerShape(14.dp))
            .then(if (help != null) Modifier.clickable { open = true } else Modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = valueColor)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = HcColors.Muted)
            if (help != null) {
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Outlined.Info, contentDescription = null, tint = HcColors.Muted, modifier = Modifier.size(12.dp))
            }
        }
        if (sub != null) Text(sub, style = MaterialTheme.typography.labelSmall, color = HcColors.Muted)
    }
    if (open && help != null) HelpDialog(help) { open = false }
}

/** Titolo di sezione tra un riquadro e l'altro, con spiegazione ⓘ facoltativa. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, help: HelpText? = null) {
    Row(modifier.padding(top = 8.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text.uppercase(),
            style = MaterialTheme.typography.labelLarge,
            color = HcColors.Muted,
            fontWeight = FontWeight.SemiBold,
        )
        if (help != null) InfoButton(help)
    }
}

/**
 * Messaggio breve di conferma (es. "Salvato ✓") in fondo allo schermo.
 * Uso: val confirm = rememberConfirm(); ... onClick = { vm.save(...); confirm("Salvato ✓") }
 */
@Composable
fun rememberConfirm(): (String) -> Unit {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember(context) { { msg: String -> android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show() } }
}
