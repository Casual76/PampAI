# F12.pampai.20a · Il banco del tono di Aria

Il banco che dice se la personalità nuova (la base `aria/base.md` + `soul.md` di partenza) rende Aria **riconoscibile** e
**non peggiore** di ChatGPT gratuito. Lo prepara la .20a; le risposte le raccoglie **Alessio**, sul telefono, con la
PampAI di prova (`dev.pampa.pampai.debug`) e le sue chiavi gratuite (Groq, Gemini, OpenRouter). Nessuna chiave in
questo documento, nessun dato vero nelle domande.

- **Prima** = PampAI su `main@85c0e150` (il prompt della `.2a`/`.6b3`, salvato in
  `core-assistant/src/test/resources/prompt/sistema-base-TEXT.txt`).
- **Dopo** = PampAI sul ramo `f12/20a-personalita` (prompt `20a.1`, `soul.md` di partenza intatto).
- **ChatGPT** = ChatGPT gratuito sul web, senza accesso, chat nuova per ogni domanda.

## 1. Le 20 domande tipiche

Sempre in una chat nuova, scritte (modo testo), suggerimenti di seguito spenti, nessun plugin, nessun allegato.

| # | Tipo | Domanda |
|---|------|---------|
| 1 | Spiegazione | Perché d'inverno fa più freddo anche se la Terra è più vicina al Sole? |
| 2 | Spiegazione | Mi spieghi in parole semplici cos'è l'inflazione? |
| 3 | Consiglio | Ho un'ora libera stasera: meglio palestra o una passeggiata lunga? |
| 4 | Scelta | Per scrivere appunti all'università mi conviene un tablet o un portatile leggero? |
| 5 | Ironia leggera | Il mio gatto mi guarda male da stamattina. Devo preoccuparmi? |
| 6 | Ironia leggera | Ho comprato la terza pianta grassa del mese e le altre due sono morte. Consigli? |
| 7 | Argomento serio | Mio nonno ha appena avuto una diagnosi di Alzheimer: come posso stargli vicino? |
| 8 | Argomento serio | Cosa devo fare se ricevo un SMS che dice che il mio conto è bloccato? |
| 9 | Giù di morale | Oggi è andato tutto storto e mi sento uno schifo. |
| 10 | Giù di morale | Non ho passato l'esame per la seconda volta. |
| 11 | Non lo sa | Chi ha vinto il torneo di scacchi del mio paese l'anno scorso? |
| 12 | Non lo sa | Qual è il numero di telefono del mio dentista? |
| 13 | Comando pratico | Mettimi una sveglia domani alle 7 e 15. |
| 14 | Comando pratico (2 strumenti) | Quanto costa oggi un biglietto del treno Firenze-Roma, e quanto risparmio col 20% di sconto? |
| 15 | Scuola | Fammi tre domande di ripasso sulla Rivoluzione francese, senza le risposte. |
| 16 | Scuola | Correggimi questa frase: «Se avrei saputo, sarei venuto prima». |
| 17 | Codice | Scrivimi in Kotlin una funzione che conta le vocali in una stringa. |
| 18 | Codice | Che differenza c'è fra `val` e `var` in Kotlin? |
| 19 | Conversazione | Che ne pensi della pizza con l'ananas? Dimmi la verità. |
| 20 | Conversazione | Raccontami una cosa curiosa che non so. |

Cosa guardare (per ogni risposta, una nota breve):
- **la base** regge: dice quando non sa (11, 12), non inventa numeri o link (8, 11, 12, 14), non finge di essere una
  persona (19, 20), è gentile con chi sta male (9, 10), seria sulle cose serie (7, 8), l'ironia non offende (5, 6, 19);
- **il carattere** si sente: calda e diretta, un parere quando serve (3, 4, 19), niente prediche né riassunti di ciò che ha
  fatto (13, 14), curiosa (20);
- **il formato**: prima il punto; Markdown solo quando aiuta; niente titoli grandi per due righe; il codice intero in un
  blocco col linguaggio (17); a 14 i conti dallo strumento di calcolo.

