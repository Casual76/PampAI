# F12.pampai.6d: collaudo sul Galaxy Tab S9

> **Questa build (`c1fe9477`) ha un difetto noto e non va su `main`:** in una chat già salvata, se il controllo iniziale fallisce la domanda si perde. La correzione è in corso. Qui si prova tutto il resto.

Tab S9 `R52X50DKRBW`, 16/12/2026, dalle 21:23 alle 21:43. Copione: `D:\pampai-build\f12-6d\qa\copione-tabs9.md`.

## In breve
Le chat insieme, la coda, l'avvio sulle recenti, gli avvisi e i pallini funzionano, anche nella variante R8. Nessun crash e nessun ANR. Il tablet è tornato com'era.

Ci sono **tre rilievi da guardare**:

1. **La prima domanda di una chat nuova fa lampeggiare la pagina** (passo 3, 3 volte su 3). La bolla non sale dal campo.
2. **PampAI non chiede mai il permesso delle notifiche** (passo 5). Su un'installazione nuova, fuori dall'app non compare niente.
3. **La notifica della risposta contiene la domanda e l'inizio della risposta** (passo 5). Il rapporto della .6d dice che la domanda è omessa.

| Passo | Esito |
|---|---|
| 1. Aggiornamento sul posto | PASS |
| 2. Compito vivo | PASS |
| 3. Prima domanda, Aria libera | **FAIL** per l'animazione. PASS per la coda: nessun «In coda», nessuna X |
| 4. Tre chat e la quarta in coda | PASS |
| 5a. Fuori dall'app, senza permesso | **FAIL**: 0 notifiche, permesso mai chiesto. Pallini PASS |
| 5b. Fuori dall'app, permesso dato a mano | Avanzamento PASS, pallini PASS. **FAIL** per la notifica della risposta: contiene testi della chat |
| 6. Rotazione | NON VERIFICATO (saltata dal copione) |
| 7. Ritocchi della .5b | PASS, tranne «1 richiesta» al singolare: NON VERIFICATO |
| 8. Variante R8 | PASS per avvio e due chat insieme. Ha lo stesso lampeggio del passo 3 |
| 9. Registri | PASS |
| 10. Ripristino | PASS |

## Rilievi

### 1. Lampeggio alla prima domanda
Dopo «Invia» la pagina resta vuota. Poi ricompare la pagina iniziale con Aria e le recenti, con un saluto cambiato. Infine la bolla appare già al suo posto, in alto. Nei fotogrammi non c'è nessuna salita dal campo.

| Video | Build | Pagina vuota | Pagina iniziale che ricompare |
|---|---|---|---|
| `V1-prima-domanda.mp4` («Zero») | debug | 160 ms | 140 ms |
| `V1b-prima-domanda.mp4` («Zero bis») | debug | 230 ms | 120 ms |
| `V2-prova-prima-domanda.mp4` («Undici») | R8 | 60 ms | 30 ms |

Nei due video debug la domanda compare per un attimo anche come prima riga delle recenti. Non ho fatto lo stesso video sulla .5b, quindi non so se il difetto è nuovo.

### 2. Permesso delle notifiche mai chiesto
- Alle 21:31 il permesso era `POST_NOTIFICATIONS: granted=false`, senza segni di una scelta dell'utente. Non è mai comparsa una richiesta: né nell'accoglienza (saltata con «Lo faccio dopo, dalle impostazioni»), né accendendo Aria, né alla prima risposta, né premendo Home.
- Nel codice di `c1fe9477` il permesso è nel manifest e viene controllato in `AssistantNotifications.kt:76` e `PampaiTranscribeEvents.kt:268`. In `app`, `core-assistant` e `feature-assistant` non ho trovato un punto che lo chieda.
- Con 3 risposte in corso e Home premuta: **0 notifiche**. Il servizio in primo piano era vivo (`isForeground=true`, id 4101) e le risposte sono finite lo stesso.

### 3. Cosa dice la notifica della risposta
Con il permesso, alla fine di «Nove segreto» e «Dieci segreto»:
- titolo: `Aria ha risposto`
- testo: le prime quattro righe della risposta, col segno Markdown a vista: `## Una risposta lunga di prova` …
- riepilogo: **la domanda**, `Nove segreto` / `Dieci segreto`

