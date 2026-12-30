# Chiave di firma

Android accetta un aggiornamento solo se è firmato con la stessa chiave dell'app installata.
La chiave **non sta nel repo**: la GitHub Action la prende dai segreti e, se mancano, si ferma.

La vecchia `hybridcoach.keystore` è stata nel repo pubblico fino a dicembre 2026: è compromessa e resta
nella storia di Git. Chiunque può firmare un APK con quella, quindi non va più usata (la Action la rifiuta).

## Creare la chiave nuova (una volta sola)

Su un tuo computer, **fuori dalla cartella del repo**. `keytool` arriva con il JDK e chiede una password: scegline una lunga.

```bash
keytool -genkeypair -keystore ~/hybridcoach-release.p12 -storetype PKCS12 \
  -alias hybridcoach -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Hybrid Coach"
```

Salva file e password nel gestore di password. Se li perdi, il prossimo aggiornamento richiederà un'altra reinstallazione.

## Caricarla nei segreti di GitHub

```bash
R=andreaferra/hybrid-coach
base64 < ~/hybridcoach-release.p12 | gh secret set SIGNING_KEYSTORE_BASE64 -R $R
printf hybridcoach | gh secret set SIGNING_KEY_ALIAS -R $R
gh secret set SIGNING_STORE_PASSWORD -R $R   # chiede la password
gh secret set SIGNING_KEY_PASSWORD -R $R     # la stessa: PKCS12 ne usa una sola
```

## Passaggio dalla vecchia chiave: l'ordine conta

1. Con la **vecchia** chiave: pubblica e installa la build che ha il backup completo. I segreti nuovi non devono
   ancora esserci, altrimenti quella build esce già con la chiave nuova e non si installa sopra.
2. Nell'app: Impostazioni > Backup > Salva. Deve dire "salvato e verificato". Tieni una copia fuori dal telefono.
3. Prova il ripristino su una build debug (convive con la release) e confronta palestra, schede e profilo.
4. Carica i quattro segreti, poi unisci il cambio di chiave: la Action pubblica la prima build con la chiave nuova.
5. Scarica quell'APK, **poi** disinstalla la vecchia app, installa la nuova e ripristina il backup.
6. Reinserisci API key Intervals e Hevy e l'accesso a MyWhoosh. Concedi tutti i permessi di Health Connect,
   compreso l'accesso ai dati passati: senza, si vedono solo i 30 giorni prima del nuovo consenso.

## Build sul proprio computer

- `assembleDebug` usa la chiave di debug di Android Studio, diversa su ogni computer: se c'è già una debug firmata
  con un'altra chiave va disinstallata (la release non c'entra).
- `assembleRelease` senza le variabili `SIGNING_*` produce un APK **non firmato**, che non si installa.
