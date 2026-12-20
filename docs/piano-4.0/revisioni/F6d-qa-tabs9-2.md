# F12.pampai.6d: secondo collaudo sul Galaxy Tab S9

Tab S9 `R52X50DKRBW`, 17/12/2026, dalle 13:48:03 alle 14:08:56. Build `3cefa530`. Copione: `D:\pampai-build\f12-6d\qa\copione-tabs9-2.md`.

## In breve
Nella debug funziona quasi tutto: il lampeggio è sparito, la domanda che non parte torna nel campo, «Ferma» non perde il testo, e l'avviso, la sezione «In attesa» e il permesso sono a posto. Nessun crash e nessun ANR. Il tablet è tornato com'era.

**C'è un difetto che blocca: nella variante prova R8 la domanda che non parte si perde, 3 volte su 3** (rilievo 1).

| Passo | Esito |
|---|---|
| 1. Prima domanda | **PASS** |
| 2. Permesso e notifiche | **PASS**, ma «nessun `##`» è NON VERIFICATO |
| 3. Domanda che non parte, debug | **PASS** |
| 4. «Ferma» su una domanda corretta e su una normale | **PASS** |
| 5. Coda e avviso | **PASS**, con un difetto piccolo (rilievo 2). «Col cassetto aperto» è NON VERIFICATO |
| 6. Variante R8 | Prima domanda **PASS**. `controllo` **FAIL** |
| 7. Registri | **PASS** |
| 8. Ripristino | **PASS**, cominciato alle 14:08:45 |

## Rilievi

### 1. Variante R8: la domanda che non parte sparisce (blocca)
| Domanda | Chat | Esito |
|---|---|---|
| «Dodici non parte», 14:05:09 | «Undici», appena fermata | sparita |
| «Tredici non parte», 14:05:30 | «Undici», nessuna risposta in corso | sparita |
| «Quattordici», 14:06:19 | «Lungo», risposta finita normalmente | sparita |

- Il campo resta vuoto, la bolla non c'è e nelle catture non si vede nessun avviso (`09-…`, `09b-…`, `09d-prova-quattordici-1.png`, `09d-prova-quattordici-2.png`).
- Il testo non c'è nemmeno riaprendo «Undici» e «Lungo» (`09e-riaperta.png`).
- Subito dopo, una domanda normale («Quindici») parte e riceve risposta (`09f-quindici.png`).

**Indizio forte: in quel processo PampAI non sapeva di essere davanti.**
- Con «Undici» e «Lungo» aperte, nel cassetto avevano il pallino «Nuova risposta». Nella debug la chat aperta non l'ha mai avuto.
- Alle 14:08:45, con l'app sempre davanti, c'era una notifica di sistema per `chat-5`. Quella della debug era già sparita alle 13:55.
- Nel codice il testo torna nel campo solo con `chatVisible && runtime.appInForeground` (`ChatViewModel.kt:1143`). Riaprire una chat salvata non lo recupera per altra via. Se `appInForeground` è falso si spiega tutto.

**Perché fosse falso non lo so, e non è detto che dipenda da R8.** C'è un'altra differenza: nella debug ero passato da Home prima del passo 3, nella R8 no. Per distinguere bastano due prove:
1. debug appena aperta, `controllo` **senza** passare da Home;
2. R8, `controllo` **dopo** Home e ritorno.

Nella prima delle tre prove anche «Undici» mostra «Qualcosa è andato storto» invece di «Fermata qui.». Probabilmente è colpa mia: ho mandato `controllo` subito dopo «Ferma», e il copione vuole l'app ferma. Le altre due prove non hanno questo problema.

### 2. La quarta domanda scompare per un attimo quando parte (piccolo)
Con la sua pagina aperta, quando tocca a lei la pagina resta vuota per **circa 76 ms** (da 7,163 a 7,239 s in `V2b-quarta-parte.mp4`). Poi la bolla riappare già al suo posto, in alto. Non risale una seconda volta.

### 3. La riga della domanda è ancora nella notifica (da confermare)
`AssistantNotifications.kt` ha ancora `setSummaryText(result.question.take(80))`, come nel rilievo 3 di ieri. L'ho letto nel codice, non sul tablet. Non so se sia stato deciso di tenerlo.

## Lampeggio della prima domanda: ieri e oggi
Istanti dall'inizio del video. «Pagina iniziale che ritorna» era il difetto di ieri.

| Video | Via la pagina iniziale | Pagina iniziale che ritorna | Compare la bolla | Fotogrammi / durata | Fotogrammi al secondo |
|---|---|---|---|---|---|
| Ieri `V1` (debug) | 2,556 s | **2,723 → 2,856 s** | dopo 2,856 s | 571 / 5,43 s | 105 |
| Ieri `V1b` (debug) | 1,803 s | **2,027 → 2,151 s** | dopo 2,151 s | 853 / 8,01 s | 107 |
| Ieri `V2-prova` (R8) | 1,888 s | **1,955 → 1,980 s** | dopo 1,980 s | 897 / 8,27 s | 108 |
| Oggi `V1` «Zero» (debug) | 2,717 s | **mai** | 2,91 s | 1179 / 11,00 s | 107 |
| Oggi `V1b` «Zero bis» (debug) | 2,745 s | **mai** | 2,79 s | 1097 / 9,99 s | 110 |
| Oggi `V3-prova` «Undici» (R8) | 2,926 s | **mai** | 2,99 s | 1192 / 10,89 s | 109 |

