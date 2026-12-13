# F6b2-bis · Collaudo sull'emulatore (commit `ba20cca`, ramo `f12/6b2-azioni`)

Data: 13 dicembre 2026, dalle 04:37 alle 05:11 (ora del PC). L'emulatore segnava un'ora in meno, e i registri usano la sua ora.

**Dispositivo.** Solo l'emulatore `Medium_Phone` (`emulator-5554`, 1080x2400, densità 420, navigazione a gesti), sotto il lucchetto `pampai-6b2bis-qa`.
- Al mio turno era acceso con 2 GB (`MemTotal 2.013.368 kB`, lanciato da chi aveva il lucchetto prima, `-no-window -gpu host -no-snapshot`). L'ho spento con `emu kill` e riacceso staccato, con `Start-Process` e `-gpu host -memory 4096 -cores 2 -no-snapshot-save` (`MemTotal 4.009.228 kB`).
- Nessun comando è andato a `R52X50DKRBW` o `RFCY61FZDHW`. Il pacchetto `dev.pampa.pampai` non è stato installato, aperto o toccato. La copia di lavoro è stata solo letta.

**APK.** Lo SHA-256 l'ho ricalcolato prima di ogni installazione, ed era uguale a quello atteso:

| Variante | File | SHA-256 | Installata |
|---|---|---|---|
| base Room v14 | `aria-android\qa-design3\apk\app-debug-884415c.apk` | `7d52a3d4…f97a24b8` | `install --user 0` |
| debug | `f12-6b2\consegna\app-debug-ba20cca.apk` | `c600f2fe…eaff1` | `install -r --user 0` sopra la base |
| prova (R8) | `f12-6b2\consegna\app-prova-ba20cca.apk` | `87d9bd9e…bdedd` | `install -r --user 0` sopra la debug (`1.4.0-prova`) |

Tutte e tre installano `dev.pampa.pampai.debug`, codice 11. Le risposte arrivano solo dai copioni: nessuna chiave vera e nessuna rete verso servizi IA.

