package it.andreaferra.hybridcoach.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Spiega quali dati di Health Connect usa l'app e dove finiscono. */
class PrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            HybridCoachTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Come usiamo i tuoi dati", style = MaterialTheme.typography.headlineSmall)
                        Text("Hybrid Coach legge da Health Connect allenamenti, frequenza cardiaca, HRV, frequenza cardiaca a riposo, sonno e peso degli ultimi 3 mesi circa: servono per confrontare ogni giorno con la tua media.")
                        Text("Se lo autorizzi li legge anche in background, per la notifica del mattino e il widget.")
                        Text("I dati vengono letti solo per mostrarti il riepilogo e restano sul telefono: l'app non li invia a nessun server.")
                        Text("Gli allenamenti di palestra e le attività inserite a mano sono salvati solo sul telefono.")
                        Text("L'app scarica le tue attività da Intervals.icu e MyWhoosh se li colleghi. L'API key e il token sono salvati cifrati con una chiave dell'Android Keystore; la password MyWhoosh non viene conservata.")
                        Text("Puoi revocare l'accesso in qualsiasi momento dalle impostazioni di Health Connect.")
                    }
                }
            }
        }
    }
}