- La pagina cambia **una volta sola**, contro le tre di ieri. Il confronto è alla pari: la frequenza è la stessa.
- La bolla compare trasparente poco sotto il suo posto e sale una volta sola. Non parte proprio dal campo: il codice la fa partire 56 dp più in basso (`ChatFieldRise.kt:104`).
- Fra la pagina iniziale e la bolla si vede solo lo stato di Aria («Impasto le idee…»): circa 190 ms in `V1` (la prima domanda dopo l'installazione), 45 ms in `V1b`, 65 ms in R8. Non è una pagina bianca, ma nel primo caso si nota.

## Passi, con le prove

**1. Prima domanda: PASS.** SHA-256 dei due APK uguali al copione. Installata alle 13:48. Nessun «In coda» (`01-prima-domanda.png`). Il primo tentativo di video è andato a vuoto, perché lo strumento non trovava «Invia»; l'ho rifatto con lo stesso testo.

**2. Permesso e notifiche: PASS.**
- Dopo Home e 3 secondi c'è «Vuoi che ti avvisi quando ho finito?» con «Sì, avvisami» e «No», sopra il campo (`02-riga-avvisi.png`).
- **Dialogo chiuso con Indietro:** si torna in chat, la riga resta, le impostazioni non si aprono e il permesso resta negato (`02b-dialogo.png`, `02c-dopo-indietro.png`).
- Secondo tocco e «Consenti»: la riga sparisce e c'è la notifica di avanzamento, `Aria` · `Rispondo in 2 chat`.
- Suono non udibile, tablet silenzioso. Canale e silenzio:

| Notifica | Ora | Canale | Importanza | Silenziosa |
|---|---|---|---|---|
| Avanzamento | 13:51:29 | `aria` | 2 | sì |
| «Zero bis», finita circa 6 s dopo Home | 13:52:38 | `aria_risposte` («Risposte di Aria») | 3 | sì |
| «Suono uno», circa 95 s dopo Home | 13:54:06 | `aria_risposte` | 3 | **no** |
| «Suono due», 14 s dopo la precedente | 13:54:20 | `aria_risposte` | 3 | **sì** |
| «Breve» (copione `lungo`), Home subito | 13:54:54 | `aria_risposte` | 3 | **sì** |

```
tag=chat-3 importance=3 channel=aria_risposte flags=AUTO_CANCEL
tag=chat-4 importance=3 channel=aria_risposte flags=AUTO_CANCEL|SILENT
tag=chat-5 importance=3 channel=aria_risposte flags=AUTO_CANCEL|SILENT
```

- Aprendo la chat di «Suono uno» la sua notifica (`chat-3`) è sparita; quella di `chat-2` è rimasta.
- **Titolo e assenza di `##`: NON VERIFICATO**, perché non potevo leggere i testi (vedi «Un mio errore»). Nel codice il testo passa da `PlainText.of`.

**3. Domanda che non parte, debug: PASS.**
- «Prova che non parte» è tornata nel campo dopo circa 3 secondi, con l'avviso «La domanda non è partita ed è tornata nel campo. Qualcosa è andato storto.» (`03-torna-nel-campo.png`). Il tempo è letto dalle catture, non misurato al decimo. Inviata di nuovo, ha avuto la risposta finta (`03c-reinvio.png`).
- «Seconda prova» con cambio di chat: avviso «Aria non è riuscita a rispondere in «Lentissimo»» con «Apri» (`04-recuperata.png`), pallino su quella chat (`04b-cassetto-pallino.png`), testo nel campo riaprendola (`04c-riaperta.png`). Al primo tentativo ero stato troppo lento a cambiare chat; questo è il secondo.

**4. «Ferma»: PASS.** Dove finisce il testo:

| Caso | «Ferma» prima del testo | «Ferma» a risposta iniziata |
|---|---|---|
| «Corretta» | **nel campo**, con «Modifico il messaggio»; in chat resta la domanda di prima (`05-ferma-modifica-prima-del-testo.png`) | **in chat**, versione 2/2, «Fermata qui.» (`05-ferma-modifica.png`) |
| Domanda normale | «Normale bis» **in chat**, «Fermata prima della risposta.» con «Riprova» (`05e-ferma-normale-bis.png`) | «Normale» **in chat** (`05b-ferma-normale.png`) |

In una prova in più («Corretta bis») ho toccato troppo presto, con la freccia ancora a schermo: il tocco non ha avuto effetto e la risposta è partita (`05c-…`).

**5. Coda e avviso: PASS.**
- «Quattro in attesa» sale con «In coda: parte quando Aria ha finito» appena mandata (`V2-quarta.mp4`, cambio di pagina unico a 2,426 s).
- Nel cassetto c'è «IN ATTESA» sopra «OGGI» (`06-in-attesa.png`). Non c'erano chat fissate, quindi «sopra le fissate» non è provato.
- Finita «Uno», la quarta è partita e l'avviso «Aria ha risposto in «Lentissimo»» stava **sopra** il campo (`07-avviso.png`).
- «Ferma» provata con «Cinque» in corso e «Sei in attesa» in coda: «Cinque» si è fermata e «Sei» è partita (`V2c-dopo-ferma.mp4`, `07b-sei-partita.png`).
- **Avviso col cassetto aperto: NON VERIFICATO.** Ho tenuto aperto il cassetto mentre finiva «Quattro», ma non ho visto nessun avviso, solo il pallino. Fra due letture c'è stata una pausa e l'avviso dura 4 secondi, quindi può essermi sfuggito. `08-avviso-cassetto.png` mostra il cassetto **senza** avviso. La seconda prova, sulla R8, non è partita: il campo non si trovava (`V4-avviso-cassetto.mp4` non mostra niente di utile).

**6. Variante R8.** Installata sopra (`1.4.0-prova`), si apre con le recenti. Prima domanda PASS (`V3-prova-prima-domanda.mp4`). `controllo` FAIL, rilievo 1.

**7. Registri: PASS.** Letti dalle 13:48:09 alle 14:07:35, filtrati in memoria, senza `logcat -c`.
- 0 `FATAL EXCEPTION`, 0 `AndroidRuntime`, 0 ANR, 0 `ForegroundServiceDidNotStartInTimeException`, 0 `SQLiteException`, 0 `RoomDatabase`.
- 3 righe `SQLiteLog`: `POSIX Error 9 / 3850` e `LOCK (4)`, note, e un `double-quoted string literal` come ieri.
- 0 righe per tutte le 17 frasi cercate delle chat.
- Un avviso `Bundle: ClassCastException: Boolean cannot be cast to Integer`, come ieri. Android non ha mai chiuso l'app da solo.

**8. Ripristino: PASS.** Copione spento («chiave finta tolta»), app di prova disinstallata alle 14:08:47, resta solo `package:dev.pampa.pampai`. Tolto `agent-device-recording-active.json`: da 89 a **88** voci.
- **`device_close`: fra le 14:08:51 e le 14:08:53.**
- scrcpy: 0, nessun processo da fermare.

## Confronto con lo stato di partenza
Riletto alle 14:08:56: **identico** alle 13:48:03. Sbloccato, launcher davanti, `user_rotation=0`, `accelerometer_rotation=1`, `font_scale=1.0`, `screen_off_timeout=600000`, `stay_on_while_plugged_in=2`, tema chiaro, animazioni a 1, stessa tastiera, stesso assistente, `mode_ringer=0`, 88 voci, nessuna `agent-device*`. PampAI vera: vc 11, `lastUpdateTime=2026-12-12 10:33:12`, mai aperta.

## Un mio errore
Alle 13:51 ho usato `--noredact` quando non dovevo. Il conteggio delle righe di altri pacchetti dava **1** e non 0, ma avevo messo conteggio e lettura nello stesso comando, e la lettura è partita lo stesso.
- Il risultato è andato in un file sul PC, che poteva contenere una riga di un'altra app. A schermo sono uscite solo righe di PampAI di prova.
- Ho cancellato il file senza aprirlo. Da lì in poi ho letto solo il formato oscurato, filtrato sul tablet per il nostro pacchetto.
- **Per il prossimo copione:** oggi `--package` non bastava a filtrare.

## Altre cose viste
- Il testo che torna nel campo ha il cursore all'inizio, non alla fine (`03-torna-nel-campo.png`).
- Più volte lo snapshot non ha trovato il campo e i suoi tasti, anche se si vedevano (13:51:10, 13:58:32, 13:58:37). Può essere un limite dello strumento, ma conviene una prova con TalkBack.
- Alle 13:59 un tocco su «Nuova chat» non ha chiuso il cassetto e il testo è finito nella ricerca. Ripetuto, ha funzionato. Non so se sia l'app o lo strumento.
- I risultati della ricerca mostrano il Markdown a vista (`…| Prova | Cosa si guarda |`).
- Come ieri: le chat finite si chiamano «Lentissimo» o «Lungo», sotto la risposta compare «Impostazioni · chiavi», e nelle recenti le chat di oggi hanno la data e non l'ora.

## File
In `D:\pampai-build\f12-6d\qa-screens-2\`: 28 PNG di collaudo, 7 MP4, i fogli dei fotogrammi (`f1\` e `f-tasto.png`), `noti-suono.txt` e `noti-suono2.txt` (solo righe di PampAI di prova, senza testi), `ora-logcat.txt` e i JSON della registrazione. La barra di stato mostra le icone delle notifiche di Alessio, senza testi. Nessuna cattura del launcher, dei recenti o della tendina.