**Cartelle** (tutte in `D:\pampai-build\f12-6b2\qa-bis\`):
- `shots\`: le catture. Ogni tocco ha la sua cattura `‹nome›-prima.png` e la cattura dopo. I fogli di sintesi sono in `shots\fogli\`.
- `video\`: i video.
- `log\`: registri, file e script.
- `db\`: le copie del database (`prima\`, `dopo\`, `dopo-b7\`), sempre coi laterali.

## Esito per punto

| # | Punto | Esito | Perché |
|---|---|---|---|
| 1 | **M**, la migrazione 14 → 15 | **PASS** | Sulla v14: chat A di tre domande (`testo`) e chat B rinominata dal cassetto in «Chat rinominata di prova» (m14). `force-stop`, copia **prima** (`pampai.db` + `-wal` 420 kB + `-shm`). Poi `install -r` della debug, avvio, copia **dopo**. Il confronto (`log\db_check.py`, Python `-I`, su copie in `db\lavoro\`; `log\m-migrazione.txt`): `user_version` passa da 14 a 15; `pampai.db.v14-backup` c'è (v14, uguale al prima; `pampai.db.copie` lo dà «controllata»); `integrity_check` è `ok` e `foreign_key_check` è vuoto prima e dopo; le colonne nuove sono solo `forkedFromId` e `forkedFromTitle`, `NULL` sulle due chat; le tabelle sono 35 e 35, coi conteggi uguali; 2 conversazioni uguali sulle colonne v14, 8 messaggi uguali riga per riga su tutte le colonne. Le due chat si aprono come prima (m16 cassetto C0, m17, m19). Nessun crash. |
| 2 | **B2**, «Nuova chat da qui» con un allegato | **FALLITO** (D-3); allegato **NV** | **Allegato.** L'immagine inventata (`prova-6b2bis-immagine.png`, messa con `adb push`) era l'unica nel selettore «Foto», e l'ho allegata (b2-04…06). All'invio però PampAI apre «Queste immagini richiedono una scelta»: con la sola chiave Groq finta, «Nessun modello disponibile per le immagini» (b2-07…10). Ho chiuso il foglio e tolto l'immagine. Il selettore «File» mostrava file non miei (`breve.xml`, `conto.xml`, b2-14): l'ho chiuso con Indietro. Quindi B2 è fatto **senza allegato**, e i percorsi diversi dei due file restano **NV**. **Il resto.** Due domande, poi pressione lunga sulla prima risposta e «Nuova chat da qui» (b2-18, b2-19). La copia ha lo stesso titolo «Domanda B2 senza allegato», il segno del ramo nella barra, la notifica «Nuova chat: riparti da qui.», solo la prima domanda e la prima risposta. Il tocco sul segno apre l'originale (b2-20). Nel cassetto il segno sta sulla scheda della copia (b2-21). Cancellata l'originale (b2-22…24): il segno resta, spento (`enabled=false`, «Continuata da «Domanda B2 senza allegato». La chat di partenza è stata cancellata.»). Le catture prima e dopo il tocco sono identiche pixel per pixel (b2-26). Nel database `forkedFromId` va a `NULL` e `forkedFromTitle` resta (`log\b7-db.txt`). Nella copia, una domanda nuova e «Rigenera → Di nuovo» danno 2/2 (b2-27…29). **Fallisce** perché «Continuata da ‹titolo›» sotto il titolo non si vede (D-3). |
| 3 | **A5** nella chat migrata | **PASS** (con D-3) | Sulla seconda risposta della chat A: riga, poi ⋯ e «Nuova chat da qui» (a5-01…03). La copia ha la prima e la seconda domanda con le loro risposte, non la terza (a5-04). Il titolo è uguale, «Prima domanda di prova sulla migrazione», col segno del ramo; il tocco sul segno apre l'originale con le tre domande (a5-05). Nel cassetto la scheda della copia ha il segno accanto a «Oggi» e le altre schede non si spostano (a5-08, C12). Una domanda nuova nella copia funziona (a5-10). Rinominata dal cassetto in «Ramo rinominato di prova» (a5-12…14, C13): il segno resta sulla scheda e nella barra, e la descrizione dice ancora «Continuata da «Prima domanda di prova sulla migrazione»» (a5-15). Note N-E (Indietro esce dall'app) e N-I. |
| 4 | **B7**, la temporanea | **FALLITO** (D-3) | Chat temporanea dal «+» (occhio sbarrato), una domanda, poi Condividi (b7-05): il sistema apre la configurazione di Quick Share, chiusa con Indietro e senza scegliere app. A quel punto `cache/fluid-share/chat-5b3489a5…/Domanda temporanea B7.md` c'è (`log\b7-share-prima.txt`). Poi ⋯ e «Nuova chat da qui» (b7-07…09). La copia è temporanea, con l'occhio sbarrato e il segno del ramo **spento**, perché l'originale temporanea è già stata cancellata («La chat di partenza è stata cancellata.»). `fluid-share` è vuota (`log\b7-share-dopo-copia.txt`). Lasciata la copia per un'altra chat, nel database restano solo le chat 1, 2, 3 e 5: le temporanee 6 e 7 non ci sono più, e `integrity_check` è `ok` (`log\b7-db.txt`). **Fallisce** perché il sottotitolo «Temporanea · Continuata da …» non si vede (D-3), e il titolo si riduce a «Do…». |
| 5 | **B7b**, TalkBack sul ramo | **FALLITO** (D-3); parlato **NV** | L'albero accessibile l'ho letto con e senza TalkBack (`log\snap-a5-barra.json`, `snap-b2-orfana.json`, `snap-b7b-orfana.json`; TalkBack acceso, b7b-03). **Il titolo** è solo un `TextView` «Domanda B2 senza allegato»: non c'è un nodo né un testo «‹titolo›, continuata da ‹nome›» (**FALLITO**, D-3). **Il tasto del ramo** dice «Continuata da «Prima domanda di prova sulla migrazione»: apri la chat di partenza» (**PASS**). **A originale cancellata**: «Continuata da «Domanda B2 senza allegato». La chat di partenza è stata cancellata.», con `enabled=false` (**PASS**). **Il parlato vero**: non si sente, e i gesti di `agent-device` non passano da TalkBack (**NV**). |
| 6 | Condividi della copia | **PASS** | Dalla copia B2, a originale cancellata: Condividi, poi Indietro. Il file `Domanda B2 senza allegato.md` (`log\p6-copia.md`) ha in testa «Continuata da «Domanda B2 senza allegato»» e solo la versione mostrata (2/2). |
| 7 | Ricontrolli del giro 1 | **PASS** | **D-1.** Avvio a freddo (`--relaunch`), con la voce mai usata dall'accensione dell'emulatore. «Leggi» sulla prima risposta: `AriaVoce` dà `inizio risposta=29 frasi=1` alle 03:57:27.158 e `fine` alle 03:57:36.905. Il tasto torna «Leggi ad alta voce» (d1-03). Visto 1 volta su 1. **D-2.** Il foglio «Seleziona testo» ha margini di circa 16 dp; «Copia tutto» e «Chiudi» stanno sopra la barra dei gesti; scorre fino alla fine al 100 % (p7-07…09) e al 200 % con densità 560 (p7-11, p7-12); resta aperto girando in orizzontale (p7-10). Nota N-H. **Risposta fermata** (`lungo`, poi Ferma dopo 1,5 s): «Copia» incollato nel campo dà 2.448 caratteri, con `[[` 0 volte e `impostazioni:` 0 volte; la fine è «…perche' il co» (`log\p7-incolla-fermata.txt`). Il foglio «Seleziona testo» della fermata non ha `[[` nell'albero. Limite: lo Stop è caduto prima del marcatore in coda (`[[impostazioni:chiavi]]`), quindi il marcatore tagliato non è stato messo alla prova sul dispositivo. Sulla fermata il menu non offre «Nuova chat da qui», com'è giusto. **Lo scorrimento dal testo**: video `video\scorrimento-dal-testo.mp4`, con 3 colpi in giù, 3 in su e 2 trascinamenti lenti, tutti partiti dal testo della risposta. Nei fogli fotogramma per fotogramma (`video\fogli\swipe1.png`, `swipe4.png`, `pan1.png`) il testo segue il dito senza salti né ritorni, e nessun tocco apre la riga. Il primo video (`video\scartato-fuori-app.mp4`) è da scartare: vedi «Incidenti». |
| 8 | Regressioni | **PASS** | La riga delle azioni, Copia · Leggi · Rigenera ▾ · Condividi · ⋯, e il menu di Rigenera con le cinque voci (b2-28, r8-03). La barra di scrittura: senza fuoco il microfono sta nel suo cerchio, col fuoco va dentro il campo con l'anello (r-05). Conversazioni a pagina intera, a schede (a5-08). Il menu «+» ha Fotocamera, Foto, File, Strumenti, Nuova conversazione e Nuova chat temporanea (m09, b2-01). Il riprovo (`limite`) mostra «Groq ha raggiunto il limite al minuto.» e «Riprovo fra 1 min 11 s · Annulla» (r-01). Sono uscito con Conversazioni e Home alle 04:05:42 (emulatore); dopo la scadenza (verso le 04:06:34), fino alle 04:07:02, nessuna riga `Copione` né `AriaHaptics`. Riaperta l'app, la chat ha Riprova e Dettagli, senza conto, e non parte niente (r-03, r-04). |
| 9 | Variante prova (R8) | **PASS** | `install -r` sopra la debug: i dati restano (nessun onboarding). Avvio a freddo (r8-01), copione `varianti`, una domanda, «Più breve» (2/2, «Versione: più breve», r8-04), poi «Nuova chat da qui» dalla pressione lunga (copia col segno, solo la versione mostrata, r8-06). Infine Condividi, Quick Share e Indietro (r8-08, r8-09). Nessun crash. |

**Registri.** Il registro continuo è `log\logcat-sessione.txt`: 133.901 righe, dall'accensione delle 03:37 al mio spegnimento, mai con `-c`. Le righe di `Copione`, `AriaVoce` e `AriaHaptics` sono in `log\registri-copione-voce-aptica.txt`.
- Nessun `FATAL EXCEPTION`, `am_crash`, `ANR in` o `am_anr`, né con la debug né con la prova. Anche il buffer `crash` è vuoto.
- Il testo delle chat non è nei registri. Ho cercato 20 frasi, fra domande, risposte, titoli, «Continuata da», «riparti da qui» e «Versione: pi»: 0 righe, escluse quelle di `adbd` coi miei comandi. L'unica riga col nome dell'immagine è di `MediaProvider` del sistema (l'apertura del file dal selettore), non di PampAI.

## Difetti

| ID | Classe | Dove | Cosa | Catture |
|---|---|---|---|---|
| D-3 | **medio** (decisioni D-6 e B7b non rispettate) | La barra della chat di un ramo (`F/chat/ChatRoute.kt:412–414`) e il sottotitolo agganciato di `FluidScreen` | **«Continuata da ‹nome›» non compare.** Il sottotitolo passato con `title(Inline, subtitle = chatSubtitle(…))` non si vede né sotto il titolo né altrove, e non c'è nemmeno nell'albero accessibile. Vale anche per «Temporanea · Continuata da …». Il confronto con la cattura della `.6b2` (`qa\shots\92-temporanea.png`) mostra che neanche «Temporanea» si vedeva. Conseguenze: TalkBack non può leggere «‹titolo›, continuata da ‹nome›»; sul telefono il titolo si riduce a «Prima do…» o «Do…» ed è disegnato in alto nella riga, come se il posto del sottotitolo fosse tenuto ma vuoto. Il nome di partenza si legge solo nella descrizione del tasto del ramo e nel cassetto. Causa probabile, letta dal codice: l'engine mostra il sottotitolo agganciato «mentre il titolo si aggancia» (`engine-ui/…/ui/fluid/FluidScreen.kt:2552`, `subtitle = toolbar?.subtitle?.takeIf { dockedSubtitleShown }` a `:2591`), e nella chat il titolo `Inline` non si aggancia mai. Da guardare con l'engine: è la nota del § 10.9 del report, il titolo e il sottotitolo che `FluidToolbar` non sa leggere come una frase sola. | `shots\a5-04-barra.png`, `a5-04b-confronto-barra.png`, `b7-09-copia-barra.png`, `b2-19-copia.png` |
| N-E | nota (d'uso) | Il segno del ramo e Indietro | Aperta la chat di partenza col segno del ramo, Indietro esce dall'app (al launcher) invece di tornare alla copia. Il brief (A5: «apre l'originale, e indietro») non dice dove si torna. | `shots\a5-05-segno-apre.png`, `a5-06-indietro.png` |
| N-F | nota | Allegato dal selettore «Foto» | L'immagine allegata si mostra «234.png» (l'id del selettore di sistema), non col suo nome `prova-6b2bis-immagine.png`. | `shots\b2-06-nel-campo.png` |
| N-G | nota (limite del banco) | Allegare un'immagine col servizio finto | Con la sola chiave finta di Groq nessun modello legge le immagini: l'invio apre «Queste immagini richiedono una scelta» con «Nessun modello disponibile per le immagini». Per provare B2 con un'immagine serve un copione che finga anche un servizio con la vista, oppure un file non immagine scelto da un selettore pulito. | `shots\b2-07-due-domande.png`, `b2-09-visivo.png` |
| N-H | nota visiva | Il foglio «Seleziona testo» al 200 % | «Copia tutto» va su due righe, e il tasto è più alto di «Chiudi» accanto. | `shots\p7-12-foglio-200-fondo.png` |
| N-I | nota visiva minore | La scheda del ramo nel cassetto | Il titolo della scheda della copia sta circa 6 px più in basso di quello della scheda accanto, per l'icona nella riga della data. Le altre schede non si spostano. | `shots\a5-08-C12-cassetto.png` |

Non sono difetti dell'app:
- la configurazione di Quick Share che il sistema dell'emulatore mette davanti al selettore (b7-05, p6-02, r8-08): l'ha aperta Android, chiusa sempre con Indietro;
- la card «Un consiglio» sui modelli (a5-07), che è una funzione che c'era già.

## Analisi visiva

Ho guardato le 122 catture sui sei fogli di sintesi (`shots\fogli\foglio-1..6.png`) e le più importanti a grandezza piena, insieme ai fogli dei video in `video\fogli\`. L'analisi con Neon non è stata fatta.
- **Onboarding e consenso** (m01–m07): puliti, con gli accenti giusti.
- **La barra del ramo** (a5-04, b2-19, b7-09, r8-09): il segno è un tasto rotondo come l'occhio. Nella temporanea occhio e segno stanno in una capsula sola, e il segno spento è grigio chiaro. Manca il sottotitolo e il titolo è molto tagliato (D-3).
- **Cassetto a schede** (a5-08, a5-14, b2-21, b2-24): il segno è piccolo e grigio accanto a «Oggi», leggibile; N-I.
- **Menu**, cioè ⋯, pressione lunga, Rigenera, «+» e la riga del cassetto (a5-02, b2-18, b2-28, m09, a5-12): sono quelli dell'engine, con sfondo sfocato e voci intere. «Nuova chat da qui» ha la sua icona.
- **Notifica** «Nuova chat: riparti da qui.» (a5-03): copre la barra per circa 3 s, poi sparisce.
- **Foglio «Seleziona testo»** (p7-07…12): ha i margini, scorre, e i tasti stanno sopra la barra dei gesti; N-H.
- **Errore e riprovo** (r-01, r-04): come nella `.6b2`.
- **Foglio della scelta per le immagini** (b2-07…10): chiaro. Con un testo nel campo di ricerca dice «Nessun modello trovato», e la bozza resta nel campo.

## Incidenti durante il collaudo

- **Il selettore del modello aperto per sbaglio.** Un tocco su un riferimento vecchio ha aperto il selettore del modello (m18), chiuso con Indietro. Da lì ho toccato sempre per etichetta, rileggendo l'albero (`log\tap.sh`).
- **Il testo nel foglio delle immagini.** Il mio script ha scritto «Seconda domanda B2» nel campo di ricerca del foglio, che si era aperto da solo. L'ho svuotato con «Cancella».
- **Il primo video, fuori dall'app.** Prima del primo video ho premuto Indietro, che ha chiuso PampAI. I colpi sono finiti sul launcher: hanno aperto la tendina delle notifiche e l'elenco delle app, senza nessun tocco (p7-17). Il video è salvato come `video\scartato-fuori-app.mp4` e non conta. Riaperta PampAI, ho rifatto il video.
- **Il lucchetto.** L'ho preso alle 04:37:00, dopo l'attesa (lo teneva `f56-g1-passob`, dalle 03:37). Il lavoro è durato 35 minuti, quindi non è servito rinfrescarlo.

## Ripristino

Verificato alla fine:
- copione `spento` («il servizio torna quello vero; chiave finta tolta»);
- TalkBack spento subito dopo B7b: `enabled_accessibility_services` null, `accessibility_enabled` 0, nessun servizio collegato;
- impostazioni come all'inizio: `log\impostazioni-prima.txt` e `log\impostazioni-dopo.txt` sono **identici** (testo 1.0, densità 420, 1080x2400, tema chiaro, rotazione 1/0, animazioni 1,1,1, vibrazione 1, accessibilità null/0, Gboard LatinIME, `show_ime_with_hard_keyboard` 0, gesti 2, nessun pacchetto `dev.pampa`);
- `prova-6b2bis-immagine.png` e `prova-6b2bis-nota.txt` cancellati da `Download`, che è di nuovo vuota come all'inizio. Rifatta la scansione dei media: nessuna immagine nell'indice;
- `adb -s emulator-5554 uninstall --user 0 dev.pampa.pampai.debug`: Success, e `pm list packages --user 0 dev.pampa` è vuoto. La v15 non è rimasta installata;
- `device_close` (local / emulator-5554) fatto;
- emulatore spento con `adb -s emulator-5554 emu kill`, dopo un avvio con `-no-snapshot-save`; nessun processo `emulator` o `qemu` rimasto;
- lucchetto rilasciato alle 05:11 (`-Release -Name pampai-6b2bis-qa`: «rilasciato»; `-Status`: «libero»);
- `git status` della repo e della copia di lavoro: nessun cambio mio. Nella repo restano solo i due file non tracciati che c'erano già.
