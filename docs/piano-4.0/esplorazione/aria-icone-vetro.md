# Aria · Icone, vetro e invio

Revisione del 12 dicembre per l'uso personale di Alessio, a partire da `1172456`.

## Riconoscere il modello e il servizio

L'icona principale segue l'identità di catalogo del modello, anche nel comando della
chat e nella pagina Consumi. Il simbolo più piccolo accompagna il servizio nel
menu rapido e nell'elenco. Per esempio Qwen può essere servito da Groq e Claude
da OpenRouter. Il modello Gemini usa la stella e il collegamento al servizio Google
usa la G. L'ordine nelle impostazioni rispetta quello dei servizi verificati per la chat.
Il nome rimane sempre in testo e i simboli decorativi non aggiungono fermate a TalkBack.

I 19 marchi sono risorse locali tratte da [Lobe Icons](https://github.com/lobehub/lobe-icons),
pacchetto [@lobehub/icons-static-png 2.13.0](https://registry.npmjs.org/@lobehub/icons-static-png/-/icons-static-png-2.13.0.tgz),
cartella `light`. Verificata l'integrità SHA-512 del pacchetto. Il testo della licenza MIT si trova
in `feature-assistant/src/main/assets/licenses/lobe-icons.txt`. I marchi dei prodotti appartengono
ai rispettivi titolari. L'app non contatta servizi esterni per risolvere i loghi. La disponibilità
di un'icona non implica che il relativo modello sia presente nel catalogo dell'utente.
I modelli sconosciuti usano il simbolo generico di Aria.

## Comandi

- Le icone delle opzioni e degli allegati sono disegnate nell'app. I comandi per allegare
  hanno un'area visiva tonda da 54 dp. Quando manca lo spazio o il testo è grande, si
  dispongono in colonna. Il menu arriva a 356 dp entro i margini della finestra.
- Il vetro dei gruppi ora ha un fondale `FluidAmbient` nelle impostazioni, nel consenso,
  nei ricordi e nei promemoria. Il materiale è sul gruppo. Le icone rimangono opache.
- In chat il disco colorato di invio misura 34 dp su un'area di tocco di 48 dp.
  La tinta della barra segue le azioni Invia e Invia in coda, compresi gli allegati
  senza testo. Con la bozza vuota torna neutra. Stop e microfono mantengono le
  rispettive azioni. Il movimento ridotto salta il cambio di tinta animato.

## Limiti dell'engine R36

Il bordo esterno del popover usa il raggio fisso `FluidRadius.Group` di 22 dp.
P-71 riguarda il suo raggio personalizzabile anche durante l'animazione. Le righe di
configurazione di chiavi e riordino interne all'engine non espongono ancora uno
spazio per i loghi (P-72). Le due richieste sono registrate per il seguito.
Il sottomodulo dell'engine è rimasto a `9ef28de4`.

## Verifiche

La prima selezione di 49 prove e il secondo giro di 57 sono passati sul PC.
Il secondo giro comprende il menu con Qwen, Gemini, Claude e GPT, la presenza
dei marchi dei servizi nel selettore completo, il passaggio fra bozza vuota e
inviabile, le dimensioni del tasto e l'apertura del menu sopra il campo.
Le catture in `D:\pampai-build\aria-android\shots-icone` sono scene di prova Robolectric.
Il collaudo visivo non richiede di aprire l'app personale sul telefono.

Il lotto `pampai-icone-finale` ha superato 1.624 prove in 214 XML aggiornati.
Nucleo 1.033, interfaccia 461, app 130. Nessun errore, fallimento o salto.
Compilazione release completata in 390 secondi, compresi R8, verifica dex
e `lintVitalRelease`. Il certificato v3 coincide con quello della build precedente.
Verificata la presenza della licenza nell'APK.

Pacchetto `dev.pampa.pampai` 1.4.0 (11), 19.241.029 byte, Room v14 invariata.

SHA-256 `47AA2DF69AD08178047E6551F0BAFB19BB46A2768C77129539F54A4013096D12`