La domanda arriva da `setSummaryText(result.question.take(80))`, `AssistantNotifications.kt:105`. `F6d-report.md:293` dice invece «La notifica omette il testo della domanda».

## Passi, con le prove

**1. Aggiornamento sul posto: PASS.** SHA-256 dei tre APK uguali al copione. Base .5b installata alle 21:24, due chat create, la prima fissata, poi .6d sopra. Si apre sulla pagina di Aria con «CHAT RECENTI», la fissata per prima e «Tutte le chat» (`01-avvio-recenti.png`). Le due chat hanno ancora domanda e risposta.

**2. Compito vivo: PASS.** Da «Seconda chat di prova», Home e ritorno: stessa chat. Dopo `force-stop`: chat nuova con le recenti.

**3. Prima domanda: FAIL per l'animazione.** Subito dopo l'invio lo snapshot dice «Zero», «Una risposta lunga di», «Ferma». Nessun «In coda» e nessuna X, né nella pagina né nel cassetto (`02a-prima-domanda.png`, `02b-cassetto-zero.png`). Nel video lo stato di Aria compare sotto la bolla («Impasto le idee…»). «Ferma» funziona. Per l'animazione vedi il rilievo 1.

**4. Tre chat e la quarta in coda: PASS.**
- «Quattro in attesa» mostra «Aria inizierà appena finirà di rispondere in una delle altre chat.», «In coda: parte quando Aria ha finito», la X e «Ferma» (`02-quarta-in-coda.png`).
- Cassetto: «Quattro in attesa, In coda» (`03-cassetto-in-coda.png`). «Due» sta scrivendo (`04-chat-due.png`). Recenti: «Quattro in attesa, In coda» in cima (`05-recenti-in-coda.png`); toccandola torna la pagina con la X e «Ferma».
- «Cinque in attesa»: con la X il testo torna nel campo (`06-x-testo-nel-campo.png`) e la riga sparisce dal cassetto. Lo svuotamento del campo non è confermato: `agent-device` ha dato «fill verification failed» e non ho riletto quel campo.
- «Ferma» su «Uno» alle 21:29:45: solo «Uno» si ferma («Fermata qui.»). Alle 21:29:50 «Quattro in attesa» è già una chat normale, con una riga sola (`07a-cassetto-dopo-ferma.png`, `07-quarta-partita.png`).
- Sulla pagina di chi aspetta ho ripetuto con domande nuove («Sei», «Sette», «Otto»). «Otto» era in coda alle 21:31:57 e partita alle 21:31:59, con la scritta sparita nello stesso istante (`07b-otto-partita.png`).
- Avviso: «Aria ha risposto in «Lentissimo»» con «Apri» e la X (`08-avviso.png`).
- Pallino: presente su chi ha finito (`09-pallino.png`), sparisce aprendo la chat e resta sull'altra (`09b-pallino-sparito.png`).

**5a. Senza permesso.** 0 notifiche, vedi il rilievo 2. Al ritorno i pallini sono giusti: «Sei» e «Sette», finite fuori dall'app, ce l'hanno (`16-ritorno-pallini.png`).

**5b. Con il permesso.** Alle 21:34:08, con l'autorizzazione del coordinatore: `pm grant --user 0 dev.pampa.pampai.debug android.permission.POST_NOTIFICATIONS`. Il filtro per pacchetto funziona: 0 righe di altri pacchetti.
- Avanzamento: titolo `Aria`, testo `Rispondo in 2 chat`, poi `Rispondo in una chat`, azione `Ferma tutto`. Nessun titolo e nessun testo delle chat. Silenziosa.
- Risposta: una notifica per chat, vedi il rilievo 3.
- Al ritorno «Nove» ha il pallino; «Dieci», la pagina aperta, no (`17-ritorno-pallini-con-permesso.png`).
- Dopo il ritorno nell'app le notifiche delle risposte erano ancora presenti, compresa quella di «Dieci» che era aperta.

**6. Rotazione: NON VERIFICATO.** Saltata come da copione.

