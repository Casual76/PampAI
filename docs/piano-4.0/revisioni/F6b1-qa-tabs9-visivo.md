# F12.pampai.6b1 · Collaudo visivo sul Galaxy Tab S9

- **Dispositivo:** Galaxy Tab S9, 1600×2560, densità 340 (circa 2,1 px per dp), Android 17, tema chiaro, italiano.
- **Materiale:** `D:\pampai-build\f12-6b1\qa-screens\`. Ci sono le catture C1–C13 con le varianti C1b, C2b, C4b, C5a, C6b, C7b, C8b, C9b, C11b e C13b, il video `V1-lungo-rigenera.mp4` (52,8 s, frequenza variabile fino a 120 Hz), i registri `aptica-*.txt` e `framestats-passo1.txt`. Il codice è `a8fae85` (debug); C13 e C13b vengono dalla `prova` con R8.
- **Riferimenti:** il brief `F6b1-brief.md` (§§ 1–7, §§ 10–11), il copione `qa/copione-tabs9.md`, il § 11.4 di `F6b1-report.md` e il verbale del collaudo `revisioni/F6b1-qa-tabs9.md`.
- **Metodo:** ho guardato le immagini e i fotogrammi del video. Il contrasto l'ho misurato sui pixel: per ogni testo ho preso il colore più scuro e il fondo mediano. Le misure in dp sono calcolate dai pixel. Ho estratto i fotogrammi del video con `ffmpeg`, tutti quelli registrati intorno a «Rigenera» e alla freccia ‹, cioè uno ogni 8–17 ms quando lo schermo cambia. Li trovi in `qa-screens\V1-frames\` (`rigenera\`, `freccia\`, `marcatore\`, `tl\` e i fogli `sheet-*.png`).
- **Gravità:** **bloccante** = rompe la .6b1 o all'utente sembra rotta; **da correggere** = si vede ma non rompe nulla; **nota** = dettaglio piccolo.

---

## C1 e C1b · La chat appena aperta

**Cosa si vede.** La chat «Ciao Aria, come sta il girasole?» si apre in fondo, sulla fine della risposta lunga: «Fine della risposta lunga di prova.», il chip «Impostazioni · chiavi», le tre azioni (copia, condividi, rigenera) e sotto il campo con «Chiedi ad Aria…», «+», «Qwen 3.8 27B», la freccia, un cerchio vuoto e il microfono. C1b, presa 2 s dopo, è identica a C1 byte per byte.

**Cosa va bene.**
- **G1 è chiuso.** La barra ha i due tasti rotondi di vetro: il menu a sinistra e la matita della nuova chat a destra, come le altre pagine. Il titolo è piccolo, in grassetto e centrato, su una riga sola. Sotto la barra il testo che scorre si sfoca come sul vetro.
- **Il chip dice «Qwen 3.8 27B»**, non `groq / qwen/qwen3.8-27b`.
- La lista si apre in fondo e il campo c'è: non si vede la cima della conversazione.
- Il margine del testo è di 33 px (16 dp) a sinistra e a destra.

**Difetti.**
- **nota** — Il cerchio grigio vuoto accanto al microfono (C1 e tutte le altre catture) non dice cosa sia: sembra un tasto spento o un caricamento fermo. È del campo → `.6c`.
- **nota** — C1 non mostra né una bolla della domanda né la matita: la chat è aperta in fondo a una risposta lunga. Le bolle si vedono da C3 in poi.
- **non verificato** — I primi uno o due fotogrammi all'apertura (§ 1.5). C1 e C1b sono catture ferme, quindi non si sa se il campo sparisce per un attimo.

## C2 e C2b · A metà risposta, e dopo il dito

**Cosa si vede.** C2: l'elenco a punti viola, la tabella «Prova / Cosa si guarda / Quanto», il blocco «kotlin» con «copia» e il «Paragrafo 1» che sta arrivando e sfuma da sinistra a destra. Il campo dice «Intanto scrivi la prossima…» e ha il tasto Stop. C2b: dopo il dito la lista resta ferma sui paragrafi 1–7, il campo è tornato a «Chiedi ad Aria…» con il microfono, e il resto della risposta passa sotto il campo, sfocato.

**Cosa va bene.**
- **Il testo arriva morbido:** le ultime righe del codice e del paragrafo sfumano, senza salti. L'elenco è già un elenco e la tabella ha le colonne allineate.
- **Nessun `[[`.**
- **Il seguito si ferma col dito e non torna giù da solo** (C2b, e nel video dai 7 ai 32 s la vista non si muove mentre la risposta finisce sotto).
- La tabella e il blocco di codice hanno margini giusti e il loro fondo leggero.

**Difetti.**
- **da correggere** — In C2b, fra il bordo basso del campo (y ≈ 1645) e la tastiera (y ≈ 1665) c'è una striscia di circa 20 px in cui il «Paragrafo 9…» si vede nitido e tagliato a metà. Si vede anche in C3 (la «}» del codice). Il campo non tocca la tastiera e la lista resta visibile sotto di lui. Il campo è della `.6c`, ma l'ancoraggio nell'`overlay` con il suo `imePadding` è nuovo della .6b1 (§ 1.4): va confrontato con `main` per capire se il difetto c'era già.
- **nota** — In C2 la riga «la tabella si forma riga per riga…» passa sotto il titolo ed è ancora quasi leggibile per 20–30 px sotto la barra. Il bordo sfocato della barra è corto. Non copre il titolo.

## C3 · A risposta finita, col blocco «Ci ho lavorato» aperto

**Cosa si vede.** La bolla «Ciao Aria, come sta il girasole?» a destra. Sotto «Ci ho lavorato 6 s ⌃», aperto, con un passo solo, «Frullo le idee…». Poi il titolo «Una risposta lunga di prova», il paragrafo, l'elenco e la tabella.

**Cosa va bene.**
- **«Ci ho lavorato 6 s»** c'è e si apre sui passi.
- Il grigio di «Ci ho lavorato» è (104,104,110) sul fondo lilla (239,235,246): **4,7:1**, sufficiente.
- La bolla ha il testo quasi nero sul lilla: 14:1.

**Difetti.**
- **da correggere** — Nel blocco chiuso di una risposta finita, l'unico passo dice «Frullo le idee…», al presente e con i puntini, come se Aria stesse ancora lavorando. Accanto non ci sono né icona né glifo. A risposta finita i passi dovrebbero leggersi come fatti, o almeno senza «…». Il brief (§ 4.2) ricostruisce i passi dal `Run`: la frase viene dall'engine (`AiStatusPhrases`), quindi va segnalata all'engine. → `.6b1` o engine.
- **nota** — Questa è la prima domanda, quindi qui la matita non c'è: è giusto, sta solo sull'ultima.

## C4 e C4b · L'interruttore «Vibrazione mentre scrive»

**Cosa si vede.** Impostazioni › «Voce e assistente». La riga «Vibrazione mentre scrive · Un tocco leggero mentre arriva la risposta e quando Aria aspetta un servizio.» ha l'interruttore acceso in C4 (Auto, con «Riduci animazioni» spento) e spento in C4b.

**Cosa va bene.**
- **La riga è coerente con la chat.** Il sottotitolo nomina le attese, come vuole il § 7.5, e l'interruttore mostra lo stato effettivo. Il nome «Aria» è giusto.
- Il sottotitolo grigio sul bianco della scheda fa 5,2:1.

**Difetti.**
- **nota** — Dall'app non si torna ad «Auto»: ci sono solo Acceso e Spento (§ 7.4, tre stati salvati e due visibili). Il collaudo lo segnala. Va bene per la .6b1. La `.9` deve decidere come si torna ad «Auto».
- **da correggere (non della .6b1)** — Nella riga «Testo e screenshot dallo schermo» ci sono gli apostrofi al posto degli accenti: «cosi' Aria puo' leggere cosa c'e' sotto». → `.9`.
- **nota** — «Impostazioni > App > App predefinite» usa «>»: meglio «›» o «Impostazioni, poi App…». → `.9`.

## C5a e C5 · La riga di stato durante l'attesa breve

**Cosa si vede.** La domanda «Il mulino a vento gira anche di notte?» (C5a, interruttore spento) ed «E il mulino ad acqua invece?» (C5, acceso). Sotto la bolla c'è la matita. Poi la riga di stato con la Perla, l'orologio viola e, in C5, «Groq ha raggiunto il limite: riprovo fra 19 s ⌄».

**Cosa va bene.**
- **La matita è sotto la bolla, a destra** (G2 chiuso), e c'è solo sull'ultima domanda.
- **Il fumetto è 22/22/22/6.** Ingrandendo la bolla di C5 si vedono tre angoli tondi pieni e l'angolo in basso a destra stretto, cioè il beccuccio dal lato di chi parla. Il vetro ha il bordo chiaro e la tinta lilla. Il testo fa 14:1.
- **La frase di stato è di PampAI** e nomina il servizio, come vuole C3. Il grigio fa 4,7:1.
- **C'è una sola Perla animata**, e i due segni accanto (la Perla e l'orologio) si distinguono bene.
- Mentre Aria lavora, il tasto «rigenera» della risposta prima è spento (grigio chiaro): è giusto.

**Difetti.**
- **da correggere** — **In C5a la riga di stato è vuota:** si vedono la Perla, l'orologio e la freccia ⌄ già al suo posto (x ≈ 748, come in C5), ma niente testo. Lo stesso succede nel video a ogni partenza: da 39,658 s a circa 39,85 s la riga ha la Perla, l'icona e la freccia senza parole. La freccia salta da x ≈ 220 a x ≈ 172 (scala 800) quando cambia la frase ancora invisibile. L'icona passa da ✦ alla lente e torna a ✦ in 100 ms (fotogramma 39,758). Il testo compare sfumando solo dopo circa 250 ms, come se la riga usasse il ritardo dell'arrivo della risposta (`lagMillis` 250). L'effetto è una riga che lampeggia vuota e una freccia che si muove da sola. **Da verificare con un video di 5 s durante «riprovo fra N s»:** se la riga si svuota a ogni secondo del conto, diventa **bloccante**. In C5 il testo a 19 s si vede, quindi probabilmente succede solo al cambio di fase. → `.6b1` (§ 4.1).
- **nota** — La Perla sta circa 14 px (7 dp) più in alto del centro della riga e dell'orologio (si vede ingrandendo C5): non è allineata al testo. → `.6b1`.
- **nota** — La matita sotto la bolla rientra di circa 35 px (16 dp) dal bordo destro della bolla: sta sul filo del testo, non dell'angolo. Si legge comunque come «della bolla». → `.6b3`.

## C6 e C6b · Il riprovo da solo: conto appena partito e a 38 s

**Cosa si vede.** Sotto «Quanto pesa una macina da mulino?» c'è la frase rossa «Groq ha raggiunto il limite al minuto.». Sotto ancora «Riprovo fra 1 min 14 s» in viola e il tasto «× Annulla», poi «⟳ Riprova» e «ⓘ Dettagli». In C6b il conto dice «Riprovo fra 38 s».

**Cosa va bene.**
- **La frase non ha il numero** e non cambia quando parte il conto (C6 e C6b uguali).
- **Il conto dice «1 min 14 s»** e scende.
- Contrasti: il rosso (215,0,21) sul lilla fa 4,7:1, il viola del conto (157,43,214) 4,9:1, «Annulla» sul tasto 14:1.

**Difetti.**
- **da correggere** — **«Annulla» si sposta mentre il conto scende.** Con «1 min 14 s» il tasto parte a x ≈ 340, con «38 s» a x ≈ 266: salta di circa 75 px (35 dp) a sinistra quando il conto passa sotto il minuto. Chi sta per toccarlo se lo vede scappare. Si può dare al conto una larghezza fissa con cifre tabulari, o mettere «Annulla» prima del conto. → `.6b1` (§ 6.3).
- **nota** — Sotto una risposta fallita ci sono due file di tasti («Annulla», poi «Riprova» e «Dettagli»), con quattro elementi uno sopra l'altro. Toccare «Riprova» mentre il conto gira va bene (ferma il conto), ma la gerarchia è confusa. → `.6b2`.

## C7 e C7b · Dopo Home e ritorno, poi «Riprova»

**Cosa si vede.** C7: il conto non c'è più, la frase è uguale e restano «Riprova» e «Dettagli». C7b: dopo «Riprova» la risposta nuova è «Risposta di prova dopo il limite…», con sopra «Ci ho lavorato meno di un secondo ⌄» e sotto «‹ 2/2 ›», copia, condividi e rigenera.

**Cosa va bene.**
- **Dopo il ritorno non c'è un'attesa falsa.**
- **Le frecce delle versioni** stanno nella riga delle azioni; «›» è spenta e «2/2» fa 4,8:1.

**Difetti.**
- **da correggere** — **«Ci ho lavorato meno di un secondo»** sopra una risposta rifatta al volo, senza strumenti né ragionamento. Il brief (§ 4.2) dice che quando non c'è niente da raccontare il posto resta vuoto. La frase suona anche strana. In C8b si vede la stessa frase dopo un'attesa di 75 s, e lì è proprio fuorviante. → `.6b1`.

## C8 e C8b · Dopo «Annulla», e il conto arrivato a zero

**Cosa si vede.** C8: dopo «Annulla» la frase è uguale e restano «Riprova» e «Dettagli». C8b (`prova`): una chat nuova, «Raccontami ancora del mulino e della lanterna.». Il conto è arrivato a zero: la risposta «2/2» è arrivata da sola, con sopra «Ci ho lavorato meno di un secondo» e sotto la scheda «✦ Un consiglio · Aria usa i modelli che ha scelto lei. Vuoi scegliere tu come risponde: svelta, equilibrata o accurata?» con «✓ Scegli» e «× No, grazie».

**Cosa va bene.**
- **Dopo «Annulla» la frase resta senza numero.**
- **Il riprovo da solo funziona:** la versione 2/2 c'è.
- L'italiano della scheda è buono e «lei» per Aria è coerente. Il titolo viola «Un consiglio» fa 5,0:1.

**Difetti.**
- **da correggere** — **La scheda del consiglio compare sotto ogni risposta nuova.** È in C13 (14:35, sotto la risposta lunga), in C13b (14:36, sotto la risposta dopo il limite, mentre la risposta lunga non l'ha più) e in C8b (14:38, sotto un'altra risposta ancora). Il brief (§ 5.2) dice «mostrato una volta»: `tipShown = true` alla prima comparsa. Qui invece segue l'ultima risposta per almeno tre minuti, attraverso tre domande e un riavvio della `prova`. Può darsi che la scheda resti per tutta la sessione finché non si tocca un tasto, ma allora va scritto. → `.6b1` (§ 5.2).
- **nota** — La scheda sta tra il testo e la riga delle azioni, a soli 12–15 px dal testo (C8b, C13b) o dal chip (C13). Altrove fra i blocchi ci sono 40–60 px. → `.6b2`.
- **nota** — «Ci ho lavorato meno di un secondo» dopo 75 s di attesa: vedi C7b.

## C9 e C9b · Il limite del giorno, e «Apri le chiavi»

**Cosa si vede.** C9: «Hai finito le domande gratuite di oggi con Groq. Tornano fra circa 7 min. Puoi aspettare, o aggiungere la chiave di un altro servizio.», in rosso su due righe, con «🔑 Apri le chiavi». Sotto, mezzi nascosti dietro il campo, ci sono altri due tasti sfocati. C9b: «Chiavi e privacy» con Groq aperto («Chiave verificata il 10/12/26»).

**Cosa va bene.**
- **La frase è quella del § 11.4**, con il tempo che il servizio dice.
- **«Apri le chiavi» apre le chiavi** e c'è un tasto solo (nel copione c'è una sola chiave, quindi «Usa ‹servizio›» giustamente non compare).

**Difetti.**
- **da correggere** — **L'ultima fila di tasti resta sotto il campo.** In C9 i tasti «Riprova» e «Dettagli» dell'ultima risposta si vedono solo sfocati dietro il vetro del campo. Lo stesso succede in C10 e in C12, dove la fila è tagliata a metà dal bordo del campo. Succede ogni volta che sotto la frase ci sono **due** file di tasti. Con una fila sola (C11) il fondo è giusto, con circa 130 px liberi. Il seguito del fondo si ferma prima che compaia la seconda fila, oppure il fondo della lista non la conta. È il punto del § 1.5 («nessuno l'ha ancora provato dentro `FluidScreen`»). → `.6b1` (§§ 1.4–1.5).
- **nota** — Un paragrafo intero in rosso pesa molto. Il rosso fa 4,7:1, quindi si legge, ma tre righe rosse sembrano un allarme. Meglio la frase in grigio scuro con un segno rosso. → `.6b2`.
- **nota (C9b)** — «Rimuovi» ha lo stesso viola di «Chiudi» e «Come si fa», anche se è un'azione che distrugge. → `.9`.

## C10 · La chiave rifiutata

**Cosa si vede.** «Groq ha rifiutato la chiave: forse è scaduta o è stata tolta.» con «Apri le chiavi» e, sotto, «Riprova» e «Dettagli», tagliati dal campo.

**Cosa va bene.**
- **La frase e il tasto sono giusti** e c'è un solo colpo `Error` nel registro.

**Difetti.**
- **da correggere** — **La frase del limite del giorno cambia da sola.** La stessa risposta a «Quante pale ha un mulino?» in C9 diceva «Tornano fra circa 7 min.», mentre in C10, 30 s dopo, dice «Tornano più tardi, di solito domani.». Le due informazioni si contraddicono. Il motivo è probabilmente che il messaggio salvato (`Run.failure`, `FailureDetail`) non porta `retryAfterSec`, quindi quando la risposta passa da viva a salvata la frase perde il tempo (§ 6.1, «Da dove vengono i dati»). O si salva il tempo, o si usa la frase senza tempo anche da viva. → `.6b1`.
- **da correggere** — La fila «Riprova · Dettagli» è tagliata dal campo (vedi C9).
- **da correggere** — **«Riprova» non serve con una chiave rifiutata né col limite del giorno:** rifà la stessa domanda con la stessa chiave e fallisce di nuovo. Il brief dà a questi casi un tasto solo («Apri le chiavi»). In più i tasti stanno su due file anche se c'è posto su una. → `.6b2` (azioni).

## C11 e C11b · Senza rete, e dopo «Riprova»

**Cosa si vede.** «Niente rete: controlla la connessione. La domanda resta qui.» con «Riprova» e «Dettagli». In C11b, dopo «Riprova», la seconda versione fallisce allo stesso modo e la riga diventa «‹ 2/2 › Riprova Dettagli».

**Cosa va bene.**
- **La frase e i tasti sono giusti.** C'è una fila sola e il fondo della lista è giusto.
- Le frecce delle versioni stanno sulla stessa riga dei tasti, ben allineate.

**Difetti.**
- **nota** — In C11 e C11b la bolla «Quante pale ha un mulino?» passa sotto la barra a destra del titolo, sfocata e lilla. Il titolo resta leggibile.

## C12 · Senza chiave

**Cosa si vede.** «Nessuna chiave verificata: aggiungine una nelle impostazioni.» con «Apri le chiavi» e, sotto, «Riprova» e «Dettagli» tagliati dal campo.

**Cosa va bene.**
- **La frase è quella della tabella** e c'è il tasto «Apri le chiavi».

**Difetti.**
- **da correggere** — La fila tagliata dal campo e «Riprova» che non serve: come in C9 e C10.

## C13 e C13b · La `prova` con R8

**Cosa si vede.** È la stessa pagina della debug: la risposta lunga con il chip, la scheda del consiglio e le azioni (C13). Poi «Il girasole ha bisogno di sole?», «Ci ho lavorato 21 s» e la risposta dopo il limite (C13b).

**Cosa va bene.**
- **R8 non ha cambiato niente di visibile:** testi, icone, vetri e il chip «Qwen 3.8 27B» sono uguali.
- Il titolo lungo «Raccontami ancora del mulino e della lanterna.» sta su una riga fra i due tasti, senza toccarli.

**Difetti.**
- **da correggere** — La scheda del consiglio si sposta sotto ogni risposta nuova: vedi C8b.

---

## Il video V1: «Rigenera» e la prima freccia, fotogramma per fotogramma

**La linea del tempo** (un fotogramma al secondo, `sheet-timeline.png`). Da 0 a 3 s si scrive e si manda «Raccontami una cosa lunga sul mulino, per favore.». Da 3 a 6 s la risposta arriva. A 6,7 s c'è il dito: la vista si ferma e resta ferma fino a 32 s. Da 33 a 35 s si scorre in fondo. Verso 39,5 s c'è «Rigenera». Da 40 a 45 s arriva la seconda versione. Verso 49,6 s c'è la freccia ‹. La registrazione salva un fotogramma solo quando lo schermo cambia, quindi un «buco» fra due fotogrammi vuol dire che lo schermo è rimasto fermo.

> Gli istanti del file `gesture-telemetry.json` sono avanti di circa 0,9 s rispetto al video: il tocco su «Rigenera» segnato a 40,361 s si vede a circa 39,47 s, e la freccia segnata a 50,487 s a circa 49,6 s.

### «Rigenera»: **taglio netto, PASS**

| Tempo | Cosa si vede |
|---|---|
| 39,227 | La vecchia risposta intera (paragrafi 6–10, «Fine della risposta lunga di prova», chip, azioni). Schermo fermo da 0,24 s. |
| 39,467–39,508 | Il tocco: nessun cambio visibile. |
| 39,533 | Il tasto «rigenera» si spegne, il campo passa a «Intanto scrivi la prossima…» con Stop. **La vecchia risposta è ancora tutta lì.** |
| 39,558–39,592 | Uguale. La scurezza media dello schermo resta ferma (46,24–46,26 in alto, 32,63–32,66 in basso): **nessuna dissolvenza**. |
| *(39,592 → 39,658: nessun fotogramma, lo schermo non cambia)* | |
| **39,658** | **La vecchia risposta non c'è più, in un colpo.** La lista sale di circa 440 px: si vedono la fine della risposta precedente, la bolla «Raccontami una cosa lunga…», la matita e la riga di stato nuova (Perla, ✦, ⌄) **vuota**. La scurezza in basso salta da 32,66 a 22,21 in un fotogramma. |
| 39,675–39,850 | La risposta nuova è vuota e la riga di stato è senza testo. L'icona passa da ✦ alla lente (39,758) e torna a ✦. La freccia ⌄ salta da x ≈ 220 a x ≈ 172 (39,792). |
| 39,875–39,917 | Compare, sfumando, «Scrivo la risposta». |
| 40,2 in poi | «Una risposta lunga di prova» arriva morbida. |

**Esito:** **mai le due risposte nello stesso fotogramma.** L'ultimo fotogramma con la vecchia è 39,592, il primo senza è 39,658, e fra i due non c'è nessun fotogramma intermedio. Fra il tocco e il taglio passano circa 190 ms, in cui la vecchia risposta resta ferma col tasto spento: è accettabile.

**Difetti visti qui.**
- **da correggere** — La riga di stato vuota per circa 250 ms, con l'icona che lampeggia e la freccia che salta (vedi C5a).
- **nota** — Nel fotogramma del taglio la lista salta di circa 440 px in un colpo (la risposta lunga sparisce e `revealLatest` porta in vista la domanda). È coerente col taglio voluto, ma lo sguardo perde il punto. → `.6b3` (scorrimento).

### La prima freccia ‹: **sfuma, PASS**

Le due versioni hanno lo stesso testo (lo stesso copione), quindi la dissolvenza non si vede come cambio di parole. Si vede però perché, mentre si incrociano, le due copie semitrasparenti dello stesso testo coprono meno. Ho misurato la scurezza media della zona del testo fotogramma per fotogramma:

| Tempo | Testo | Riga delle azioni | Contatore |
|---|---|---|---|
| 49,609–49,692 | 42,5 | 34,0 | 2/2 |
| 49,717 | 42,4 | 33,9 | 2/2 |
| 49,733 | 41,0 | 33,0 | 2/2 |
| 49,750 | 38,9 | 31,5 | 2/2 |
| **49,767–49,783** | **37,6** (minimo, −12 %) | **30,7** | 2/2 → **1/2** a 49,783 |
| 49,800 | 38,8 | 31,6 | 1/2 |
| 49,833 | 40,8 | 32,8 | 1/2 |
| 49,867 | 41,9 | 33,6 | 1/2 |
| 49,892–50,008 | 42,4–42,5 | 33,9–34,1 | 1/2 (fermo) |

**Esito:** **la freccia sfuma.** La dissolvenza dura circa 170–180 ms (da 49,717 a 49,892), con una curva simmetrica e il punto più chiaro a metà, come fa `fadeIn togetherWith fadeOut`. Niente salti di layout.

**Difetti visti qui.**
- **nota** — Il contatore «2/2 → 1/2» cambia di colpo a metà della dissolvenza invece di sfumare con il resto. Non disturba. → `.6b2`.

### L'arrivo del testo e il marcatore del chip (da 43,5 a 45,5 s)

- **Nessun `[[` in nessun fotogramma.** Il chip «Impostazioni · chiavi» compare già fatto.
- **nota** — **Il chip e la riga delle azioni (con «2/2») compaiono prima delle ultime parole.** A 45,10 s ci sono già, mentre il «Paragrafo 10» sta ancora arrivando e «Fine della risposta lunga di prova.» non c'è: resta un vuoto fra il testo e il chip, che si riempie fino a 45,43 s. Per circa 300 ms il chip sta sotto un buco. Succede perché lo stato `Done` arriva prima della fine dell'arrivo animato (`lagMillis` 250). Si potrebbero far comparire il chip e le azioni a testo finito. → `.6b2`.
- Il ritardo del testo non si può misurare dal video, perché non si vede quando arriva ogni pezzo. A occhio il testo sta sempre a una o due righe dalla fine dei dati: è coerente con 250 ms più la diffusione.

---

## I registri aptici e `framestats` (solo lettura)

### I tick per carattere (`aptica-passo1.txt`, `aptica-passo5-prova.txt`)

| Risposta | `FrequentTick` | Durata | Intervallo minimo | Massimo in 1 s | `ReplyReady` dopo l'ultimo tick |
|---|---|---|---|---|---|
| `lungo`, debug, prima versione | 54, tutti `Played` | 4,92 s | 83 ms | 12 | 55 ms |
| `lungo`, debug, «Rigenera» | 55, tutti `Played` | 4,86 s | 84 ms | 12 | 59 ms |
| `lungo`, `prova` R8 | 57, tutti `Played` | 4,88 s | 83 ms (due volte) | 12 | 4 ms |

- **Il tetto regge:** mai più di 12 tick in un secondo, con un intervallo medio di 87 ms e nessun `Merged` o `Dropped`. L'83 ms è un millisecondo sotto 84: è quasi certamente l'arrotondamento del registro (`t=` in ms interi), da tenere d'occhio.
- **Nessun `Tap` su «Rigenera»:** è giusto, `Confirm` è della `.6c`.
- **da verificare (non visivo)** — **Le risposte corte non hanno tick.** Con l'interruttore **acceso** (`aptica-passo2-acceso.txt`) e nella `prova` in Auto (secondo blocco di `aptica-passo5-prova.txt`), la risposta di `limite_breve` (circa 70 caratteri visibili) non ha nessun `FrequentTick`: `ReplyReady` arriva 33–66 ms dopo il `WaitTick` di ripresa. Il testo corto arriva in un pezzo solo, insieme a `Done`, e sembra che il ticker si fermi a `Done` invece di suonare i tick dovuti nei 250–450 ms dell'arrivo animato (§ 7.2: «finito di arrivare il testo, i tick si fermano entro mezzo secondo»). Quindi il passo «con Acceso i tick tornano» è provato solo per i `WaitTick`, non per i tick per carattere.

### Le attese, gli errori e la fine

- **Spento** (`passo2-spento`): `Tap`, poi `ReplyReady` dopo 20,4 s. Nessun `WaitTick` e nessun `FrequentTick`. **Giusto.**
- **Acceso** (`passo2-acceso`): `WaitTick` 267 ms dopo l'invio e `WaitTick` 20,01 s dopo, alla ripresa, poi `ReplyReady` 66 ms dopo. **Giusto:** due tick, nessuno al secondo.
- **Riprovo da solo con Home** (`passo3-home`): `Error`, poi `WaitTick` dopo 63 ms. Nessun tick durante il conto. Dopo il ritorno, «Riprova» a mano dà solo `ReplyReady`, che è giusto perché non è il riprovo da solo.
- **Annulla** (`passo3-annulla`): `Error` e `WaitTick` dopo 61 ms, poi nulla. **Giusto.**
- **Conto a zero** (`extra-riprovo-zero`): `Error`, `WaitTick` dopo 24 ms, `WaitTick` dopo 75,1 s, poi `ReplyReady`. **Giusto.**
- **nota** — `Error` e `WaitTick` a 24, 61 e 63 ms risultano **tutti e due `Played`**. Il brief (§ 7.5) si aspettava che sotto i 70 ms l'engine li fondesse (`Merged`), ma non succede. A 24 ms si sente comunque un colpo solo. La decisione D-4 (un colpo solo, quello d'errore) è già assegnata alla `.6b2`.
- **Errori** (`passo4`): limite del giorno, chiave e senza chiave danno un `Error` per domanda. Rete dà un `Error` alla domanda e un altro al «Riprova» (14:34:21), ed è giusto perché sono due fallimenti. **Giusto.**

### I fotogrammi (`framestats-passo1.txt`)

- **Riepilogo dei 640 fotogrammi** dal reset a dopo il dito: il 35,8 % è in ritardo; i percentili sono 20 ms (50°), 40 (90°), 46 (95°) e 65 (99°). La GPU fa 6 ms al 50° e 9 ms al 99°. Ci sono 227 «Slow UI thread», 225 «Slow issue draw commands» e 156 «Missed Vsync». Il budget a 120 Hz è di 8,3 ms.
- **I 120 fotogrammi con i dettagli** (`PROFILEDATA`) coprono solo gli ultimi 5,9 s, a risposta finita: sono un fotogramma ogni 500 ms con un intervallo di 16,7 ms. Lo schermo è sceso a 60 Hz e ridisegna solo per il cursore che lampeggia nel campo. Anche così, **un lampeggio del cursore costa 5,1 ms sul filo principale** (dall'input alla sincronizzazione, 50°) e **9,5 ms sul filo di disegno** (dalla sincronizzazione alla fine). Di questi, 4,5 ms servono a mandare i comandi alla GPU e 4,7 ms vanno da swap a fine fotogramma, mentre la sola GPU, dall'invio alla fine, richiede 9,2 ms. L'attesa dei buffer è nulla (0,01 ms).

**Ipotesi su da dove viene il tempo.** Non sono misure del momento dell'arrivo, che nei dettagli non c'è.
1. **Il filo di disegno pesa più della GPU.** Il numero di «Slow issue draw commands» (225) è quasi uguale a quello dei fotogrammi in ritardo (229), e mandare i comandi richiede circa 4,5 ms anche a riposo. Con la R36 la pagina ha diversi vetri che rifrangono la pila canvas + corpo: la barra con i due tasti rotondi, il campo e le bolle della domanda con la loro tinta. Ogni vetro è un passaggio di shader in più su una superficie di 1600×2560, e la pipeline è «Skia (OpenGL)», non Vulkan. Se basta il cursore a far ridisegnare tutta la pila, vuol dire che il campo nell'`overlay` è dentro il corpo che i vetri rifrangono: un lampeggio invalida i vetri. Da controllare, perché sarebbe un costo fisso su ogni fotogramma.
2. **Mentre il testo arriva pesa anche il filo principale** (227 «Slow UI thread»). L'arrivo carattere per carattere disegna ogni carattere con la sua trasparenza, quindi il testo non si può riusare da un fotogramma all'altro. In più una risposta di 4.000 caratteri con tabella e codice viene ricomposta e rimisurata a ogni pezzo. Con l'aurora accesa, le bolle ricampionano ogni 100 ms (§ 2.1).
3. Il collaudo dice «la GPU è leggera, il tempo è sul filo principale». Sono d'accordo a metà: la GPU in sé (6 ms) sta sotto il budget, ma il filo di disegno (circa 9,5 ms) no, e i due fili superano gli 8,3 ms insieme. **Proposta:** la stessa misura su `main`, e una con l'aurora spenta, per separare il costo dei vetri da quello del testo che arriva. → `.6b2`/`.6b3`, come già scritto nel collaudo.

---

## Difetti visivi in tutta l'app

| # | Difetto | Dove | Gravità | Sottofase |
|---|---|---|---|---|
| 1 | La riga di stato vuota per circa 250 ms al cambio di fase, con l'icona che lampeggia e la freccia ⌄ che salta. Se si ripete a ogni secondo del conto diventa bloccante. | C5a, V1 39,66–39,92 | da correggere | **.6b1** (§ 4.1) |
| 2 | L'ultima fila di tasti sotto il campo quando ci sono due file | C9, C10, C12 | da correggere | **.6b1** (§§ 1.4–1.5) |
| 3 | La frase del limite del giorno cambia da «fra circa 7 min» a «più tardi, di solito domani» | C9 → C10 | da correggere | **.6b1** (§ 6.1) |
| 4 | «Annulla» salta di circa 35 dp quando il conto passa sotto il minuto | C6 → C6b | da correggere | **.6b1** (§ 6.3) |
| 5 | La scheda del consiglio compare sotto ogni risposta nuova, non una volta sola | C13, C13b, C8b | da correggere | **.6b1** (§ 5.2) |
| 6 | «Ci ho lavorato meno di un secondo» quando non c'è niente da raccontare, anche dopo 75 s d'attesa | C7b, C8b, C9 | da correggere | **.6b1** (§ 4.2) |
| 7 | Il passo finito «Frullo le idee…» al presente, coi puntini e senza icona | C3 | da correggere | .6b1 / engine (`AiStatusPhrases`) |
| 8 | Una striscia di lista nitida fra il campo e la tastiera | C2b, C3 | da correggere | .6c (prima va confrontato con `main`) |
| 9 | «Riprova» anche con la chiave rifiutata, il limite del giorno e senza chiave; i tasti su due file | C9, C10, C12 | da correggere | .6b2 |
| 10 | Il chip e le azioni compaiono circa 300 ms prima delle ultime parole | V1 45,10–45,43 | nota | .6b2 |
| 11 | La scheda del consiglio attaccata al testo (12–15 px) | C8b, C13, C13b | nota | .6b2 |
| 12 | La frase d'errore lunga tutta in rosso | C9, C10 | nota | .6b2 |
| 13 | Il contatore delle versioni cambia di colpo dentro la dissolvenza | V1 49,78 | nota | .6b2 |
| 14 | Due matite sulla stessa pagina: la nuova chat in alto e «Modifica e rinvia» sotto la bolla | tutte | nota | .6b2 |
| 15 | Due file di tasti sotto il riprovo (Annulla, poi Riprova e Dettagli) | C6, C6b | nota | .6b2 |
| 16 | La lista salta di circa 440 px nel fotogramma del taglio di «Rigenera» | V1 39,658 | nota | .6b3 |
| 17 | La matita rientra di 16 dp dal bordo della bolla | C5 e seguenti | nota | .6b3 |
| 18 | Il bordo sfocato della barra è corto: il testo sotto il titolo resta quasi leggibile | C2 | nota | .6b3 |
| 19 | La Perla 7 dp più in alto della riga di stato | C5 | nota | .6b1 |
| 20 | Il cerchio grigio vuoto accanto al microfono | tutte le chat | nota | .6c |
| 21 | «cosi' / puo' / c'e'» con gli apostrofi al posto degli accenti | C4 | da correggere | .9 |
| 22 | Il percorso con «>» nella riga «Assistente predefinito» | C4 | nota | .9 |
| 23 | Dall'app non si torna ad «Auto» per la vibrazione | C4 | nota | .9 |
| 24 | «Rimuovi» (che distrugge) nello stesso viola di «Chiudi» | C9b | nota | .9 |

**Cose del brief che il materiale non mostra** (non sono difetti, ma restano da vedere):
- le bolle della domanda su **due e sei righe**: ci sono solo bolle di una riga;
- il **tema scuro**;
- la **prima domanda di una chat nuova** (la bolla `"live"`, § 2.4);
- i primi fotogrammi all'apertura della chat;
- «**Dalle app**» (§ 8);
- la **notifica** a fine risposta (§ 6.4).

**I contrasti misurati** sono tutti sufficienti, con il minimo a 4,6:1:
- i grigi a 4,7–5,2:1;
- il rosso a 4,7:1;
- il viola a 4,9–5,0:1;
- il testo nelle bolle e sui tasti a 14:1;
- le icone delle azioni a 4,6:1.

Il nome «Aria» è coerente ovunque: chat, campo, impostazioni, scheda del consiglio. L'italiano delle frasi nuove è buono. Gli apostrofi al posto degli accenti («perche'», «e'», «piu'») nelle risposte vengono dal testo del copione, non dall'app.

---

## Verdetto: **PULITO**

Non ho trovato bloccanti della .6b1:
- «Rigenera» taglia in un fotogramma;
- la freccia sfuma in circa 170 ms;
- non c'è nessun `[[`;
- le bolle hanno la forma 22/22/22/6 e la matita sotto;
- la barra è di vetro con il titolo piccolo;
- nel chip c'è il modello a parole;
- gli errori sono a parole con i loro tasti;
- il conto «1 min 14 s» funziona;
- il tetto dei 12 tick regge.

Restano però **sei difetti da correggere nel perimetro della .6b1** (righe 1–6 della tabella). Il criterio d'uscita del § 11 vuole «PULITO (o solo note)», quindi l'orchestratore deve decidere se correggerli prima dell'unione o spostarli con una nota. Il punto 1 va prima ricontrollato con un breve video durante «riprovo fra N s». Se la riga si svuota a ogni secondo, il verdetto diventa **DA CORREGGERE**.