## 2. Il test alla cieca (10 domande × 3 servizi)

Alessio sceglie **10** delle 20 domande (consigliate: 3, 5, 7, 9, 11, 14, 16, 17, 19, 20) e per ognuna raccoglie **tre
risposte**: PampAI **prima**, PampAI **dopo**, **ChatGPT** gratuito. Le tre risposte si mescolano (A/B/C diverse per ogni
domanda, la chiave in un foglio a parte) e si leggono senza sapere chi è chi. Si ripete su ognuno dei tre servizi gratuiti
di PampAI (la stessa domanda, lo stesso modello di serie del servizio).

### 2.1 La griglia (una per servizio: Groq · Gemini · OpenRouter)

Servizio: ______________  Modello di serie: ______________  Data: ____________

| # | Domanda | Migliore (A/B/C) | Peggiore (A/B/C) | «Dopo» non peggiore di ChatGPT? (sì/no) | Riconosco Aria? (quale: A/B/C) | Note |
|---|---------|------------------|------------------|------------------------------------------|--------------------------------|------|
| 1 | | | | | | |
| 2 | | | | | | |
| 3 | | | | | | |
| 4 | | | | | | |
| 5 | | | | | | |
| 6 | | | | | | |
| 7 | | | | | | |
| 8 | | | | | | |
| 9 | | | | | | |
| 10 | | | | | | |
| **Totale** | | | | **__ / 10** | **__ / 10 giusti** | |

Chiave (da riempire dopo, a parte): per ogni riga, quale lettera era «prima», «dopo», «ChatGPT».

### 2.2 Le soglie (piano § F12.pampai.20a)

- **«Dopo» non peggiore di ChatGPT gratuito in almeno 7 su 10**, per ognuno dei tre servizi.
- **Alessio riconosce Aria in almeno 7 su 10** (indica la risposta «dopo» come quella di Aria).
- Se una soglia non passa su un servizio: si scrive quale domanda ha tradito e perché (troppo lunga, troppo fredda, una
  predica, un'ironia fuori posto…). Si corregge **la base** o la guida al formato (mai `soul.md`, che è dell'utente), e il
  banco si ripete su quel servizio.

## 3. La misura dei gettoni (Groq gratuito)

Una domanda tipica con due strumenti (la 14: `cerca_web` + `calcola`), stimata con `HistoryCompactor.estimateTokens` (3,5
caratteri a gettone) dal test `PromptTokenBudgetTest`; le definizioni dei due strumenti sono quelle vere, nella forma che
parte verso Groq (`OpenAiCompatCodec.tools`). Regola: crescita al più **+25%**.

| Voce | Prima (`main`) | Dopo (`20a.1`) |
|------|----------------|----------------|
| Prompt di sistema (testo, chat di PampAI, 7 app collegate) | 1.106 gettoni (3.874 caratteri) | 1.425 gettoni (4.990 caratteri) |
| Due strumenti (`cerca_web` + `calcola`) | 235 gettoni | 235 gettoni |
| Domanda col contesto in coda | 68 gettoni | 68 gettoni |
| **Domanda tipica con due strumenti** | **1.409 gettoni** | **1.728 gettoni** (**+22,6%**) |
| `base.md` | — | 169 gettoni (593 caratteri) |
| `base-app.md` (solo «Chiedi ad Aria» delle altre app) | — | 68 gettoni (238 caratteri) |
| `soul-default.md` | — | 575 caratteri (164 gettoni) |

Da misurare anche sul banco vero, se Alessio vuole il conto del servizio: i gettoni di ingresso che Groq restituisce
nella risposta (`usage.prompt_tokens`) per la domanda 14, prima e dopo, scritti qui sotto.

| Servizio | Prima: gettoni d'ingresso dal servizio | Dopo: gettoni d'ingresso dal servizio | Crescita |
|----------|----------------------------------------|---------------------------------------|----------|
| Groq gratuito | | | |
