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

## La dettatura nel pop-up (D-112, D-113 della tastiera, 13/12)

Alessio l'ha scelta il 13/12; la gira l'engine dalla Fluid Keyboard. **Non è per la `.6b3`**: serve alla `.8a` quando
arrivano il contratto «Tastiera su misura» 1.1 e K-14 dell'engine. Il testo completo è
`C:\VibeCoded Projects\Fluid-keyboard\design\T15\NOTE.md` (main `aa79f20b`), dalla sezione «Proposta per il contratto»;
il prototipo è `design/T15/modo-aria.html`.

**In dettatura**, nella sessione unica con `glowBy:app` e la tastiera trasparente:
- la tastiera toglie i tasti. Tiene solo la barra con lo stato, senza capsula, e i tasti «Fine» e ✕, e la sua zona
  toccabile si riduce a quei due tasti;
- **la zona dei tasti diventa di PampAI**: lo dice l'azione nuova `dev.pampa.voice.canvas` con `value: true` e
  `top`/`bottom` in px. PampAI disegna lì le parole dette col componente «testo dal vivo» dell'engine (K-14), senza fondo,
  con l'alone del colore del foglio, e **riceve il tocco**;
- **toccando le parole**, PampAI scrive il testo così com'è: spazio e maiuscola iniziale, senza la punteggiatura di Aria.
  Poi annulla Aria se era partita e manda `state` `done`, anche direttamente da `listening` (P5);
- **con `canvas: false` o senza segnale** (tastiera coprente, incognito, trasparenze tolte, tastiera vecchia), PampAI
  mostra le parole nella sua pagina sopra la tastiera e **non** disegna il fascio sotto la tastiera: lo disegna la
  tastiera col `level` di PampAI (P4);
- **la luce resta sotto la barra della tastiera** (P7): il fascio di PampAI è spento fino al `top` di `canvas` e si
  riaccende sfumando nei 64 dp sotto. Lo farà `FluidDictationGlow` con un `ceiling`. La luce del campo, nella fascia
  della barra, resta dentro i colori di `under`;
- **TalkBack** (P6): l'area delle parole è un pulsante di PampAI. Il nome sono le parole, l'azione è «inserire così
  com'è». Lo dà il componente.

**Due vincoli per la finestra del pop-up, da sapere già adesso:**
1. **la finestra del pop-up copre la zona della tastiera** (edge-to-edge, sotto l'IME): se no, il tocco che passa dalla
   tastiera va alla finestra dietro;
2. **niente `filterTouchesWhenObscured`** sull'area delle parole: il tocco arriva con
   `FLAG_WINDOW_IS_PARTIALLY_OBSCURED`.

**I tempi.**
- K-14, fase 1 (il componente): partita il 13/12 sulla VM dell'engine.
- K-14, fase 2 (`ceiling` e `canvas`): dopo le correzioni di K-12 e K-13.
- Entrano in un'anteprima successiva a quella della `.6b3`.
- La prova sul telefono che il tocco arrivi a PampAI la fa la tastiera nei turni dell'engine, con PampAI quando ci sarà
  il pop-up vero.

## Prima di D-113: cosa era in arrivo

Arriva col prototipo T15.2b della tastiera e con la versione 1.1 del contratto.

- **In dettatura, nel pop-up**, i tasti lasciano il posto alla luce, e le parole dettate hanno più spazio.
- **Toccando il testo dal vivo della dettatura**, quel testo entra subito, senza aspettare la dettatura avanzata di Aria.
  Alessio lo vuole ovunque.
- Nel pop-up servirà probabilmente un comando nuovo nel canale della voce, sempre senza far passare testo.
