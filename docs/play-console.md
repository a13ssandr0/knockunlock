# Play Console: risposte pronte

Valgono per Knock Unlock (`io.github.a13ssandr0.knockunlock`). I menu della Console cambiano spesso: se un nome non
corrisponde, cerca la voce equivalente.

## Ordine dei passi

1. Crea l'account sviluppatore personale. Saranno **pubblici** nome e cognome, paese ed email sviluppatore.
2. Crea l'app: nome "Knock Unlock", lingua predefinita inglese (US), tipo App, gratuita.
3. **Firma, prima di tutto il resto**: in "Play app signing" scegli **Change key** e fornisci la tua chiave di firma
   dell'app (lo strumento PEPK e il comando sono nella stessa pagina). Si può cambiare solo prima di pubblicare in
   test aperto o produzione. Senza questo passo Play firma con una chiave diversa da quella di GitHub e F-Droid.
4. Compila le schede qui sotto.
5. Test chiuso: carica l'AAB firmato con la chiave di caricamento. Servono **almeno 12 tester iscritti per 14 giorni
   consecutivi**.
6. Chiedi l'accesso alla produzione (la revisione di solito richiede fino a 7 giorni).

## Scheda dello store

| Campo | Valore |
|---|---|
| Titolo e descrizioni | `fastlane/metadata/android/<lingua>/` |
| Icona, grafica di copertina, screenshot | `fastlane/metadata/android/<lingua>/images/` |
| Categoria | Strumenti |
| Email di contatto | la scegli tu (è pubblica) |
| Sito web | https://github.com/a13ssandr0/knockunlock |
| Privacy | https://github.com/a13ssandr0/knockunlock/blob/main/PRIVACY.md |

## Contenuti dell'app

- **Annunci**: no.
- **Accesso all'app**: tutte le funzioni sono disponibili senza account. Aggiungi le istruzioni qui sotto.
- **Pubblico**: dai 18 anni. Non è rivolta ai bambini.
- **Classificazione dei contenuti**: categoria utilità; nessun contenuto sensibile, nessuna interazione tra utenti,
  nessuna condivisione della posizione, nessun acquisto.
- **App di notizie, salute, finanza, enti pubblici**: no.

### Istruzioni per i revisori (in inglese)

```
The app controls a door access controller on the user's own network. No hardware is needed to review it:
1. The test device must have a screen lock (PIN or fingerprint): the app uses it to protect credentials.
2. Tap "Add device". Enter any name, IP address "demo", any username and password, then tap "Save".
3. Confirm your identity. Four demo doors appear; "Open" simulates an opening without network traffic.
```

## Sicurezza dei dati

- **L'app raccoglie o condivide dati utente?** No.

Motivo (vedi `PRIVACY.md`): lo sviluppatore non riceve nulla. Nome utente e password vanno solo alla centralina
il cui indirizzo è inserito dall'utente, per un'azione richiesta dall'utente; non passano da server dello
sviluppatore o di terzi.

Il protocollo della centralina (DHIP) non è cifrato. Se la Console chiede della cifratura in transito, non
dichiarare che i dati sono cifrati: la descrizione e la privacy lo dicono già. La risposta "no" sulla raccolta
è la nostra lettura delle regole di Google; se la revisione la contesta, va corretta.

## Marchio

"Dahua" compare solo per indicare la compatibilità, con la dichiarazione di non affiliazione. Non usare il logo
Dahua in icona, grafica o screenshot.
