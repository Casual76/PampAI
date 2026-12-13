# P-80 · La tastiera nel pop-up di Aria («modo Aria», K-13.pampai.1)

Nota dell'orchestratore del 13/12. La decisione e i valori arrivano dalla Fluid Keyboard, passando dall'orchestratore
dell'engine. Servono alla `.8a` («Il pop-up di Aria, rifatto»). Il contratto è K-13 «Tastiera su misura», v2.1: § 8 di
`docs/contratti/tastiera-su-misura.md` nel repository della tastiera, a `bfe01b81`.

## La decisione di Alessio (D-112 della tastiera, 13/12 mattina)

Alessio ha scelto la **variante B, «Quasi trasparente»**: il fondo non c'è, ci sono solo i tasti con un filo sottile.
Questa scelta prende il posto della prima proposta del piano (fondo `glass`, tasti smerigliati).

## La riga che la tastiera si aspetta

Il tema chiaro è qui sotto. In quello scuro cambia solo `mode:dark`. La riga è lunga 365 caratteri.

```
dev.pampa.keyboard.look=1;id:aria;mode:light;bed:clear;under:FFE4DFF4/FF9774F2/FF5E7AF2/FF49C0B7;key:D9FFFFFF;fn:99B4BBD3;ink:FF141925;edge:29141925;radius:12;accent:FF6A4DF5;bar:clear;pearl:off;tools:off;top:0;seam:none;glow:aurora;glowBy:app;d.under:FF16141F/FF5F449A/FF3B4E9A/FF247F79;d.key:B82A2C38;d.fn:B81C1E27;d.ink:FFFFFFFF;d.edge:33FFFFFF;d.accent:FF7E66FF,dev.pampa.voice=1
```

- **La stringa la scrive il modulo dell'engine** (`FluidKeyboardLook`, in `engine-ime-link`), **mai a mano**. Qui serve
  solo come riferimento e per le prove.
- I valori e i conti di leggibilità sono in `design/T15/NOTE.md`, nel repository della tastiera.

## Cosa decide PampAI

- **I colori del pop-up** sono una proposta della tastiera, che Alessio manda come punto di partenza: il foglio lavanda
  di `under` e la luce viola, blu e verde acqua. Anche la frase «Scrivi ad Aria…» è una proposta. Li decide la `.8a`.
- **Se i colori di `under` cambiano, vanno mandati alla tastiera**, che ricontrolla i tasti.

## Il punto stretto: la leggibilità della barra

- Le parole suggerite della barra stanno direttamente sopra la luce di PampAI, senza velo.
- Il contrasto è 4,64:1 in chiaro e 4,79:1 in scuro. Il minimo è 4,5:1.
- **Il contrasto regge solo se la luce, nella fascia della barra, resta dentro i colori dichiarati in `under`.** La
  `.8a` lo deve misurare con una prova, nei due temi.

## Sui Samsung (S25, Tab S9)

- Non c'è la sfocatura fra finestre, e PampAI non può sfocare quello che sta dietro la sua finestra.
- Nel prototipo della tastiera, il foglio del pop-up sotto il campo e sotto la tastiera è **quasi pieno (92 %)**. Solo
  così `under` resta vero qualunque cosa ci sia dietro.

## In arrivo: non fissare ancora il pop-up in dettatura

Arriva col prototipo T15.2b della tastiera e con la versione 1.1 del contratto.

- **In dettatura, nel pop-up**, i tasti lasciano il posto alla luce, e le parole dettate hanno più spazio.
- **Toccando il testo dal vivo della dettatura**, quel testo entra subito, senza aspettare la dettatura avanzata di Aria.
  Alessio lo vuole ovunque.
- Nel pop-up servirà probabilmente un comando nuovo nel canale della voce, sempre senza far passare testo.
