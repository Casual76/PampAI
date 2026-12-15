# PampAI sull'orologio — la richiesta di Alessio (15/12/2026)

Il riassunto fedele della richiesta, per gli agenti dello studio di fattibilità.

## Cosa vuole
- **Un'app di PampAI per l'orologio** (Wear OS), che **non sia indipendente**: si appoggia al telefono, dove gira PampAI
  (il modello, le chiavi, la memoria, gli strumenti del telefono e delle app Pampa).
- Dall'orologio si può:
  - **fare domande ad Aria a voce** (con la trascrizione);
  - **scrivere ad Aria**;
  - **fare ricerche**.
- **Anche a schermo spento**, cioè col telefono in tasca e lo schermo del telefono spento.
- Le domande usano **gli strumenti del telefono** (e quindi i dati delle app Pampa), **e anche gli strumenti
  dell'orologio**, per esempio **impostare un timer sull'orologio**.
- L'obiettivo: **un'app di assistente digitale per orologio quanto più completa e buona possibile**. Il riferimento è
  **Gemini per orologio**, che già fa tante cose ed è un buon punto di partenza: fare almeno quel livello, e meglio dove
  si riesce. Deve funzionare con le app Pampa e prendere i loro dati.

## Il «se»
È complicato e **non è deciso**. Prima si studia la fattibilità:
- cosa permette e cosa non permette l'ultimo Wear OS (e i Galaxy Watch, che è l'orologio di Alessio);
- quali sono le possibilità rispetto a quello che abbiamo già (PampAI, il Fluid Engine con `engine-wear` e
  `engine-wear-sync`, le app Pampa);
- come far girare tutto sul telefono usando però gli strumenti dell'orologio.

In base a quanto è fattibile, Alessio decide se procedere. Se sì, serve **un piano effettivo**. L'implementazione si fa
**quando non c'è altro da fare** nel piano di PampAI 4.0.

## Chi studia
Due agenti GPT-6.3 Astra, scelta di Alessio:
1. **la piattaforma**: `docs/orologio/fattibilita-piattaforma.md`;
2. **l'architettura e la bozza del piano**: `docs/orologio/architettura-e-piano.md`.