**7. Ritocchi della .5b.**
- Trascrizione: una sola riga «Groq · Prima scelta», senza frecce (`10-trascrizione.png`).
- «Fatturazione di Groq · Da indicare». La domanda dice: «Con «Sì» o «Non lo so» PampAI considera la chiave a pagamento. Con «No» usi la quota gratuita del servizio.» (`11-fatturazione.png`). «Annulla» lascia «Da indicare».
- Consumi: tutti i costi sono «0 $» o «< 0,01 $» (`12-consumi.png`, `12b-consumi-fondo.png`). Registro: «Spesa 0 $», «Nessuna trascrizione finora» (`13-registro.png`).
- «1 richiesta» al singolare: NON VERIFICATO, perché le richieste erano già 10.

**8. Variante R8: PASS.** Installata sopra (`1.4.0-prova`), si apre sulle recenti (`14-prova-avvio.png`). «Undici» e «Dodici» scrivono insieme (`15-prova-due-chat.png`, `15b-prova-undici.png`).

**9. Registri: PASS.** Letti dalle 21:24:15 fino a poco prima della disinstallazione, filtrati in memoria, senza `logcat -c`.
- 0 FATAL, 0 `AndroidRuntime`, 0 ANR, 0 `ForegroundServiceDidNotStartInTimeException`, 0 `SQLiteException`.
- 10 righe `SQLiteLog`: 4 `POSIX Error 9 / 3850`, 4 `LOCK (4)` (note) e 2 `double-quoted string literal: "dev.pampa.pampai.debug"`.
- Testi delle chat: 0 righe per tutte le frasi cercate.
- A ogni avvio c'è un avviso `Bundle: ClassCastException: Boolean cannot be cast to Integer`. Non fa cadere l'app.

**10. Ripristino: PASS**, cominciato in anticipo alle 21:42:23.
- Copione spento («chiave finta tolta»), `dev.pampa.pampai.debug` disinstallata: resta solo `package:dev.pampa.pampai`.
- `/sdcard` aveva 89 voci per via di `agent-device-recording-active.json`. Tolto solo quel file: **88 voci**.
- **`device_close`: fra le 21:42:30 e le 21:42:36.**
- scrcpy: 0, nessun processo da fermare.

## Confronto con lo stato di partenza
Riletto alle 21:42:40: **identico**. Sbloccato, launcher davanti, tema chiaro (`ui_night_mode=1`), 88 voci, `user_rotation=0`, `accelerometer_rotation=1`, `font_scale=1.0`, `screen_off_timeout=600000`, `stay_on_while_plugged_in=2`, animazioni a 1, stessa tastiera e stesso assistente. PampAI vera: vc 11, `lastUpdateTime=2026-12-12 10:33:12`, mai aperta.

Il copione diceva «tema scuro» e 89 voci. Il coordinatore ha confermato tema chiaro e 88 voci come partenza, e ha spostato l'inizio del ripristino alle 22:00.

## Altre cose viste
- Finita la risposta, il titolo della chat diventa «Testo» o «Lentissimo», cioè il nome del copione finto. Le chat finite hanno quindi tutte lo stesso nome, anche nell'avviso. Probabilmente dipende solo dal servizio finto.
- Nel cassetto la riga «In coda» sta attaccata sotto «Consumi», nel gruppo «ARIA», senza un titolo suo (`03-cassetto-in-coda.png`).
- L'avviso copre il campo di scrittura e, col cassetto aperto, la voce «Impostazioni» (`08-avviso.png`, `09-pallino.png`).
- Sotto una risposta finita compare il tasto «Impostazioni · chiavi», e non si vedono «Copia» e «Riprova» (`09d-chat-finita.png`). Forse lo fa scattare la parola «chiave» nel testo finto.
- Nelle recenti le chat di oggi mostrano «16/12/26» e non l'ora.
- Dopo `force-stop` i pallini spariscono. Il rapporto lo prevede.
- Le risposte fermate («Zero», «Uno») non sono contate nei Consumi.
- Nella variante R8, fra la fine del video e l'invio di «Dodici» sono passati 39 secondi invece dei soliti 10 circa. Non so se fosse lento lo strumento o l'app.

## File
Catture e video in `D:\pampai-build\f12-6d\qa-screens\`: 29 PNG, 3 MP4 e 3 JSON creati dalla registrazione. La barra di stato mostra le icone delle notifiche di Alessio, senza testi. Nessuna cattura del launcher, dei recenti o della tendina.
