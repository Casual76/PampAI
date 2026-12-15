# PampAI sull'orologio — le decisioni di Alessio (15/12/2026)

Dopo lo studio di fattibilità (`fattibilita-piattaforma.md`, `architettura-e-piano.md`). Queste scelte prevalgono sulle
raccomandazioni dei due studi.

1. **Si fa.** L'implementazione parte quando il piano di PampAI 4.0 non ha altro da fare.
2. **Tutto il piano in una botta sola.** Le fasi (O0–O7) servono a dividere il lavoro, ma si fanno di seguito, senza
   fermarsi a decidere dopo ognuna. Le prove si fanno sul computer e sull'emulatore Wear accoppiato. Sull'orologio vero
   c'è **una prova importante finale** (l'adb via Wi-Fi sull'orologio è scomodo): da quella si raccolgono gli errori e
   si correggono. La prova O0 non fa più da cancello.
3. **Come si apre Aria: la pressione lunga del tasto, se si può.** Con la doppia pressione Aria resterebbe un doppione di
   Gemini, che sta sulla pressione lunga. Va studiato a fondo se un'app di altri può prendersi la pressione lunga del
   Galaxy Watch (assistente digitale predefinito dell'orologio o simili). In ogni caso si fanno anche il riquadro, il
   pulsante sul quadrante e la doppia pressione. Il comando a voce («Ehi Aria») non importa troppo.
4. **Il telefono in tasca: il ritardo col risparmio energetico si accetta.** Il risparmio energetico è il risparmio
   energetico.
5. **Il timer**: sull'orologio, se si riesce a farlo funzionare; altrimenti sul telefono, che suona anche sull'orologio.
   **Niente conferma**: parte subito, con un tasto **Annulla**.
6. **Telefono bloccato: Aria dall'orologio fa quasi tutto quello che fa sul telefono.** Sul telefono un foglio di sì,
   «Permetti ad Aria dall'orologio di …», con l'elenco di quello che potrà fare e un avviso chiaro e accurato sui rischi
   fin dall'attivazione. Accettato quello, dall'orologio si possono fare le stesse cose del telefono, comprese le letture
   private (agenda, voti, app Pampa…). Restano **solo sul telefono** le cose pericolose: non reversibili e simili. A
   rischio dell'utente, che è stato informato: le risorse vanno sul fare una bella app più che su difese in più.
7. **La voce la trascrive PampAI sul telefono**: l'audio va dall'orologio al telefono (la fase O6 dello studio si
   anticipa nel percorso principale).
8. **L'installazione**: stessa firma dell'app del telefono, va bene. **L'installazione sull'orologio la gestirà il Pampa
   Store**, come per le altre app Pampa che stanno facendo la loro app per l'orologio: i dettagli li dà il thread
   dell'engine.

## Ancora da decidere (si chiede ad Alessio col piano)
- Cosa resta delle conversazioni fatte dall'orologio (nella cronologia del telefono come le altre chat, a richiesta, o
  niente).
- Se le risposte si leggono ad alta voce da sole o solo al tocco.
