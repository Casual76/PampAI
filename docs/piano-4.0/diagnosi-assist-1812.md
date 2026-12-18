# «Chiedi ad Aria» · Diagnosi delle scadenze del 18 dicembre

Ramo locale `t3/diagnosi-tempi-chiedi-ad-aria`, base `44948ce5` (solo documenti rispetto a `origin/main` `c248c023`).
Engine R38 `2f13ea06` pulito, confermato da `engine-doctor`. Codice e prove sono nello stesso commit di questo rapporto.

## Cosa misura

Per una domanda `answer` fidata, in primo piano e con cronologia ordinaria, PampAI misura il tempo monotono
dall’ingresso nell’esecutore alla consegna dell’esito al registro. R38 non espone l’intervallo
tra accettazione e avvio del lavoro (P-115). La durata riguarda tutto il tempo osservato.

La guardia di R38 consegna l’esito prima di annullare il lavoro (`AiAssistHost.kt`, righe 2557–2604).
PampAI fissa l’ultimo passaggio quando riceve l’esito. L’attesa comincia alla chiamata del fornitore e la
ricezione al suo primo evento, anche senza testo. Per gli strumenti si osservano la richiesta ammessa, la fine del gruppo
di chiamate e l’eventuale nuova attesa del modello. Questi segnali non provano che una richiesta sia
arrivata in rete o che uno strumento abbia avuto successo.

«Dalle app» mostra il dettaglio solo sulla voce `timeout` salvata, anche cercando. Senza misura certa resta
«Tempo scaduto». L’avviso di scrittura resta separato. In memoria ci sono al massimo 32 misure per 10 minuti
dall’avvio, con pulizia ogni 30 secondi finché servono. L’UUID dell’host collega la sola voce. Un numero
ricavato dal pacchetto permette lo scarto alla revoca. Il dettaglio contiene solo fase e durata.
Nessun nuovo log, salvataggio, invio, tentativo o costo. Restano invariati modello, limiti, permessi, provider Android ed Engine.

## Prove sul PC

- `gradle-slots`, cartella dedicata `D:/pampai-build/assist-tempi-impl`. Prima della modifica, `assist-tempi-rosso`
  ha fallito come previsto (439 s). Il tempo era scaduto nell’host, le due voci erano presenti e mancava il dettaglio in Compose.
- `assist-tempi-prove` superato (196 s), 112 prove core e 36 interfaccia.
- `assist-tempi-finale` (139 s) ha dato 2 fallimenti su 177. A 360 dp e testo 200% la frase era intera ma
  il nodo di testo risultava più stretto del previsto. Ora la riga usa tutta la scheda. La prova sugli argomenti attendeva
  l’errore della validazione stretta per un caso già respinto prima da R38. Ora distingue entrambi i rifiuti.
- `assist-tempi-larghezza`, FINE PASS in 83 s. XML aggiornati per tutte le 177 prove mirate (140 core,
  37 interfaccia), zero errori, fallimenti o salti. A 360 dp e testo 200% in Robolectric sono verificati
  lo spazio della frase, l’ultima parola e l’azione «Elimina».
- Con host R38, orchestratore, modello finto e Room in memoria si distinguono due domande identiche in parallelo,
  una senza primo segnale e una con ricezione parziale. Un altro caso distingue lo strumento ancora impegnato
  dall’attesa successiva. Controllati anche successo, errore, annullamento, orologio guasto, `history=none`,
  scrittura fallita, rimozione, revoca, scadenza, capienza e riapertura senza misure. Nei due casi sovrapposti
  sono partite due chiamate al modello e due scritture ordinarie in cronologia. Con `history=none` nessuna misura
  o scrittura in cronologia. Solo il banco chiede scadenze brevi.

Nessun dispositivo, servizio IA o dato reale usato. La resa fisica del vetro resta da verificare.
I 1.646 e 60.008 ms segnalati non individuano la causa sul telefono. Nessun nuovo difetto dimostrato nell’Engine.
Tutti i posti Gradle sono stati rilasciati.

## Controllo del 18 dicembre dopo l'unione con le chat parallele

L'APK di PampAI letto sull'S25 alle 17:16 corrisponde alla versione del 13 dicembre,
`2712adba` con R36. Il banco su quella base ha riprodotto il timeout in 60.022 ms
inducendo il silenzio del servizio simulato dopo una risposta riuscita. La chiamata
successiva si è conclusa. Resta da identificare il passaggio effettivo sul telefono.

Il ramo della diagnosi ha integrato `main@185c85c2` a `af668390`.
La [prima verifica](revisioni/diagnosi-assist-1812-verifica1.md) ha segnalato un evento
di fine senza contenuto e la scadenza sfalsata di due misure. Entrambi i difetti
sono stati riprodotti su `e0860fc0`. La correzione `e9a6c89a` riconosce la ricezione
solo con testo utile o una richiesta di strumento utilizzabile. Un solo segnale di
fine può essere locale. Il controllo periodico si anticipa se una misura scade prima
del risveglio successivo. Il secondo esame statico indipendente è favorevole.

In `pampai-aria-unione-finale-1812` sono passate 1.713 prove del nucleo (191 XML)
e 191 dell'app (25 XML), comprese le migrazioni 15 → 16 → 17, la copia prima della
migrazione e le due nuove regressioni. Nell'interfaccia una prova di scadenza dei file
usava ancora la vecchia sorgente simulata. Lint ha segnalato una lettura dello stato
nel codice di prova Compose. Gradle ha poi esaurito la memoria durante la compilazione.

`643b651f` cambia solo tre righe di test. Le due sorgenti simulate ora restituiscono
le voci con la misura facoltativa e la pagina di prova osserva anche gli avvisi di archivio.
In `pampai-aria-tests-ui-1812` sono passate tutte le 992 prove dell'interfaccia (122 XML).
Il totale sui tre moduli è 2.896 prove superate, zero errori e zero salti, con 338 XML.
Lint debug conta zero errori, 125 avvisi e 3 suggerimenti. Il lotto di firma separato
`pampai-aria-firma-1812` ha superato R8, lintVitalRelease e verifica dex.

L'APK di `643b651f` è `dev.pampa.pampai` 1.4.0 (11), 65.581.874 byte, firma v3 con
lo stesso certificato della base. Rispetto al 13 dicembre sono dichiarati anche il permesso
fotocamera e la lettura delle preferenze vocali della tastiera.

SHA-256 `87C7D7165E78AE3EE91A0779A15051899975E227A292BCDE7BE32AEE982FD647`
