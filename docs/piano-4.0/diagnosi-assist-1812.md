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
