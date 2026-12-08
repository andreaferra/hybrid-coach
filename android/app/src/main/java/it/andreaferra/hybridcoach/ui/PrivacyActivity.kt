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
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Come usiamo i tuoi dati", style = MaterialTheme.typography.headlineSmall)
                        Text("Hybrid Coach legge da Health Connect HRV, frequenza cardiaca a riposo, sonno e allenamenti degli ultimi 14 giorni.")
                        Text("Quando chiedi un consiglio, un riassunto di questi dati (numeri per giorno, non le misure grezze) viene inviato al nostro server e da lì a Claude di Anthropic per generare il consiglio. I dati non vengono venduti né usati per pubblicità.")
                        Text("Gli allenamenti di palestra restano sul telefono e vengono inclusi solo nel riassunto inviato al coach.")
                        Text("Puoi revocare l'accesso in qualsiasi momento dalle impostazioni di Health Connect.")
                    }
                }
            }
        }
    }
}
