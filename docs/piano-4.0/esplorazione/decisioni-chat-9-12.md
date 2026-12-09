# Decisioni di Alessio sul piano «chat moderna» (9/12/2026, pomeriggio)

Raccolte dall'orchestratore di PampAI con lo strumento delle domande a scelta, sul piano `03-piano-chat-moderna.md`
(`d3eb520`). Vincolano la versione finale del piano. Dove una decisione non coincide con la raccomandazione, vale la
decisione.

| # | Domanda | Decisione di Alessio |
|---|---|---|
| DC-1 | Cosa fa lo schermo quando mandi una domanda | **La domanda sale in cima**. In più: **Markdown anche per la domanda dell'utente**; una domanda **lunga si compatta** e si riapre toccandola, per gestire bene lo spazio. Poi **lo schermo segue la risposta**, ma **se l'utente risale anche di poco, si ferma** dove sta guardando. **Aptica durante la risposta**: un tick per carattere con un **limite di tick al secondo**, e **tick diversi** per un problema, per la fine della risposta e simili, usando gli effetti aptici che l'engine ha già |
| DC-2 | Suggerimenti dopo la risposta | **Solo quando c'è un passo utile** (A): li scrive Aria in fondo alla risposta, due o tre, si spengono dalle impostazioni |
| DC-3 | «Pensa di più» | **No** |
| DC-4 | Pollici 👍/👎 | **No** (per rifare c'è «Rigenera») |
| DC-5 | Per cosa userà Aria | **Curiosità e domande veloci; il telefono e le app Pampa; scrivere.** Non «studiare»: formule e progetti scendono, «Oggi» e le schede delle app salgono |
| DC-6 | La «voce di Aria» prima di foto e trascrizione | **Sì, subito dopo la chat rifatta** (.6b/.6c), mentre l'engine prepara la R37 |
| DC-7 | Quanta personalità di serie | **Calda e diretta**, ma con **una personalità vera, non generica**: Alessio pensa a qualcosa come **Grok**. Aria deve avere un carattere riconoscibile |
| DC-8 | Come si sceglie il carattere | **Scrivendo**, e **Aria deve essere il più possibile comandabile dalla chat**: **quasi tutte le impostazioni si devono poter cambiare dalla chat o a voce** («rispondimi più corto», «usa Gemini», «spegni i suggerimenti»…) |
| DC-9/10 | Aria gestisce da sola la sua personalità (`soul.md`) e i ricordi (`memory.md`) | **Da sola, sempre**: anche senza che l'utente lo chieda e anche in base a quello che legge, **con «Annulla» e la cronologia delle versioni**. Alessio ha sentito il rischio (un testo di una pagina o di un'app potrebbe «convincerla» a riscriversi) e ha scelto lo stesso. **Limite che resta, salvo diverso avviso di Alessio:** quando Aria risponde **a un'altra app** (servizio `assist`, Mail, ClasseViva…) quella risposta **non scrive nei ricordi né nella personalità** (D9/PA-21 del piano 4.0); l'autonomia vale nella chat di PampAI |
| — | Impostazioni dalla chat: cosa chiede conferma | **Soldi, chiavi, cancellazioni** (e permessi alle app): spesa e «Solo modelli gratuiti», chiavi, cancellare chat o ricordi, permessi alle app chiedono un tocco; **tutto il resto subito, con «Annulla»** |
| DC-11 | Cambio di telefono / reinstallazione | **Tutto nell'account Pampa**, comprese personalità e ricordi (`soul.md`, `memory.md`), **sincronizzati fra i dispositivi** (non un file di copia a parte) |
| DC-12 | Quando Aria disegna grafici | **Sempre, quando crede che una visualizzazione più strutturata possa aiutare** (anche coi numeri che conosce lei) |
| DC-13 | Le pagine | **Anche interattive, subito** (non dopo l'uscita) |
| DC-14 | Le formule | **Prima una prova** (A): intanto frazioni e radici più leggibili; 10 domande del liceo decidono se servono formule disegnate davvero |
| DC-15 | I progetti | **Per ora non importano** (fuori dal nucleo) |
| DC-16 | Creare immagini da una descrizione | **Sì, coi modelli a pagamento** (con «Solo modelli gratuiti» acceso è spenta e lo dice) |
| DC-17 | Parlare a mani libere | **Modalità live**, che **si apre solo se si accettano i modelli a pagamento**; altrimenti **niente mani libere** |

## Risposte alle domande della versione finale (9/12, sera)

| # | Domanda | Decisione di Alessio |
|---|---|---|
| DC-18 | Aria impara anche dalle mail ricevute e dai messaggi scritti da altri? | **No, salvo quando glielo chiede l'utente** (A): impara da tutto il resto; da mail e messaggi di altri solo su richiesta |
| DC-19 | Nell'account Pampa anche chat e chiavi? | **Chat sì (senza allegati), chiavi no** (A): le chiavi restano sul telefono e si rimettono a mano |
| DC-20 | Chiedono un tocco anche le azioni sul telefono, le «azioni fidate» e la politica dei dati di OpenRouter? | **No, si cambiano subito dalla chat** (B), con «Annulla» e la card del cambio; la conferma resta solo per soldi, chiavi, cancellazioni e permessi alle app |
| DC-21 | Un ricordo che Aria giudica inutile | **Lo cancella da sola** (B), con «Annulla» e la cronologia: è un'eccezione voluta alla regola «cancellare chiede un tocco», che resta per le cancellazioni chieste dall'utente (chat, tutti i ricordi) |

## Precisazione del 9/12, sera tardi (dalla revisione del brief della .6b1)

| # | Domanda | Decisione di Alessio |
|---|---|---|
| DC-1b | Il tick per carattere di DC-1 con «Riduci animazioni» acceso nel telefono | **Il tick per carattere si spegne**; restano i tick di fine risposta, di errore e gli altri. L'interruttore «Vibrazione mentre scrive» di PampAI **lo può riaccendere** |
