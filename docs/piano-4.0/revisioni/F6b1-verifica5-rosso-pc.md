# F12.pampai.6b1 — Verifica indipendente prima delle correzioni, PC, 11 dicembre

Codice di produzione a `0ba2ed5` con i soli due verbali aggiunti in `92d8f77`. Engine R36.
Queste prove sono indipendenti dal giro 2 sulla VM. Al momento del controllo il relativo
codice non era ancora su GitHub. I risultati riguardano solo la versione precedente.

## Riproduzione di P-67 e DC-1

Su Robolectric API 35, densità 3, `ChatFollowTest` monta una lista Compose già in fondo,
40 elementi di cronologia, risposta, spazio di 180 dp per il campo e ultimo elemento
per la tastiera. Usa il vero `FluidFollowBottom` R36 e il codice dell'app. Il contenuto
è sintetico. La prova verifica il comportamento della lista e la geometria del campo.
Il filmato del Tab S9 del 10 dicembre non contiene una traccia dello scorrimento.

| Prova prima delle modifiche | Risultato misurato |
|---|---|
| Una fila di 80 dp, poi altri 80 dp dopo cinque fotogrammi a molla in corso | A riposo `follow=true`, distanza 240 px. Il bordo basso delle azioni è a 1500 px e il campo comincia a 1260 px. Manca esattamente la crescita. |
| Trascinamento lento di 900 ms a partire dal fondo | Dopo il rilascio, ritorno indesiderato a 0 px dal fondo. |
| Azione semantica verso l'elemento 10 | La lista torna all'elemento 34. La prova usa un comando Compose. TalkBack sul dispositivo resta da verificare. |

Il primo ripiego riaccendeva il seguito dopo che un gesto l'aveva spento. Perdeva
l'inizio di un trascinamento nei primi 48 dp e scambiava per automatici gli spostamenti
senza trascinamento. L'engine ha ricevuto la rettifica P-67. Ha riprodotto separatamente
il residuo su R37.1 con una crescita di 110 dp e 220 px rimasti a densità 2.

Il lotto `pampai-6b1-r5-rosso` ha eseguito 99 test sulla versione precedente.
18 asserzioni fallite, di cui una nel controllo che campionava prima del riposo.
Nel secondo lotto abbiamo atteso che Android misurasse la lista prima di far avanzare
l'orologio della prova. I risultati XML del primo giro sono conservati fuori da Git,
in `D:\pampai-build\f12-6b1\evidence\pampai-6b1-r5-rosso`.

Il secondo lotto, `pampai-6b1-r5-controlli`, ha eseguito 6 test. Il controllo
`actionsGrowAfterScroll` passa sia senza crescita sia con crescita dopo la fine
della molla. La crescita durante il movimento lascia ancora 240 px di distanza dal fondo.
Oltre al trascinamento e all'azione semantica, fallisce anche lo spostamento istantaneo
di 90 dp con `dispatchRawDelta`. È un caso in cui non si può presumere di osservare
`isScrollInProgress=true`. La prova si arresta prima dell'invio successivo.
Gli XML sono nella cartella sorella `pampai-6b1-r5-controlli`.

## Punto di ripresa prima delle correzioni

Per ogni coppia classe e nome della prova abbiamo contato l'ultimo esito XML dei due
lotti. **101 casi distinti, 82 superati, 19 falliti, zero errori di esecuzione e zero
saltati.** Sono test mirati sul codice precedente. Il totale non equivale a 19 difetti
distinti e non sostituisce la suite completa.

| Area | Falliti | Cosa hanno mostrato |
|---|---:|---|
| Fondo della chat | 4 | Crescita durante la molla, gesto lento, azione semantica, spostamento istantaneo. |
| Stato e ragionamento | 5 | La prima riga si sposta oltre 1 dp nelle due chat. Manca il blocco sia per il livello DEEP sia per una ricerca approfondita. Il conto che cambia spesso resta fermo su «Ragiono». |
| Vibrazioni | 5 | Rientrando in una chat finita il testo ricompare nel flusso dei tick. Il colpo finale precede i tick, anche vicino al limite di tempo. Cambio chat e perdita del primo piano non sopprimono i colpi attesi nelle prove. |
| Conto e limite giornaliero | 4 | Il testo al 200% è tagliato. Dopo la scadenza si consiglia ancora di aspettare. Non sono scartate due scadenze incoerenti con l'orologio. |
| Consiglio del modello | 1 | In `tipGoneAfterRestartOnSameStore` il salvataggio di una scelta precedente alla comparsa del consiglio azzera `tipShown`. L'asserzione fallisce già nell'archivio prima del riavvio. |

Entrambi i lotti si sono chiusi con `[gradle-slots] FINE` e hanno rilasciato il posto.
La patch delle sole prove precedenti alla correzione è in
`D:\pampai-build\f12-6b1\evidence\F6b1-verifica5-rosso-pc.patch`.
La patch è stata verificata con `git apply --check` sulla base indicata. La VM modifica
gli stessi test, quindi il confronto con le nuove prove va fatto caso per caso.
Nessun APK nuovo, dispositivo fisico o emulatore in questa verifica.
