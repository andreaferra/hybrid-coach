# Chiave di firma

`hybridcoach.keystore` firma sia la build debug sia la release, così ogni nuova versione
si installa **sopra** la precedente e i dati (palestra, attività manuali, impostazioni) restano.

- Password e alias: `hybridcoach` (come per la chiave di debug di Android, non è un segreto).
- Va bene per un'app personale in un **repo privato**, distribuita a mano.
- Se l'app venisse pubblicata (Play Store, repo pubblico), crea una chiave nuova e passala alla
  GitHub Action con i segreti `SIGNING_KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`,
  `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD` (il workflow li usa se presenti).
- **Non cambiare o perdere questa chiave**: con una chiave diversa Android rifiuta l'aggiornamento
  e bisogna disinstallare l'app (perdendo i dati non salvati con il backup).
