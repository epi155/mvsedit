# Editor ISPF/PDF — clone desktop

Riproduzione desktop del pannello **ISPF/PDF Editor** del mainframe IBM,
realizzata in Java/Swing. Conserva il modello di interazione del
mainframe: uno schermo 3270 fisso, una tastiera che muove il cursore e non il
testo, un'area prefisso di sei celle per i comandi di riga, una riga
`Command ===>`, la sintassi dei comandi ISPF, la visualizzazione esadecimale e
la modalità di sola lettura per i file molto grandi.

Lavora su normali file di testo locali; non si collega a un mainframe.

![L'editor con un file COBOL aperto: numeri di riga, le righe di servizio =COLS>, =BNDS> e =TABS>, le righe esadecimali di un blocco HX e la riga di stato](docs/screenshot_mvsedit.png)

*Il pannello ISPF Edit: sintassi COBOL, prefisso di sei celle per i comandi di
riga, righe di servizio `=COLS>`/`=BNDS>`/`=TABS>` e righe esadecimali di un
blocco `HX`. La riga di stato mostra i charset, la modalità insert/overwrite e
la posizione corrente.*

- Java 11 o successivo, qualunque sistema desktop con display grafico.
- Avvio con `java -jar mvsedit-clone-1.0.0-B3-SNAPSHOT.jar [file]`, oppure installazione
  con l'installer fornito (launcher `mvsedit`, associazioni
  `.cbl`/`.cob`/`.rexx`/`.jcl`/`.bms`/`.txt`
  opzionali).
- Le istruzioni di build sono nel `README.md` della radice del progetto.

## Avvio

```bash
java -jar mvsedit-clone-1.0.0-B3-SNAPSHOT.jar                        # buffer nuovo vuoto
java -jar mvsedit-clone-1.0.0-B3-SNAPSHOT.jar miofile.cbl            # modifica un file
java -jar mvsedit-clone-1.0.0-B3-SNAPSHOT.jar --view miofile.txt     # forza sola lettura
java -jar mvsedit-clone-1.0.0-B3-SNAPSHOT.jar dati.dat --charset IBM037 --lrecl 250
java -jar mvsedit-clone-1.0.0-B3-SNAPSHOT.jar miofile.cbl --model 5  # schermo 132x27
```

| Opzione | Significato |
|---|---|
| `--view` | apre il file in sola lettura (VIEW) |
| `--edit-large` | modifica direttamente su disco un file troppo grande per la memoria (senza domanda); `FIND`, `CHANGE` e `SAVE` sono più lenti |
| `--charset NOME` | charset di questo tab: testo (senza `--lrecl`) accetta qualunque charset di `Charset File` (`UTF-8`, `ISO-8859-1`/`latin1`, `windows-1252`, ...) per lettura **e** scrittura; con `--lrecl` un charset single-byte (`IBM037` mappato a `IBM037-B`, `IBM280`, `IBM1047`, ...) usato per i record e per `Charset Hex` |
| `--lrecl N` | legge il file come record a lunghezza fissa di `N` byte (`1..32760`); EDIT con un charset biunivoco (o la sua variante `-B`), altrimenti VIEW con un avviso |
| `--model N\|CxR` | forza il modello di schermo 3270 per questa finestra (`2`=80x24, `3`=80x32, `4`=80x43, `5`=132x27, oppure `CxR` con 40..255 colonne e 12..64 righe) |
| `--at X Y` | posiziona la finestra a queste coordinate dello schermo |
| `--swap-dir DIR` | cartella esistente e scrivibile per il journal dell'EDIT su disco (default: `$MVSEDIT_SWAP_DIR`, altrimenti la cartella temporanea di sistema, oppure `~/.mvsedit/swap` quando questa è un ramdisk); va su un disco vero quando `/tmp` è un ramdisk |

Le opzioni possono comparire prima o dopo il nome del file. `--model` cambia
solo questa finestra: la geometria salvata non viene sovrascritta (per
salvarla si sceglie una voce di `Settings > Screen`), ma la spunta del menu
segue la geometria forzata. Una dimensione `CxR` diversa dai quattro modelli
compare come voce extra di `Settings > Screen`, così la spunta mostra sempre la
geometria in uso. Un'opzione non valida, un `--lrecl` non positivo, un charset
sconosciuto, un charset EBCDIC/multibyte in modalità testo, un charset
multibyte con `--lrecl` o un modello fuori intervallo sono errori d'uso:
messaggio su standard error, riga di usage, stato di uscita 2, nessuna
finestra.

Senza argomento file l'editor apre un buffer nuovo vuoto con etichetta `noname`
(come `File > New Tab`): nessuna riga dati, solo i marcatori `Top of Data` e
`Bottom of Data`. `SAVE` si comporta come `Save As...` e ricorda il file scelto.
Per creare la prima riga digitare
`I` (o `In`) nel campo comando di sei celle del marcatore `Top of Data` e
premere `Enter`; `TE`/`TE[n]` apre nello stesso punto un'area di inserimento
testo. Con zero righe `DOWN`/`TAB` vanno direttamente al marcatore
`Bottom of Data`.

Un file indicato sulla riga di comando che esiste ma non può essere letto
(permessi, errore di I/O, memoria esaurita) lascia la finestra su un buffer
vuoto **non** legato a quel percorso: il tab è `noname`, `SAVE` si comporta
come `Save As...` e la riga di stato dice che il buffer vuoto non è legato al
file. Un file illeggibile non viene quindi mai troncato da un `SAVE`
successivo. Un percorso che non esisteva ancora resta invece legato al buffer
vuoto, così `SAVE` lo crea.

Una finestra si apre sempre con il cursore sulla **riga comando** (come `HOME`,
anche in VIEW e con `--lrecl`): digitare subito il comando, oppure premere
`Enter` sulla riga vuota per entrare nel testo (sul marcatore `Top of Data` in
un file vuoto). Quando la finestra perde il fuoco il cursore a blocco resta
visibile, congelato dov'era, così lo schermo mostra ancora la posizione del
terminale.

## Lo schermo

La finestra ha una geometria 3270 fissa e non è ridimensionabile:

- 80x24 (predefinita), 80x32, 80x43, 132x27 (modelli 3270 da 2 a 5), oppure una
  dimensione `CxR` forzata con `--model` (40..255 colonne, 12..64 righe).
- La barra dei menu dell'emulatore, la barra dei tab, la barra di stato e la riga
  dei messaggi sono **fuori** dall'area 3270 contata: 80x24 dà 21 righe di edit,
  40x12 ne dà 9, 255x64 ne dà 61.
- La riga comando è una riga 3270 a tutta larghezza; la barra dei tab sopra di
  essa appartiene alla finestra, non al terminale.
- La finestra è impacchettata alla sua dimensione fissa e non è ridimensionabile:
  una geometria personalizzata molto grande (per esempio 255x64 con un font del
  terminale grande) può superare la larghezza o l'altezza dello schermo; in tal
  caso ridurre la dimensione del font da `Settings > Fonts`.

Disposizione:

```
 Barra dei tab  un tab per file aperto (nome rosso se modificato), indicatore Columns
 Command        area prefisso + Command ===> ... + Scroll ===> ...
 Marcatore      ****** Top of Data ******   (prima della riga 1)
 Righe dati     colonne 2-7 prefisso (6 celle) | separatore | area testo (72 col su 80)
 Marcatore      ****** Bottom of Data ****** (dopo l'ultima riga)
 Barra di stato charset | messaggio al centro | R/C, I/R, LRECL
```

- La barra dei tab sopra il terminale fa parte della finestra, non dello schermo
  3270. Mostra il nome del dataset di ogni file aperto (troncato a 20 caratteri,
  il percorso completo nel tooltip) in nero, che diventa **rosso** quando ci
  sono modifiche non salvate; nessuna icona di stato viene disegnata. La cella
  `+` apre un tab vuoto. `F3`/`END`, `Ctrl+W` e l'icona di chiusura di un tab lo
  chiudono; l'ultimo tab chiude l'applicazione. Il **titolo della finestra**
  segue il tab attivo: `AWIXMP.cbl — ISPF/PDF Editor 80x24` (un nome lungo è
  mostrato per intero), `noname — ISPF/PDF Editor 80x24` per un tab vuoto.
  Il `80x24` è la geometria della finestra, la stessa `CxR` di
  `Settings > Screen`; segue il menu Screen, il comando `MODEL` e `--model`.

- Le sei celle del prefisso contengono il numero di riga o un comando di riga;
  il separatore protegge il testo dal prefisso.
- L'area di testo di 72 colonne è una **finestra**, non un limite: `F10`/`F11`
  scorrono oltre la colonna 72 fino alla lunghezza del record. Le colonne 1-7
  del file (in COBOL le sei colonne di sequenza più l'indicatore) sono
  contenuto del file, mostrate dalla colonna 8 del terminale; il prefisso mostra
  il numero di riga generato, come sul mainframe.
- Anche il **valore di `Command ===>`** è una finestra: accetta fino a **512
  caratteri** e scorre orizzontalmente dentro il suo spazio fisso, quindi le
  etichette `Command ===>` / `Scroll ===>` non si spostano mai. Il cursore resta
  dentro lo span; le frecce sinistra/destra fanno scorrere il testo quando c'è
  qualcosa di nascosto, `Home` torna all'inizio e `End` cancella fino alla fine
  dell'intero comando. `Ctrl+Home` ha lo stesso effetto di `Home`; `Ctrl+End`
  porta il cursore subito dopo l'ultimo carattere dell'intero comando
  (`Ctrl+Shift+End` seleziona fino a lì), scorrendo la finestra sulla coda,
  mentre `End` semplice mantiene
  l'erase-to-end ISPF. Oltre 512 caratteri la tastiera si blocca (`command field
  full`). La selezione è logica: `Ctrl+A` seleziona tutto il comando (anche la
  parte nascosta) quando il cursore è nel campo comando e solo il valore reale
  in `Scroll ===>`; Shift+sinistra/destra la estendono, `Shift+Home`/`Shift+End`
  selezionano fino all'inizio/fine del comando o del valore reale di
  `Scroll ===>` in base all'area del cursore (le etichette non fanno nulla),
  `Ctrl+C`/`Ctrl+X` la copiano/tagliano e la digitazione o l'incolla
  sostituiscono l'intera selezione, non solo la parte visibile. Uno spazio
  separa il campo comando dall'etichetta `Scroll ===>`.
- L'**indicatore `Columns`** nella barra dei tab mostra sempre dove ci si
  trova; i due numeri sono campi fissi di cinque cifre (oltre 99999 si vedono
  solo le cinque cifre basse, come in un campo numerico 3270). Sono colonne del
  file, non pagine o percentuali.
- Un file modificato è segnalato dal nome del suo tab che diventa rosso e da
  un messaggio `File modified` alla prima modifica. Annullando fino al
  contenuto caricato o salvato l'ultima volta il nome torna nero; rifacendo
  (`redo`) oltre quel punto il file torna modificato. Quando lo stato
  originale è uscito dalla cronologia degli undo (50 livelli o il budget di
  memoria) il file resta giustamente modificato anche annullando tutto.
- I messaggi compaiono solo al centro della barra di stato in basso; l'area
  dati non ha una riga messaggi e resta piena (21 righe di dati su 80x24, di più
  sui modelli più grandi).
- Il readout in basso a destra è la **posizione reale nel file** del cursore
  (`riga/colonna`, base 1, senza zeri iniziali, migliaia raggruppate con la
  locale di sistema). Segue lo scroll: la colonna cambia con lo scroll
  orizzontale, la riga con quello verticale. Fuori dal testo del file mostra
  `—/—` (riga comando, marcatori, righe virtuali `=COLS>`/
  `=BNDS>`/`=TABS>`/`=MASK>`, riga `N Line(s) not Displayed`). Nel prefisso e sul separatore la
  riga è nota ma non la colonna (`R/—`).
- Il valore `Scroll ===>` e l'indicatore `Columns` sono allineati a destra al
  bordo reale della finestra su ogni geometria.
- I colori seguono gli screenshot 3270 forniti con il progetto: numeri di riga
  verdi (blu in VIEW, arancioni `#f28500` in un EDIT bloccato con `LOCK`), dati
  ciano, parole chiave rosse, stringhe tra apici bianche, area di sequenza
  gialla in COBOL.

## Modello di tastiera

La tastiera si comporta come un terminale 3270.

- Le frecce muovono solo il cursore. Il testo si muove solo con `F7`/`F8`
  (su/giù) e `F10`/`F11` (sinistra/destra), o con la rotella del mouse (tre
  righe dati per scatto, solo verticale, indipendente dal campo
  `Scroll ===>`; bloccata quando la tastiera è bloccata).
- `DOWN` dall'ultima riga del file va al marcatore `Bottom of Data`, poi alle
  righe vuote sotto di esso, poi torna in cima (stessa colonna). `UP` torna
  indietro allo stesso modo. `RIGHT` a fine riga va a capo all'inizio della
  stessa riga.
- Scrivere su una cella protetta blocca davvero la tastiera: funziona solo `Esc`
  (Reset) finché il blocco non viene rilasciato — frecce, `Enter`, tasti PF e
  menu sono morti. È il comportamento 3270 voluto.
- `HOME` va alla riga comando. `TAB` cicla comando → scroll → primo marcatore →
  dati (prefisso, poi testo, riga per riga) → marcatore finale → comando;
  `Shift+Tab` torna indietro.
- `End` cancella dal cursore a fine campo (testo, marcatore, messaggio, valori
  Command/Scroll); su un campo protetto blocca la tastiera.
- `Insert` commuta Insert/Replace (stato `I`/`R`, predefinito Replace) per
  l'area dati e per i valori modificabili `Command`/`Scroll`.
- `Enter` ovunque esegue i comandi di riga in sospeso e poi il comando primario.
- **NEWLINE** (l'Enter del mainframe sull'area dati) porta il cursore sul primo
  carattere dell'area prefisso della riga successiva; dall'ultima riga va alla
  riga comando, dalla riga comando va alla prima area prefisso. Nella mappa
  `HOST` l'`Enter` normale è NEWLINE; nella mappa `PC` è `Shift+Enter` (`Enter`
  normale esegue). I comandi di riga in sospeso vengono eseguiti con `Enter` in
  entrambe le mappe.
- Nella mappa `HOST` `RightCtrl` è `Enter` e `LeftCtrl` è Reset quando la
  tastiera è bloccata; con tastiera libera `LeftCtrl` funziona da modificatore
  come nella mappa PC.

### Tasti PF

| Tasto | Azione |
|---|---|
| `F1` | guida rapida (come `HELP`/`?`) |
| `F3` | fine (con un file modificato chiede prima se salvarlo; `Sì` è il default) |
| `F5` | ripete l'ultima ricerca nella direzione originale; con un `CHANGE` in sospeso individua l'occorrenza successiva |
| `F6` | `RCHANGE`: sostituisce l'occorrenza individuata |
| `F7` / `F8` | scroll su / giù |
| `F10` / `F11` | scroll sinistra / destra |
| `F12` | recupera il comando precedente sulla riga comando (non eseguito) |

### Campo Scroll

`Scroll ===>` accetta `CSR` (anche `CURSOR`/`CRS`), `PAGE`, `HALF`, `DATA`,
`MAX`, oppure un numero di righe. Il campo valore accetta al massimo **4
caratteri** (i valori reali più lunghi); una digitazione parziale valida (`P`,
`H`, `C`, `D`, `M`) viene completata al valore intero quando il campo viene
confermato: `Enter`, un tasto funzione o l'uscita dalla riga comando. Il valore
è persistente e viene ripristinato all'avvio (predefinito `PAGE`). `CSR`
scorre quanto basta per portare la riga o la colonna del cursore al bordo.

Un numero nudo sulla riga comando (per esempio `10`) ha la precedenza sul
campo: `F7`/`F8`/`F10`/`F11` scorrono di quella quantità finché non viene
cancellato. `M` (o `MAX`) sulla riga comando fa andare `F7`/`F8` in cima/fondo
dei dati e `F10`/`F11` alla prima/ultima colonna. La rotella del mouse non è
influenzata da questo campo: sposta sempre tre righe dati per scatto.

Lo scroll verticale funziona a pagine intere (la capacità dell'area dati),
quindi a fine file `F7`/`F8` spostano comunque una pagina. La pagina si misura
in **righe di schermo**: le righe virtuali `=COLS>`/`=BNDS>`/`=TABS>`/`=MASK>`,
le due righe esadecimali di un record `HX` e il segnaposto compresso
`N Line(s) not Displayed` contano come le righe dati, quindi una pagina mostra
e avanza sempre lo stesso numero di righe dipinte (`HIDE` toglie i segnaposto
dal conteggio).
`DOWN MAX` mostra l'ultima pagina con il marcatore `Bottom of Data` riservato
sotto l'ultima riga; `DOWN` da lì mostra il marcatore da solo in cima (la vista
può andare oltre l'ultima riga, come su un 3270).

### Scorciatoie

| Tasto | Azione |
|---|---|
| `Ctrl+W` | chiude il tab attivo, oppure `File > Cancel` sull'ultimo tab: esce scartando le modifiche, con conferma se il file è modificato |
| `Ctrl+S` | `File > Save` |
| `Ctrl+N` | `File > New Window` |
| `Ctrl+T` | `File > New Tab`: un tab vuoto in questa finestra |
| `Ctrl+O` | `File > Open` (in un nuovo tab) |
| `F9` / `Shift+F9` | tab successivo / precedente (ciclico) |
| `F3` / `END` | chiude il tab attivo (sull'ultimo tab: esce, chiedendo se modificato) |
| `Ctrl+Q` | `File > Quit`: salva, scarta o resta, una volta per ogni tab modificato |
| `Ctrl+Z` / `Ctrl+Shift+Z` | undo / redo |
| `Ctrl+C` / `Ctrl+X` / `Ctrl+V` | copia / taglia / incolla (appunti di sistema) |
| `Ctrl+A` | seleziona tutto il file (come `Edit > Select All`) |
| `Alt+F`, `Alt+E`, `Alt+S`, `Alt+L`, `Alt+H` | aprono il menu `File`, `Edit`, `Settings`, `Language`, `Help` |

`Alt+F` seguito da una lettera seleziona una voce di menu: `N` = New Window,
`T` = New Tab, `O` = Open..., `L` = Open Recent,
`P` = Open Special..., `S` = Save, `A` = Save As..., `E` = End, `C` = Cancel,
`Q` = Quit. `Alt+E` poi `U`/`R`/`T`/`C`/`P`/`A` =
Undo/Redo/Cut/Copy/Paste/Select All. `Alt+S` poi `K`/`S`/`O`/`A`/`H`/`F` =
Keyboard/Screen/Fonts/Antialias/Charset Hex/Charset File. La lettera premuta con
`Alt` non finisce mai nel testo e non blocca la tastiera.

`Ctrl+Q` è l'opposto di `Ctrl+W`: il primo propone di salvare ogni tab
modificato, il secondo butta via il lavoro del buffer attivo. `Esc`/la `X` del
popup lasciano l'editor com'è; se il salvataggio fallisce (o `Save As` viene
annullato) l'editor resta aperto e il messaggio spiega cosa è successo. Un
salvataggio di testo codifica con il `Charset File` del tab e **fallisce
lasciando intatto il file di destinazione** se un carattere non è
rappresentabile (non viene mai sostituito con `?`); un salvataggio segue il
symlink fino al file puntato. La `X`
della finestra chiude tutta l'applicazione e chiede una volta per ogni tab
modificato (`No` scarta, `Esc` resta); usare `Ctrl+Q` o `File > Quit` per la
stessa scelta da tastiera.

`F4` non fa nulla: uscire con modifiche non salvate è `Ctrl+W` o il comando
`CANCEL`.

### Mouse e selezione del testo

Nell'area dati:

- `Settings > Selection` sceglie come nasce una selezione: `Block` (predefinita,
  le stesse colonne su ogni riga selezionata, stile mainframe) oppure `Text` (il
  flusso dei text editor: dall'ancora al cursore, con la prima e l'ultima riga
  parziali). La modalità vale per `Shift+frecce` e per il trascinamento del
  mouse; cambiare modalità converte la selezione attiva nel nuovo tipo,
  mantenendo ancora ed estremi (il successivo `Shift+freccia` prosegue nel
  nuovo modello).
- `Shift+frecce` seleziona (`Esc` la cancella). Ancora e cursore sono **confini
  di inserimento**, come in un text editor: `Shift+Right` sul primo carattere
  di una parola ne seleziona uno solo e lascia il cursore sulla cella
  successiva, `Shift+Left` seleziona il carattere precedente, e un
  `Shift+Down`/`Shift+Up` verticale è un vero blocco di una colonna (in `Text`
  seleziona il resto della riga più l'inizio della successiva). La
  selezione è ancorata alle celle del file: lo scroll (tasti o rotellina,
  verticale o orizzontale) non la modifica e non la cancella, si sposta con il
  testo e può uscire dalla finestra; `Ctrl+C`/`Ctrl+X` la usano comunque. Dopo
  uno scroll il cursore è su un'altra cella, quindi il successivo
  `Shift+freccia` inizia una selezione nuova invece di allungare quella
  vecchia.
- La rotella del mouse sposta il testo di **tre righe dati per scatto**
  (positivo = giù), come un `F7`/`F8` «fino»: il cursore resta sulla sua cella
  dello schermo e le righe nascoste vengono saltate. La quantità è fissa e
  indipendente da `Scroll ===>`; solo verticale, e la rotella è ignorata
  quando la tastiera è bloccata.
- Un doppio clic seleziona la parola sotto il cursore (il cursore va all'inizio
  della parola). Trascinando con il tasto sinistro si seleziona dalla cella del
  click: la cella sotto il mouse è sempre inclusa, il cursore va sulla cella
  successiva andando avanti e resta sulla cella del mouse andando indietro.
- **Il tasto centrale incolla** sulla cella sotto il puntatore: il cursore si
  sposta lì e il testo è inserito esattamente come `Ctrl+V`, quindi valgono
  ancora la modalità overwrite, la riga `I` in sospeso e i limiti dei record
  fissi descritti sotto. Su Unix il testo incollato è la selezione **PRIMARY**
  di X11, con ripiego sugli appunti di sistema quando PRIMARY è vuota e poi
  sul clip interno; `Ctrl+V` legge ancora solo gli appunti di sistema. Ogni
  selezione attiva creata nell'editor (rilascio di un trascinamento col tasto
  sinistro, doppio clic, `Shift+freccia`/per parola/estremi di riga, `Ctrl+A`)
  viene pubblicata automaticamente in PRIMARY (fino al limite di copia di
  8 MiB), così si reincolla col tasto centrale o in un'altra applicazione X11;
  deselezionare lascia PRIMARY invariata, mentre `Ctrl+C`/`Ctrl+X` aggiornano
  gli appunti di sistema, non PRIMARY. Fuori dall'area dati (prefisso, marker,
  righe virtuali) il tasto centrale non fa nulla.
- `Ctrl+C` copia, `Ctrl+X` taglia (svuota le celle), `Ctrl+V` incolla in
  modalità overwrite (estendendo il file). Gli appunti di sistema sono usati in
  entrambe le direzioni, con un fallback interno; taglia/incolla sono
  annullabili. Se l'incolla parte da una riga in sospeso di un `I`, tutto il
  blocco incollato resta **in sospeso** (giallo, senza numeri di riga) e `Enter`
  consolida ogni riga incollata e apre la riga in sospeso successiva sotto il
  blocco.
- `Ctrl+A` (`Edit > Select All`) seleziona tutto il file, comprese le colonne
  oltre la larghezza del terminale: l'evidenziazione e la copia arrivano alla
  riga più lunga. Gli spazi in coda non vengono selezionati, quindi le righe
  copiate finiscono all'ultimo carattere scritto; con i record fissi
  (`--lrecl`) il rettangolo copre l'intero LRECL, padding compreso. Una
  selezione oltre 8 MiB viene rifiutata con `Selection too large`.
- La selezione è ancorata alle **colonne del file**: con lo scroll orizzontale
  il blocco evidenziato si muove con il testo, quindi le celle copiate o
  tagliate sono sempre quelle del file, anche quando non sono visibili.
- `Ctrl+Home` va al primo carattere non blank della riga; `Ctrl+End` va
  **subito dopo l'ultimo carattere** (spazi in coda compresi).
  `Ctrl+Right`/`Ctrl+Left` vanno all'inizio della parola successiva/
  corrente-precedente. Con `Shift` la selezione si estende alla nuova cella
  (`Shift+Ctrl+Right` = fino all'inizio della parola successiva,
  `Shift+Ctrl+End` = fino a dopo l'ultimo carattere, e così via).
- Cosa è una parola dipende dal linguaggio (`Language`): con `Off` è
  l'espressione regolare `\w` (lettere, cifre, `_`); ogni linguaggio aggiunge la
  punteggiatura ammessa nei suoi nomi — COBOL il trattino (`W-DT-OGGI-MM` è una
  parola), JCL i punti dei dataset, Java/C il `$`, CSS/Properties/YAML il
  trattino delle chiavi, XML/HTML `-`, `:` e il punto.
- L'evidenziazione di `FIND` è distinta dalla selezione: `FIND` non
  crea una selezione, non cancella quella personalizzata e sparisce con
  frecce/clic/digitazione (`Esc`); sopravvive allo scroll.

## Menu

| Menu | Voci |
|---|---|
| `File` | New Window, New Tab, Open..., Open Recent, Open Special..., Save, Save As..., End, Cancel, Quit |
| `Edit` | Undo, Redo, Cut, Copy, Paste, Select All |
| `Settings` | Keyboard (`PC`/`HOST`), Screen (modelli 3270 e dimensioni `CxR` forzate), Fonts (font monospaziati, anteprima dal vivo, dimensione 12-26), Antialias (`Off`/`HRGB`/`GASP`), Selection (`Block`/`Text`), Charset Hex, Charset File |
| `Language` | Auto, Off e i linguaggi supportati |
| `Help` | Keys (F1), Line commands, Primary commands, Primary extensions, About |

`File > New Window` avvia un processo indipendente con un buffer vuoto.
`File > New Tab` (`Ctrl+T`) apre un tab vuoto nella stessa finestra; una cella
`+` dopo l'ultimo tab fa lo stesso. `Open...` carica un file in un **nuovo
tab**, tranne quando il tab attivo non mostra alcun file (avvio senza
argomenti, o un tab vuoto appena aperto): allora il file viene caricato qui,
così non resta un terminale vuoto. Il trascinamento di file dal file manager
si comporta come `Open...`: il primo file va nel tab
attivo se è vuoto e non modificato, gli altri aprono un tab ciascuno. `Open
Special...` segue la stessa regola dei tab con un selettore su una riga che
offre `Fixed`, `LRECL`, `View` e `Charset`. Senza `Fixed` la combo è la lista
`Charset File`, il charset scelto vale per lettura e scrittura di quel tab e un
single-byte non biunivoco produce un avviso in status bar. Con `Fixed` il file
è letto come record di `LRECL` byte (default 80, intervallo valido 1..32760) e
la combo tiene solo charset
single-byte **biunivoci** da `Charset File` + `Charset Hex`, sostituendo un
base EBCDIC con la variante `-B`; lettura e scrittura usano lo stesso charset.
Un charset scelto che non è nelle liste salvate diventa per quel tab una voce
temporanea selezionata, mai salvata. `File > Open Recent` elenca gli ultimi
dieci file aperti per la modifica (il più recente in alto; le `VIEW` non
vengono registrate), una voce per file con etichetta `nome [directory]
charset` — con la lunghezza del record appesa alla directory per i record
fissi, ad esempio `data.bin [/tmp:250] IBM1047`. Un click riapre il file con il
charset e l'`LRECL` memorizzati, con le regole di `Open Special`, così il
formato sopravvive. La lista è condivisa da tutte le finestre e si rilegge
all'apertura del menu; un file che non esiste più viene tolto subito, mentre
uno temporaneamente illeggibile (un mount offline) viene solo nascosto, e le
voci non aperte da più di 90 giorni scadono. Il sottomenu è disabilitato quando
è vuoto; `Clear List` (ultima voce, dopo un separatore) lo svuota per tutte le
finestre. `End`,
`Cancel` e l'icona di chiusura di un tab chiudono quel tab; l'ultimo chiude
l'applicazione.

Aprire un file già aperto in un altro tab della stessa finestra **nello stesso
modo** è un errore: l'editor lo segnala e passa a quel tab (`EDIT` al tab
`EDIT`, `VIEW` al tab `VIEW`). Una `VIEW` di un file aperto per la **modifica**
è invece permessa e apre un nuovo tab in sola lettura, con un avviso nella riga
di stato: lo stesso file può quindi essere modificato e visto in sola lettura
contemporaneamente, e un `EDIT` di un file mostrato in `VIEW` apre la copia
modificabile. Un file già aperto in modifica in **un'altra finestra** (un altro
processo) viene riconosciuto dal registro per utente in `~/.mvsedit/open`:
l'editor chiede prima di aprire una seconda copia modificabile (`Apri comunque`
/ `Annulla`, default `Annulla`). Con un file aperto l'editor ne controlla lo
stato su disco ogni due
secondi: se è stato modificato o cancellato fuori dall'editor compare una
finestra con `Ricarica`, `Confronta`, `Mantieni`, `Salva con nome...` e
`Annulla`. `Ricarica` sostituisce il contenuto del tab con il file su disco
conservando posizione del cursore, formato (testo/fixed/VIEW) e charset del tab;
se il tab ha modifiche non salvate il pulsante dice `Ricarica (scarta le
modifiche)`, così è chiaro che ricaricare le perde. `Confronta` apre un diff
unificato di sola lettura fra il contenuto dell'editor
e il file su disco (numeri di riga, conteggio di righe aggiunte e rimosse, `Esc`
chiude) e poi richiede di nuovo la scelta: confrontare non risolve mai il
conflitto da solo. `Mantieni` accetta lo stato attuale del disco, così `SALVA` lo
sovrascrive, ma una nuova modifica esterna richiede di nuovo. `Annulla` non
accetta nulla: il conflitto resta aperto e il prossimo `SALVA` richiede di
nuovo. Nulla viene mai sovrascritto o ricaricato in silenzio: `SALVA` ricontrolla il file prima di
scrivere, quindi una modifica sfuggita al controllo apre comunque la finestra
invece di distruggerla.

`Settings > Fonts` apre il selettore di font di sistema con i font monospaziati
installati e un'anteprima dal vivo; `Apply` mostra subito, `OK` conferma,
`Cancel` ripristina. Solo la dimensione segue il font del terminale: la barra
dei menu e i menu a discesa mantengono font e colori dell'interfaccia.

`Settings > Charset Hex` e `Settings > Charset File` sono descritti in
[Set di caratteri](#set-di-caratteri).

## Localizzazione

Le finestre di popup — conferme, campo LRECL, selettore dei charset, scelta del
font, le cinque pagine di Aiuto e finestre native di scelta file — sono localizzate
tramite resource bundle Java. `mvsedit.properties` contiene il testo inglese di
base e `mvsedit_it.properties` la traduzione italiana; la lingua segue la
locale della JVM (`-Duser.language=it` per l'italiano), con l'inglese come
ripiego. Menu,
nomi dei comandi e messaggi della status bar restano in inglese, come nel
pannello del mainframe.

## Modifica

Digitare nell'area dati modifica il file. `Backspace`/`Delete` cancellano,
`Insert` commuta insert/overwrite, `Ctrl+Z`/`Ctrl+Shift+Z` annullano/ripetono
(digitazione e taglia/incolla; il menu `Edit` ha le stesse voci). Con una
selezione attiva `Delete`/`Backspace` eliminano davvero il testo selezionato:
in modalità `Block` il resto di ogni riga scorre a sinistra (le righe possono
accorciarsi), in modalità `Text` la coda dell'ultima riga si attacca alla prima
e le righe intermedie spariscono; sui record fissi un'unione oltre LRECL viene
rifiutata. `Ctrl+X` resta il taglio ISPF: copia e svuota le celle, senza
spostare testo né eliminare righe.

`SAVE` scrive le righe (la status bar mostra `| Saving name NN%`, aggiornata
ogni 250 ms sia in memoria sia in EDIT su disco), `END`/`F3` chiude (con un file
modificato chiede prima se salvarlo, `Sì` è il default; `No` esce scartando le
modifiche), `CANCEL`/`Ctrl+W` chiude scartando le modifiche (con conferma).

### Comandi di riga (prefisso)

Digitare un comando nel campo prefisso di sei celle e premere `Enter`. Conteggi
e blocchi sono supportati (`C3`, `I5`, `CC..CC`, `MM..MM`, ...).

| Comando | Significato |
|---|---|
| `I[n]` | inserisce `n` righe (una senza numero) |
| `D[n]` | cancella `n` righe |
| `DD..DD` | cancella il blocco tra i due marcatori |
| `C[n]` / `CC..CC` | copia `n` righe / il blocco |
| `M[n]` / `MM..MM` | sposta `n` righe / il blocco |
| `A[n]` / `B[n]` | copia/sposta dopo / prima della riga marcata, ripetuto `n` volte |
| `O[n]` / `OO..OO` | sovrappone a `n` righe / al blocco |
| `R[n]` / `RR[n]` | ripete la riga / il blocco `n` volte subito dopo |
| `X` / `XX..XX` | esclude righe dalla visualizzazione |
| `S` / `SS..SS` | mostra righe escluse |
| `F` / `L[n]` | mostra la prima / ultima `n` righe di un gruppo escluso |
| `UC[n]` / `UCC` / `UCUC` | maiuscole su `n` righe, o sul blocco tra due marcatori |
| `LC[n]` / `LCC` / `LCLC` | minuscole su `n` righe, o sul blocco tra due marcatori |
| `<` / `>` / `<<` / `>>` | spostamento dati a sinistra/destra (solo corpo) |
| `(` / `)` / `((` / `))` | spostamento colonne a sinistra/destra (intera finestra) |
| `TE[n]` | area di inserimento testo sotto la riga |
| `TF[n]` | text flow: rifluisce il paragrafo fino alla colonna `n` |
| `TS[n]` | text split alla colonna del cursore |
| `COLS` | inserisce una riga righello virtuale `=COLS>` sopra |
| `BNDS`/`BOUNDS` | inserisce una riga virtuale `=BNDS>` sopra |
| `TABS`/`TAB` | inserisce una riga virtuale `=TABS>` sopra |
| `HX` / `HXX` | mostra la riga/blocco in esadecimale |
| `MASK` | inserisce una riga virtuale `=MASK>` sopra |
| `.label` | imposta una label sulla riga |

Regole da conoscere:

- `R[n]` ripete la riga subito dopo; `RR[n]` ripete il blocco tra i due
  marcatori `RR` dopo l'ultima riga. `R`/`RR` ripetono soltanto: non sono una
  sorgente per `A`/`B`/`O` (come in ISPF, sono `CC`/`MM` a copiare/spostare).
- Un `DD` isolato aspetta il secondo marcatore (come `CC`/`MM`): il primo
  `Enter` lo lascia nell'area prefisso, cosi' il blocco funziona anche quando i
  due marcatori sono a schermate di distanza (dopo `F7`/`F8`, `LOCATE`,
  `FIND`). Per cancellare una sola riga si usa `D`; un blocco di milioni di
  righe viene rimosso in blocco e, se e' troppo grande per la storia
  dell'undo, la barra di stato dice `- too large for UNDO` (il controllo copre
  anche i byte delle pre-immagini, non solo il numero di righe).
- `A` = dopo, `B` = prima, `O` = sovrapposizione. `A[n]`/`B[n]` inseriscono
  l'intero blocco `n` volte; `O[n]` sovrappone a `n` righe riceventi; `OO..OO`
  sovrappone il blocco tra i due marcatori. La sovrapposizione si comporta come
  ISPF: vengono riempite solo le **celle vuote** delle righe riceventi con le
  colonne corrispondenti della sorgente, il testo esistente non viene mai
  sovrascritto e l'operazione avviene solo dentro i `BOUNDS` correnti. Se le
  righe riceventi sono di più la sorgente si ripete; se sono di meno le righe
  sorgente in eccesso non vengono sovrapposte.
- Il marcatore `Top of Data` accetta `I[n]` (inserisce prima della riga 1) e
  `TE[n]` (area di inserimento testo in cima; un `TE` nudo riempie le righe
  visibili); entrambi chiudono il blocco eventualmente ancora in sospeso. `A`
  su `Top of Data` è un target di copia/move (dopo la cima) e `B` su
  `Bottom of Data` è un target prima dell'ultima riga; su `Bottom of Data` non
  è accettato alcun comando di inserimento.
- `UC[n]`/`LC[n]` convertono la riga marcata (con `n`, la riga e le `n-1`
  successive). `UCC`/`UCUC` e `LCC`/`LCLC` sono comandi di **blocco**: si
  scrive il marcatore sulla prima e sull'ultima riga del blocco e su `Enter`
  viene convertito tutto il blocco, estremi inclusi; le due grafie sono
  equivalenti e si possono mescolare. Un marcatore di blocco isolato aspetta il
  partner, come `CC`/`DD`, quindi il blocco funziona anche dopo `F7`/`F8`,
  `LOCATE` o `FIND`.
- `<`/`>` spostano solo il corpo dell'istruzione (dopo la label, prima di un
  commento in linea), lasciando label e commenti al loro posto. Il corpo si
  muove rigidamente (gli spazi interni non cambiano mai) e una riga di solo
  commento non si muove. Partecipa solo la parte dentro `BOUNDS`. Lo
  spostamento a destra senza spazio nel bound marca la riga `==ERR>`; uno
  spostamento a sinistra si ferma al bound sinistro e può essere parziale
  (`==ERR>` lo segnala).
- `(`/`)` spostano l'intera finestra dei bound e scartano i caratteri che escono
  dal bound opposto (possono tagliare testo).
- Le righe escluse si richiudono in un segnaposto tratteggiato
  `N Line(s) not Displayed` (uno per gruppo). Il segnaposto è una fermata del
  cursore: le sue sei celle a sinistra sono un campo comando di riga con le
  stesse regole del prefisso; il messaggio a destra è protetto. Un comando
  digitato sul segnaposto si applica all'intero gruppo nascosto (`D` cancella
  ogni riga del gruppo, `S`/`SS` lo mostra, `F[n]`/`L[n]` ne mostrano le
  prime/ultime `n` righe, `C`/`M` diventano `C[n]`/`M[n]`, `R[n]` diventa
  `RR[n]`, `UC`/`LC` (e le forme di blocco `UCC`/`LCC`) e `<n`/`>n` si
  ripetono per riga, `A`/`B`/`O` puntano al
  gruppo; `I`, `TE`/`TF`/`TS`, `COLS`, `MASK`, `TABS`, `BOUNDS` e le label sono
  rifiutati con un messaggio rosso).
- Un comando di riga in attesa del partner/destinazione (`C/CC/M/MM` senza
  `A/B/O`, `A/B/O/OO` senza sorgente, blocchi `RR`/`SS`/`<<`/`>>`/`OO` non
  chiusi, un marcatore `UCC`/`LCC` isolato) resta marcato dopo `Enter`: compare l'avviso rosso `MOVE/COPY pending`
  (oppure `No source for A/B/O target` / `Incomplete ... block - mark two
  lines`) e la riga successiva che completa il comando lo esegue. In questo
  stato `FIND`/`LOCATE` funzionano ma `CHANGE` è rifiutato (`CHANGE not allowed
  while MOVE/COPY pending`). `RESET` (qualsiasi forma) o `Esc` due volte
  cancella i marcatori in sospeso.
- Un comando di riga digitato nel prefisso resta esattamente dove è stato
  scritto: spostare il cursore con le frecce, `TAB` o il mouse non ne cambia
  l'aspetto. Viene allineato a destra (come un campo 3270) solo quando `Enter`
  o un tasto funzione chiude la fase di digitazione; è anche il momento in cui i
  comandi in sospeso vengono eseguiti. I campi scrivibili di `Top of Data`,
  `Bottom of Data`, delle righe messaggio `N Line(s) not Displayed` e delle
  righe `=COLS>`/`=BNDS>`/`=TABS>`/`=MASK>` seguono la
  stessa regola. Una cella di prefisso vuota non è un
  comando: digitare uno spazio o cancellare un comando fino a lasciare i blank
  lo elimina, quindi non segnala un prefisso non valido e non blocca gli altri
  comandi di riga.
- `I`, `X`/`XX`, `S`/`SS`, `COLS`, `MASK`, `TABS`, `BOUNDS`, `HX` sono solo
  visualizzazione dove applicabile: non scrivono mai nel file e non impostano
  il marcatore di modifica.
- Un `I` singolo (senza conteggio) lascia la riga inserita **in sospeso**: al
  posto del numero di riga compaiono sei apostrofi rossi. Con tab software
  definite il cursore parte dalla prima tab e ogni `Enter` lo porta alla tab
  successiva della stessa riga in sospeso (senza ritorno circolare); solo
  `Enter` sull'ultima tab trasforma la riga in una riga normale (creandone
  un'altra in sospeso sotto) oppure, se non è stato scritto nulla, la elimina e
  chiude la sequenza. Senza tab, digitando sulla riga e premendo `Enter` questa
  diventa subito una riga normale; `Enter` su una riga in sospeso mai
  compilata (vuota, o ancora il template della maschera) la
  elimina (una riga vuota non viene mai inserita), mentre uno spazio digitato
  conta come contenuto e la riga resta. `Enter` gestisce la riga in
  sospeso anche quando il cursore è stato spostato su un'altra riga con le
  frecce: la riga viene consolidata o rimossa come se si fosse sull'ultima tab,
  e il cursore resta sulla propria riga. Un nuovo `I`, `I[n]`, `TS` o `TE`
  chiude prima il blocco ancora aperto, qualunque sia (un `I` singolo, un batch
  `I[n]`/`TS` o un'area `TE`): le righe mai compilate spariscono, una con testo
  (uno spazio digitato compreso) diventa normale e solo dopo parte il nuovo
  blocco. Esiste un solo blocco in sospeso alla volta. `I[n]` con `n>1`
  inserisce `n` righe in sospeso e il primo `Enter` elimina quelle mai compilate e
  trasforma le altre in righe normali (non viene creata un'ulteriore riga in
  sospeso); `I1` inserisce una riga normale. `RESET` chiude una sequenza in
  sospeso. Quando la nuova riga in sospeso finirebbe sotto lo schermo, il testo
  scorre verso l'alto una riga visibile per volta; le righe nascoste e quelle di
  servizio (`=COLS>`, `=BNDS>`, `=TABS>`, `=MASK>`, hex) sono considerate.
- `TS[n]` divide la riga marcata alla colonna del cursore e sposta la seconda
  metà sulla riga successiva, inserendo `n` righe vuote in sospeso nel mezzo.
- `TE[n]` apre un'area di inserimento testo di `n` righe sotto la riga marcata:
  il testo va a capo automaticamente al bound destro e `Enter` inizia un nuovo
  paragrafo; `Enter` su una riga mai compilata chiude l'area e rifluisce i
  paragrafi su righe normali dentro i `BOUNDS`. Una riga che contiene solo
  spazi digitati conta come paragrafo: diventa una vera riga vuota invece di
  essere scartata. Una parola spezzata dall'andata a capo viene
  ricongiunta (`ch` + `e` diventa `che`, non `ch e`) e il rientro prima del
  bound sinistro resta su ogni riga rifluita. Aprire un `TE` chiude un'area
  `TE` ancora aperta e, come un nuovo `I`/`I[n]`/`TS`, ogni blocco di
  inserimento in sospeso (un solo blocco in sospeso alla volta). Le righe in
  sospeso di `TE` (e di
  `I`/`I[n]`) sono gialle finché `Enter` non le rende righe normali, poi
  prendono i colori dell'highlight.
- `TF[n]` rifluisce il paragrafo che inizia alla riga marcata (fino alla prima
  riga vuota, dentro i `BOUNDS`) alla colonna finale `n` (predefinita: il bound
  destro).
- `COLS` inserisce una riga righello virtuale `=COLS>` **sopra** la riga
  marcata: una label rossa nel prefisso e un righello bianco nei dati (colonna
  5, 15, ... `+`; colonna 10, 20, ... la cifra delle decine; altrimenti `-`).
  Non viene scritta nel file, scorre con la sua riga ed è una fermata del
  cursore; `D` (`DELETE`/`DEL`) digitato nel suo campo comando di riga e
  confermato con `Enter` rimuove la riga, mai la riga dati (il righello è solo
  visuale); anche `RESET` la rimuove.
- `BNDS`/`BOUNDS` inserisce una riga virtuale `=BNDS>` sopra la riga marcata con
  `<` sul bound sinistro e `>` su quello destro (colonne dati, base 1). Non
  viene scritta nel file; il comando la commuta e la riga è modificabile:
  digitando `<` o `>` si sposta quel bound alla colonna sotto il cursore, gli
  altri caratteri sono ignorati. `<` deve restare a sinistra di `>`. `D`
  (`DELETE`/`DEL`) digitato nel suo campo comando di riga e confermato con
  `Enter` rimuove la riga, mai la riga dati (i bound restano nel profilo);
  anche `RESET` la rimuove.
- `TABS`/`TAB` inserisce una riga virtuale `=TABS>` sopra la riga marcata con i
  marcatori di tabulazione digitati nella sua area dati: `-` o `_` definisce una
  tab software e `*` una tab hardware; uno spazio cancella il marcatore sotto il
  cursore. Due o più marcatori software consecutivi formano un **campo
  software**; `Enter` porta il cursore al primo carattere non blank del campo
  successivo (o all'inizio del campo quando è tutto blank) anche con la
  modalità tabs spenta; sulla riga in sospeso di un `I` le tab vengono
  percorse da sinistra a destra e la riga diventa definitiva solo dopo
  l'ultima. Con la modalità tabs accesa (`TABS ON`), `Tab`/
  `Shift+Tab` spostano il cursore una colonna a destra della `*` successiva/
  precedente. `D` (`DELETE`/`DEL`) digitato nel campo comando di riga della
  riga e confermato con `Enter` rimuove la riga, mai la riga dati. Le
  definizioni vivono nel profilo di sessione: la riga non viene scritta nel
  file, `D`/`RESET` la nascondono ma i marcatori restano, quindi mostrandola di
  nuovo tornano. Il clone non ha attribute byte, quindi `TABS STD` e `TABS ALL`
  differiscono solo nel messaggio e in `PROFILE`; il carattere logico di tab non
  è usato. `TABS ON|OFF|STD|ALL` sulla riga comando imposta la modalità (vince
  l'ultimo operando; il default è `TABS ON STD`).
- `MASK` inserisce una riga virtuale `=MASK>` sopra la riga marcata, con la
  maschera digitata nella sua area dati. `Enter` conferma il testo come maschera
  della sessione; la maschera viene applicata a ogni riga creata da `I`/`I[n]`
  (e alla prima riga di un dataset vuoto), alle righe di un'area di text entry
  `TE` e alle righe di un text split `TS` (la coda spostata mantiene le sue
  colonne sopra la maschera). Dopo un inserimento il cursore va al primo
  carattere non blank della maschera, pronto per scriverci sopra. Con `I` anche
  ogni riga di continuazione viene pre-alimentata con la maschera; `Enter` su
  una riga rimasta identica alla maschera (o svuotata) la rimuove e termina
  l'inserimento, mentre `Enter` dopo una modifica la conserva e apre la riga
  mascherata successiva. `D`
  (`DELETE`/`DEL`) digitato nel campo comando di riga e confermato con `Enter`
  rimuove la riga, mai la riga dati; senza `Enter` il testo in sospeso viene
  scartato e resta la maschera precedente. La maschera vive nel profilo di
  sessione: la riga non viene mai scritta nel file e `D`/`RESET` la nascondono
  ma conservano la definizione. Si mostra una sola riga `=MASK>` alla volta.
- `HX`/`HXX` mostrano righe esadecimali sotto la riga/il blocco marcato; vedere
  [Visualizzazione esadecimale](#visualizzazione-esadecimale).

Label: `.NOME` nel prefisso imposta una label; `LOCATE .NOME` (o `L .NOME`) ci
va. `.ZFIRST`/`.ZLAST` sono label virtuali di sistema per la prima/ultima riga
dati e funzionano in ogni comando che accetta label.

### Righe virtuali e BOUNDS

`BOUNDS a b` sulla riga comando imposta le colonne dati sinistra/destra usate da
`FIND`, `CHANGE`, gli spostamenti e `SORT`; `BOUNDS *` (o `MAX`) è l'intero
record; senza operandi riporta il valore corrente. Il default è `1 LRECL`.
`BOUNDS`/`BNDS`/`BND`/`BOU` nel prefisso inserisce la riga modificabile
`=BNDS>` descritta sopra.

`LRECL n` imposta la larghezza record (massimo numero di caratteri per riga),
esattamente come il doppio clic sull'etichetta della status bar:
`1 <= n <= 2147483647`, altrimenti il comando è rifiutato con un messaggio
nella status bar. Senza operando riporta la larghezza corrente. In modalità a
record fissi (`--lrecl`, EDIT o VIEW) la larghezza è un attributo del file e
non si cambia.

`MODEL n|CxR` cambia la dimensione del terminale mentre l'editor è in esecuzione,
con gli stessi valori dell'opzione `--model`: un numero di modello 3270 (`2` =
80x24, `3` = 80x32, `4` = 80x43, `5` = 132x27) oppure una misura personalizzata
come `100x40` (40..255 colonne, 12..64 righe). Senza operando riporta la
dimensione corrente; un valore non valido lascia lo schermo com'è e mostra un
messaggio rosso. La geometria scelta viene ricordata tra le sessioni e il
sottomenu `Settings > Screen` la segue: accanto ai quattro modelli compare
**una sola** voce personalizzata (la misura `CxR` corrente), che sparisce non
appena si seleziona un modello standard.

`START [FB [n]] [charset]` apre un nuovo tab vuoto nella finestra corrente (come
`File > New Tab`, ma con il formato scelto). La sintassi è
`START ([FV]B? (n)?)? (charset)?`: senza operandi il nuovo tab eredita charset,
LRECL e formato a record fissi dal tab corrente. `V`/`VB` creano un tab
testuale con LRECL `n` (80 se omesso) e `F`/`FB` un tab a record fissi il cui
LRECL diventa un attributo del file non più modificabile (80 se omesso,
intervallo valido 1..32760); il
suffisso `B` non ha effetto (viene dalla sintassi di definizione dei file sul
mainframe). Il solo charset mantiene formato e LRECL del tab corrente. Il
charset esplicito segue le regole del formato: per il testo deve essere un
charset di `Charset File` (niente EBCDIC, UTF-16 o charset con stato), per i
record fissi deve essere single-byte e biunivoco (un base EBCDIC del gruppo A
diventa la variante `-B`). Il charset ereditato viene rivalidato allo stesso
modo, quindi `START F` dentro un tab UTF-8 viene rifiutato con un messaggio
rosso invece di aprire un tab fisso con un charset inutilizzabile. Esempi:
`START`, `START V 80`, `START FB 1024 ibm1047`.

`EDIT [path] [V|VB|F|FB][n] [CHARSET nome]` apre un altro file in questa
finestra, come la sessione ISPF annidata (la barra dei tab è la pila delle
sessioni); `VIEW` fa lo stesso in sola lettura. Il formato segue `START`: senza
formato il file è testuale, `V`/`VB` forzano il testo e `F`/`FB` i record fissi,
con LRECL 80 quando il numero manca. Il numero può essere attaccato o separato
(`F1024`, `F 1024`) e il suffisso `B` non ha effetto. Per il testo il numero è
accettato per simmetria; la larghezza segue comunque la riga più lunga. Un
token di formato con cifre è sempre un formato; un `F`/`V`/`FB`/`VB` da solo è
il nome di un file a meno che non ci sia un altro operando, quindi un file
chiamato `f80` richiede
`EDIT 'f80'` (oppure `./f80`). Senza path, o con una directory, il pannello
`Open Special` parte da lì (la directory del tab attivo, la home quando il tab
è vuoto); per `VIEW` la casella `View` è preselezionata, per `F`/`FB` lo sono
`Fixed` e la LRECL. Un path relativo parte dalla directory del tab attivo,
`~`/`~/...` si espandono nella home e gli spazi richiedono gli apici:
`EDIT 'mia dir/mio file.txt'`. Il charset segue il formato risultante: il testo
accetta solo charset di `Charset File` (niente EBCDIC, UTF-16 o charset con
stato); i record fissi richiedono un charset single-byte biunivoco (un base
EBCDIC del gruppo A diventa la variante `-B`). Senza `CHARSET` il charset
ereditato viene rivalidato: per il testo quello del tab attivo se ancora
valido, altrimenti `Charset File`; per i fissi quello di lettura di un tab
fixed, altrimenti `Charset File`. Un charset ereditato non valido è un errore,
mai un fallback silenzioso. Un file inesistente è un messaggio rosso e non apre
alcun tab; un tab vuoto e pulito viene sostituito, altrimenti si aggiunge un
nuovo tab. Lo stesso file non può essere aperto due volte nello stesso modo: un
secondo `EDIT` o una seconda `VIEW` sono un errore e passano al tab relativo.
Una `VIEW` di un file già aperto in `EDIT` è permessa: apre un nuovo tab in sola
lettura con un avviso.

`COMPARE [path]` mostra un diff unificato in sola lettura fra il tab corrente e
un file, usando formato e charset di lettura del tab: un tab testuale legge il
file come testo, un tab a record fissi legge record dello stesso LRECL (con i
`0x00` finali rimossi). Senza path si apre il file chooser. La finestra usa il
font del terminale, è selezionabile e si chiude con `Esc`; un file mancante o
illeggibile, o troppo grande per un confronto riga per riga, produce solo un
messaggio in status bar. `COMPARE` non modifica né il buffer né il file.

`COPY [path] [AFTER|BEFORE label] [CHARSET nome]` copia un file **dentro** il
tab corrente, come il `COPY` di ISPF: la destinazione è la riga con la label o
le marche di riga `A`/`B`, e un tab vuoto non ne richiede una. Senza path si
apre il file chooser. Il file è letto come testo con il charset di lettura del
tab o con il `CHARSET` esplicito; in un tab a record fissi una sola riga di
origine più lunga del LRECL rifiuta l'intero comando (niente troncamenti).
`COPY` è rifiutato in VIEW ed è un singolo passo di undo.

`CREATE [path] [labela labelb] [CHARSET nome]` scrive le righe selezionate in un
file e fallisce se il file esiste già; `REPLACE` lo sovrascrive (o lo crea). La
selezione è il range di due label, le righe marcate `C`/`CC` o `M`/`MM`, oppure
l'intero buffer quando non c'è né l'uno né l'altro (come `CUT`); `M` sposta le
righe, che vengono tolte solo dopo una scrittura riuscita. Senza path si apre il
dialogo di salvataggio. Il file corrente, un file aperto in EDIT in un altro tab
e uno aperto in EDIT in un'altra finestra sono rifiutati (indicare un altro file
oppure usare SAVE / SAVE AS). Un tab testuale scrive righe di testo con il
Charset File del tab o il `CHARSET` esplicito; un tab a record fissi scrive
record di LRECL byte e una riga più lunga del LRECL rifiuta l'intero comando. La
scrittura è atomica, quindi un errore lascia il target intatto. In VIEW sono
accettati `C`/`CC`, un range di label e l'intero buffer (`M`/`MM` sono
rifiutati).

Un tab non ancora legato a un file (`noname`) prende il nuovo nome quando viene
scritto l'intero buffer (nessuna label, nessuna marca di riga): etichetta del
tab, titolo della finestra, `Ctrl+S` e nome proposto da `Save As` usano tutti il
target. Il buffer diventa pulito (il disco contiene esattamente il suo
contenuto) senza perdere la cronologia undo, e il charset di un `CHARSET`
esplicito diventa il `Charset File` del tab, così un salvataggio successivo
mantiene la stessa codifica. Un tab che modifica già un file non viene mai
rinominato da `CREATE`/`REPLACE`, e nemmeno una selezione parziale lega il tab
(un `SAVE` successivo sovrascriverebbe il file con un contenuto diverso).

## Comandi primari

Digitare sulla riga `Command ===>` e premere `Enter`:

`FIND`, `CHANGE`, `EXCLUDE`, `FLIP`, `SHOW`, `HIDE`, `LOCATE`, `UP`, `DOWN`,
`LEFT`, `RIGHT`, `TOP`, `BOTTOM`, `RESET`, `DELETE`/`DEL`, `SORT`, `TRIM`,
`LABEL`, `CAPS`, `NUM`, `BOUNDS`, `LRECL`, `MODEL`, `START`, `EDIT`, `VIEW`,
`LOCK`, `UNLOCK`, `COMPARE`, `COPY`, `CREATE`, `REPLACE`, `COLS`, `RENUM`,
`HEX`, `NULLS`, `TABS`, `PROFILE`, `UNDO`, `REDO`, `SAVE`, `END`, `CANCEL`,
`CUT`, `PASTE`, `RETRIEVE`, `TREE`, `JTREE`, `STRUCT`, `STRUCTURE`, `HELP`,
`HILITE`.

Il menu Help divide questo riferimento in due pagine: `Help > Primary commands`
contiene i comandi ISPF e `Help > Primary extensions` le estensioni del clone
e le differenze deliberate.

`TREE`, `JTREE`, `STRUCT`/`STRUCTURE`, `TRIM`, `LOCK`/`UNLOCK`, `LRECL`,
`MODEL` e `START` sono **estensioni del clone**, non comandi primari ISPF;
anche `HEX RW`/`HEX RO` e il significato di `NULLS ON|OFF` differiscono da ISPF
(vedere [Limiti noti e differenze deliberate da
ISPF](#limiti-noti-e-differenze-deliberate-da-ispf)).

`MOVE` è riconosciuto ma non applicabile localmente; `COPY`, `CREATE` e
`REPLACE` sono descritti sopra.

### Più comandi su una riga

Un'estensione del clone permette di incatenare più comandi primari sulla riga
`Command ===>`, separati da un punto e virgola:

```
X ALL; F FOO ALL
```

I comandi vengono eseguiti da sinistra a destra sullo stesso buffer e la riga
di stato mostra il messaggio dell'ultimo comando eseguito. La sequenza **si
ferma al primo comando che fallisce** (comando o operando non valido, rifiuto
in VIEW) e a un comando che apre una finestra o cambia tab: `TREE`, `JTREE`,
`STRUCT`, `STRUCTURE`, `HELP`, `MODEL`, `START`, `EDIT`, `VIEW`, `COMPARE`,
`END`, `CANCEL`. I comandi di riga in sospeso vengono eseguiti una sola volta,
prima del primo comando.

Un punto e virgola dentro un operando fra apici fa parte dell'operando e non
separa i comandi: `FIND 'A;B'`, `EDIT 'dir;1/file.txt'`. I segmenti vuoti sono
ignorati, quindi un `;` finale non è un errore. La cronologia conserva l'intera
riga, quindi `RETRIEVE` e `=` restituiscono la sequenza come è stata digitata.

### FIND

```
FIND string [.labela .labelb] [NEXT|ALL|FIRST|LAST|PREV]
                            [CHARS|PREFIX|SUFFIX|WORD] [X|NX]
                            [start_col | left_col right_col]
```

- Gli operandi possono comparire in qualsiasi posizione, anche prima della
  stringa (`FIND ALL MIMIC` cerca `MIMIC`). Le parole chiave (`NEXT ALL FIRST
  LAST PREV CHARS PREFIX PRE SUFFIX SUF WORD CHAR X NX`) sono sempre operandi;
  per cercarne una come testo la si quota (`FIND 'ALL'`). Il primo token non
  operando è la stringa; un token non operando in più dà `Invalid FIND operand`.
- Forme della stringa (la lettera di tipo può precedere o seguire gli apici):

  | Forma | Significato |
  |---|---|
  | `text` / `'text'` | ricerca senza distinzione di maiuscole/minuscole (predefinita) |
  | `C'text'` | ricerca esatta, con distinzione |
  | `X'hex'` | byte, decodificati con `Settings > Charset Hex` |
  | `P'picture'` | stringa picture (vedere sotto) |
  | `R'expr'` | espressione regolare Java, senza distinzione |
  | `RC'expr'` | espressione regolare Java, con distinzione |

- `X'..'`: `X'40'` è uno spazio in `IBM037`/`IBM280`/`IBM1047` e `@` in
  `ISO-8859-1`; un byte che non esiste nel charset scelto è un errore. Cambiare
  il charset vale anche per `RFIND`.
- Stringhe picture: ogni posizione è una classe — `=` qualsiasi, `¬` non
  blank, `.` non visualizzabile, `#` cifra 0-9, `-` non cifra, `@` lettera, `<`
  minuscola, `>` maiuscola, `$` non alfanumerico; ogni altro carattere vale per
  se stesso. La lunghezza del match è la lunghezza della picture.
- Le espressioni regolari supportano `. * ? + | \ [] [^] {m} {m,u} {m,} ()` e
  possono avere lunghezza variabile; l'intero match deve stare nella finestra di
  colonne e nei `BOUNDS`. Un'espressione non valida dà `Invalid regular
  expression`; una regex non è ammessa come string2 di `CHANGE`, ma una string2
  testo o `C'..'` può riferirsi ai suoi gruppi (`$1`, `$2`, ...) come descritto
  nella voce `CHANGE`.
- Direzione: un nuovo comando parte dall'alto (`NEXT`, predefinito, `FIRST`)
  o dal basso (`PREV`, `LAST`). `ALL` conta tutte le occorrenze e si posiziona
  sulla prima. `RFIND`/`F5`/`=` continuano dal cursore nella direzione
  originale; alla fine dicono `Bottom of data reached`/`Top of data reached` e
  la pressione successiva riparte dall'estremo opposto. `RESET FIND` spegne
  l'evidenziazione (anche quella rossa di un `CHANGE` in sospeso): la ricerca
  resta disponibile a `RFIND` e il successivo `FIND`/`F5`/`F6` la riaccende.
- L'evidenziazione segue il testo: inserendo o cancellando righe sopra quella
  trovata il mark si sposta nella nuova posizione (sparisce se la riga trovata
  viene eliminata).
- Se la riga trovata è già visibile il cursore si muove senza scroll;
  altrimenti il testo scorre in modo che la riga trovata diventi la seconda
  riga dati visibile. Vale per `FIND`, `FIND ALL`, `CHANGE`/`RCHANGE` ed
  `EXCLUDE`.
- Le scansioni lunghe si annunciano subito nella barra di stato
  (`FIND: | 12% (240000/2000000 lines)`) e si aggiornano ogni 250 ms con uno
  spinner, la percentuale e, per `ALL`, le occorrenze trovate/cambiate. Alla
  fine torna il solito messaggio di risultato.
- `Esc` interrompe una `FIND`/`FIND ALL`/`CHANGE`/`CHANGE ALL`/`EXCLUDE ALL`
  lunga al successivo controllo ogni 1000 righe: le righe già lette restano (una
  `CHANGE ALL` parziale conserva le sostituzioni già fatte) e la barra di stato
  dice che è stata interrotta, ad esempio
  `1000 occurrences changed (interrupted)`. I tasti digitati durante la
  scansione vengono ignorati; viene letto solo `Esc`.
- `PREFIX`/`SUFFIX`/`WORD` vincolano l'inizio o la fine della parola (delimitatore
  è qualsiasi carattere non alfanumerico); `CHARS` è il predefinito.
- `X`/`NX` cercano solo righe escluse/non escluse; una riga trovata diventa
  visibile.
- Colonne: un numero = la stringa deve iniziare lì; due numeri = una finestra
  `left right` in cui deve cadere l'intero match (i `BOUNDS` restano il vincolo
  più stretto). È accettato anche `3,72`.
- `*` come stringa ripete l'ultima stringa cercata; senza una ricerca
  precedente dice `No previous search string`. `FIND ALL` (o `FIND X`) senza
  stringa riusa l'ultima.
- Intervallo: `.labela .labelb` su righe con label; una singola label si estende
  fino a `.ZLAST`. Una label mancante dà `Label .X not found`.
- `EXCLUDE` e `SHOW` usano la stessa sintassi di `FIND`. `EXCLUDE ALL` (`X ALL`,
  `EXC ALL`, ...) non richiede stringa: nasconde ogni riga (o l'intervallo con
  label), come in ISPF. Per cercare la parola letterale `ALL` la si quota
  (`X C'ALL'`). `EXCLUDE` salta le righe già escluse; `FIND` cerca anche quelle
  e ogni occorrenza diventa visibile, quindi un `CHANGE ALL` sulle righe escluse
  le rivela mentre sostituisce.
- Dopo un `EXCLUDE`, `F5`/`=` restano in modalità esclusione e nascondono
  l'occorrenza successiva; la ricerca riprende subito dopo la riga nascosta. Un
  `FIND`, `CHANGE` o `SHOW` (intero file) chiude la catena di esclusione e `F5`
  torna a cercare.
- `RESET X`/`RESET EXCLUDED` mostra di nuovo le righe escluse (`N reset`), come
  `RESET` senza operandi (che cancella anche le righe `=COLS>` e i flag
  `==CHG>`/`==ERR>`). Gli operandi si possono combinare in qualsiasi ordine e
  accettano un range inclusivo di due label o due numeri di riga; vedi la voce
  `RESET` più sotto.
- `HIDE` (`HIDE EXCLUDE`, `HIDE EXCLUDED`, `HIDE EXC`, `HIDE EX`, `HIDE X`)
  rimuove dalla visualizzazione le righe `N Line(s) not Displayed`: le righe
  restano escluse e al loro posto viene sottolineato il campo numero di riga
  della riga precedente; un run nascosto all'inizio sottolinea il marker
  `Top of Data`. `RESET HIDE` ripristina i messaggi. La modalità è stato di
  sessione (non persistito) ed è permessa in VIEW.
- `F5` esegue prima un comando ancora sulla riga comando (come in ISPF): con
  `CHANGE X Y` digitato ma non ancora inviato, `F5` individua la prima `X` senza
  cambiarla (marcatura rossa, `change pending`, la riga comando viene
  consumata), poi `F6` la sostituisce e un altro `F5` va avanti. Il comando
  consumato viene registrato come uno inviato, quindi `F12`/`RETRIEVE` e `=`
  lo ripropongono.

### CHANGE

```
CHANGE string1 string2 [.labela .labelb] [NEXT|ALL|FIRST|LAST|PREV]
                        [CHARS|PREFIX|SUFFIX|WORD] [X|NX]
                        [start_col | left_col right_col]
```

Forme brevi `C`, `CHA`, `CHG`. Entrambe le stringhe possono stare prima o dopo
gli operandi (`CHANGE ALL XYZ ABC`). `string2` è decodificata come `string1`
(`C'..'`, `X'..'`, `''` cancella il match); una parola chiave come `string2`
deve essere quotata.

- `Enter` sostituisce subito la **prima** occorrenza: il cursore va alla fine
  del nuovo testo, il testo cambiato resta evidenziato e la riga diventa
  modificata (annullabile). La catena di modifica resta armata.
- `F5` (catena armata) individua l'occorrenza successiva senza cambiarla, con
  una marcatura rossa e `Found at line N - change pending (F6 change, F5 next)`.
- `F6` (= `RCHANGE`) sostituisce il bersaglio individuato; senza un bersaglio in
  sospeso ripete `CHANGE` sull'occorrenza successiva; senza catena dice
  `No change pending` in rosso. Se la riga è cambiata dopo l'individuazione, `F6`
  la re-individua prima di sostituire.
- A fine dati vale la convenzione di `FIND`: la prima pressione riporta
  `Bottom of data reached`, la successiva riparte dall'alto.
- La catena resta attiva finché non arriva un `FIND`/`EXCLUDE`/`SHOW`;
  `RESET FIND` spegne l'evidenziazione (incluso il mark rosso del `CHANGE` in
  sospeso) e lascia la catena armata: il successivo F5/F6 riaccende la prossima
  occorrenza.
- `CHANGE a b ALL` sostituisce tutte le occorrenze in una volta
  (`N occurrences changed`); ogni riga cambiata riceve un flag `==CHG>` al posto
  del numero di riga, il cursore va alla fine del primo testo cambiato e la
  scansione lavora sul testo originale (così una `string2` che contiene
  `string1` non viene riscritta all'infinito). Le righe che non possono essere
  cambiate ricevono `==ERR>`.
- `==CHG>`/`==ERR>` valgono solo per la sessione (mai salvati). `LOCATE
  CHG`/`LOCATE ERR` salta alla prima riga marcata; `RESET CHANGE` e
  `RESET ERROR` cancellano il rispettivo flag, `RESET` semplice li cancella
  entrambi e `RESET ALL` rimuove anche le label.
- `string2` può essere una picture `P'..'` della stessa lunghezza di `string1`:
  `=` copia il carattere trovato, `>` lo rende maiuscolo, `<` minuscolo, gli
  altri caratteri sono letterali. Una regex non è ammessa.
- Quando `string1` è un'espressione regolare (`R'..'`/`RC'..'`) una `string2`
  testo o `C'..'` può usare i suoi gruppi di cattura: `$1`..`$n` è il gruppo n
  (anche numeri a più cifre), `$0` è l'intero match e `$$` è un `$` letterale.
  Quindi `CHANGE R'(\d{4})-(\d{2})-(\d{2})' '$3/$2/$1'` riscrive `2026-12-13`
  come `13/12/2026`. Un `$` seguito da altro (o a fine stringa) resta letterale,
  così un path come `C:\temp` o `$x` è al sicuro, e `\3` **non** è un
  riferimento di gruppo. Un gruppo che non ha partecipato al match si espande
  nella stringa vuota. Un riferimento oltre il numero di gruppi del pattern è un
  errore prima di toccare il buffer (`Invalid replacement group $3 (the regular
  expression has 2 groups)`). Con una `string1` non-regex `$1` resta testo
  letterale come prima; i byte `X'..'` e le picture `P'..'` non vengono mai
  espansi.
- Intervalli, colonne, `X`/`NX` e la regola sulle parole funzionano come in
  `FIND`. Senza `string2`: `CHANGE needs string1 and string2`.

### DELETE

```
DELETE | DEL [ALL] [labela labelb] [X | NX]
```

- `labela labelb` sono inclusive; per cancellare una singola riga ripetere la
  stessa label (`.A .A`). Una singola label è un errore. Sono accettate
  `.ZFIRST`/`.ZLAST` e, come estensione, numeri di riga al posto delle label
  (`DELETE 3 5`, anche misti: `DELETE .A 12`). È accettata anche la forma
  `labela-labelb` (`.A-.B`, `5-15`).
- Senza intervallo l'intervallo sarebbe l'intero file (`.ZFIRST .ZLAST`), quindi
  `ALL` è obbligatorio: `DELETE ALL` cancella tutto, `DELETE ALL X` le righe
  escluse, `DELETE ALL .A .B NX` le righe non escluse dell'intervallo. Un
  `DELETE` nudo è rifiutato (`DELETE needs a range ... or ALL`).
- `X` cancella solo le righe escluse, `NX` solo quelle non escluse; senza
  `X`/`NX` va via ogni riga dell'intervallo, escluse comprese. `X` e `NX`
  insieme sono un errore.
- `NEXT`, `FIRST`, `PREV`, `LAST` non sono accettati (errore rosso); un terzo
  operando dà `Too many operands in DELETE`.
- Messaggi: `N deleted`. Label sconosciuta, intervallo invertito e riga fuori
  intervallo sono errori rossi che non toccano il buffer e non creano passi di
  undo. Se il filtro `X`/`NX` non trova nulla: `No lines to delete`, nessuna
  modifica.
- Tutte le righe cancellate sono un singolo passo di undo; le righe rimaste
  conservano i loro flag (label, `==CHG>`, escluse) e il file resta modificato.
  Bloccato in VIEW.

### SORT

```
SORT [.ZFIRST | .ZLAST] [labela labelb] [X | NX] [field ...]
SORT [UNIQUE [FIRST|LAST]] [.ZFIRST | .ZLAST] [labela labelb] [field ...]
SORT [FIRSTDUP | LASTDUP | ALLDUPS | NODUPS] [.ZFIRST | .ZLAST]
     [labela labelb] [field ...]
SORT [...] [INCLUDE(cond) | OMIT(cond)] [...]
field := [A|D] start_col [end_col]
INREC/OUTREC := ( start_col,length | SEQNUM,width , ... )
cond := orExpr
orExpr := andExpr ( OR andExpr )*
andExpr := atom ( AND atom )*
atom := ( cond ) | start_col,length,op,'letterale'
op := EQ | NE | LT | LE | GT | GE
```

- Senza operandi: un campo = l'intera parte dentro i `BOUNDS`, ascendente;
  confronto byte per byte con il `Charset Hex` (single-byte) sui dati dentro i
  bound.
- `A`/`D` = ascendente/discendente, scritto **prima** delle colonne del campo;
  è opzionale e un campo senza di esso è ascendente, quindi
  `SORT 65 70 D 30 50` sono due campi (65-70 ascendente, 30-50 discendente).
  Una direzione senza colonne dopo è un errore (`SORT 65 70 A`).
- `start_col [end_col]` sono colonne dati dentro i bound; senza colonna finale
  il campo arriva al bound destro; con più campi servono sia inizio sia fine,
  i campi non possono sovrapporsi e sono ammessi al massimo cinque campi,
  confrontati nell'ordine in cui sono scritti (per esempio
  `SORT .A .B A 65 70 D 30 50` ordina per colonne 65-70 ascendente, poi 30-50
  discendente).
- `X` ordina solo le righe escluse, `NX` solo quelle non escluse; senza
  `X`/`NX` si ordina tutto. `X`/`NX` **non** sono accettati insieme a un filtro
  (`UNIQUE`, `FIRSTDUP`, `LASTDUP`, `ALLDUPS`, `NODUPS`): il comando viene
  rifiutato con `SORT <opzione> cannot be combined with X or NX` e il file
  resta intatto.
- `.ZFIRST`/`.ZLAST` = l'intero file; `labela labelb` = le righe tra le due
  label.
- L'ordinamento segue sempre il `Charset Hex`, anche con `HEX OFF`:
  `ISO-8859-1` dà `0` < `A`, mentre `IBM037` dà `A` < `0`. Un carattere
  non rappresentabile nel charset segue tutti i caratteri rappresentabili.
- I bound contano: solo la parte della riga dentro i bound si muove; le colonne
  fuori restano dove sono. Con i bound predefiniti (1..LRECL) si scambiano le
  righe intere, come sul mainframe.
- I flag di riga (label, `==CHG>`, escluse) viaggiano con i dati.
- L'ordinamento è stabile e `UNDO` ripristina l'ordine. Un intervallo oltre il
  budget di memoria viene ordinato con un merge esterno cifrato: le righe si
  leggono a blocchi, finiscono in run temporanei nella cartella di swap e
  vengono fuse. In un file aperto in **EDIT su disco** la piece table applica
  la permutazione in modo pigro (nessuna copia riga per riga); in un tab **in
  memoria** le righe vengono riordinate sul posto con lo stesso merge, senza
  convertire il tab in EDIT su disco. Entrambi i percorsi scartano la storia
  undo e riportano `Sorted - too large for UNDO`; `Esc` interrompe il merge
  (`Sort interrupted`) lasciando le righe com'erano. Nella cartella di swap
  gira un solo merge esterno alla volta: un secondo `SORT` riporta `SORT:
  swap space busy (another SORT is running) - try again later` e non cambia
  nulla. Lo spazio richiesto è valutato sulle righe che partecipano davvero al
  sort e, quando l'ordine finale vive su disco, anche sul suo file; se lo swap
  si riempie durante il merge il sort si ferma con `SORT: not enough swap space
  (disk full)` e le righe restano com'erano.
- **`INCLUDE(...)` e `OMIT(...)` (estensione ridotta di DFSORT)** filtrano le
  righe dell'intervallo di label prima di `INREC`, dell'ordinamento e dei
  filtri sui duplicati. L'operando può comparire ovunque tra gli operandi di
  `SORT`; se ne accetta uno solo (`Specify only one INCLUDE or OMIT`), non si
  combina con `X`/`NX` (`SORT INCLUDE cannot be combined with X or NX`) e
  richiede l'intero record nei `BOUNDS` (`BOUNDS *`).
  - `INCLUDE(condizione)` tiene le righe in cui la condizione è vera,
    `OMIT(condizione)` le scarta. La condizione è un'espressione booleana:
    `OR` ha precedenza minore di `AND` (`AND` lega più stretto), le parentesi
    raggruppano e `NOT` non esiste. Un confronto è
    `start_col,length,op,'letterale'` con `op` tra `EQ`, `NE`, `LT`, `LE`,
    `GT`, `GE`. Parole chiave e operatori non distinguono le maiuscole; gli
    spazi fuori dal letterale tra apici sono ignorati. Non c'è un wrapper
    `COND` né un token di formato (`CH` è sempre implicito, con il
    `Charset Hex`).
  - `start_col` e `length` sono colonne 1-based sul record originale
    (`length > 0`; le colonne devono stare nel record, altrimenti il comando è
    rifiutato prima di ogni modifica); un campo corto o una riga corta vengono
    completati con spazi fino a `length`. Il confronto è byte per byte con lo
    stesso `Charset Hex` delle chiavi di sort (anche con `HEX OFF`).
  - Il letterale tra apici conserva spazi, virgole, parentesi e maiuscole; un
    apostrofo si scrive `''` e la sua lunghezza deve essere uguale a
    `length`.
  - Si filtrano solo le righe dell'intervallo di label scelto; le righe fuori
    dall'intervallo non vengono provate e restano intatte. I flag viaggiano
    con le righe tenute.
  - Se la condizione omette tutte le righe, l'intero intervallo viene rimosso
    con la normale operazione (un solo passo di undo nel percorso piccolo) e i
    filtri sui duplicati non ricevono un risultato vuoto da rifiutare. La
    status bar riporta `Sorted - N row(s) removed (INCLUDE|OMIT)`; se anche un
    filtro duplicati ha rimosso righe, il conteggio è aggiunto in coda
    (` - M duplicate(s) removed` o ` - M row(s) removed (FIRSTDUP|...)`).
  - `INREC` agisce solo sulle righe tenute e le vede nell'ordine originale: il
    suo `SEQNUM` numera le righe tenute `1..K` (non quelle omesse), poi
    seguono ordinamento, filtro duplicati e `OUTREC` (numeri di riga finali).
    L'overflow della sequenza di `INREC` è valutato sul numero di righe
    tenute. `Esc` interrompe la scansione della condizione con
    `Sort interrupted` prima di ogni modifica.
  - Un intervallo piccolo è un solo passo di undo. Il merge esterno (su disco
    o in memoria) filtra le righe nella pianificazione e nella generazione dei
    run cifrati, quindi le righe omesse non entrano mai nei run, compatta
    l'ordine risultante e riporta ` - too large for UNDO`; i tab a record fissi
    conservano il LRECL, quelli di testo lo cambiano solo con
    `INREC`/`OUTREC`.
- **`INREC(...)` e `OUTREC(...)` (estensione ridotta di DFSORT)** ricostruiscono
  la riga da gruppi di colonne e/o da un numero di sequenza con zeri iniziali;
  l'operando può comparire ovunque tra gli operandi di `SORT` e gli spazi
  dentro le parentesi vengono ignorati. Un elemento è `start_col,length`
  (1-based; le colonne possono sovrapporsi) oppure `SEQNUM,width` (larghezza
  1..10, al massimo uno per operando); i gruppi si concatenano nell'ordine
  scritto, una riga corta viene completata con spazi e `SEQNUM` parte da 1.
  Le colonne sorgente devono stare nella lunghezza del record sorgente
  (`OUTREC` dopo `INREC` vede l'output di `INREC`), altrimenti il comando viene
  rifiutato prima di cambiare qualcosa. `INREC` agisce su **tutte le righe
  dell'intervallo di label lasciate da una condizione `INCLUDE`/`OMIT`**
  nell'ordine originale del file prima di ordinamento/filtro (la sua sequenza
  è quel numero di riga originale, oppure il rango `1..K` fra le righe tenute
  se c'è una condizione), richiede il record intero nei `BOUNDS` (`BOUNDS *`)
  e la sua larghezza di output diventa l'area ordinata di default; i campi di
  sort si riferiscono all'output di `INREC`. `OUTREC` agisce dopo
  ordinamento/filtro su tutte le righe rimaste nell'intervallo nell'ordine
  finale (la sua sequenza è il numero di riga finale, 1..M); senza `INREC`
  prima avviene il normale ordinamento sui `BOUNDS`, poi `OUTREC` ricostruisce
  le righe finali. `X`/`NX` scelgono solo chi viene riordinato, non chi viene
  trasformato; i filtri sui duplicati vedono i record dopo `INREC` e prima di
  `OUTREC`. Nei tab di testo il LRECL diventa la larghezza finale dell'output;
  nei tab a record fissi ogni output deve stare nel LRECL (i record salvati
  restano completati con 0x00) e il LRECL non cambia. L'overflow della sequenza
  (`SEQNUM` troppo stretto per le righe) viene rifiutato prima di ogni
  modifica; il percorso in memoria/piccolo è un solo passo di undo, mentre il
  merge esterno applica entrambe le trasformazioni in modo pigro (su disco o
  in memoria) e riporta comunque ` - too large for UNDO`.
- **`UNIQUE` e le opzioni DFSORT sui duplicati (estensione del clone)** filtrano
  le righe ordinate sulla stessa chiave (i campi di sort, o l'intera area dentro
  i bound senza campi):
  - `UNIQUE [FIRST|LAST]` tiene una riga per ogni chiave distinta: la prima per
    impostazione predefinita, l'ultima con `LAST`. La status bar riporta
    `Sorted - N duplicate(s) removed`.
  - `FIRSTDUP`, `LASTDUP`, `ALLDUPS` e `NODUPS` tengono solo le righe la cui
    chiave è duplicata: `FIRSTDUP` la prima riga di ogni gruppo, `LASTDUP`
    l'ultima, `ALLDUPS` l'intero blocco, `NODUPS` nessuna di esse, quindi
    sopravvivono solo le chiavi che compaiono una volta. La status bar riporta
    `Sorted - N row(s) removed (FIRSTDUP|LASTDUP|ALLDUPS|NODUPS)`. Un risultato
    che non terrebbe nessuna riga viene rifiutato
    (`SORT FIRSTDUP: no duplicate keys - nothing removed` per
    `FIRSTDUP`/`LASTDUP`/`ALLDUPS`, `SORT NODUPS: all records have duplicate
    keys - nothing removed` per `NODUPS`) e il file resta intatto.
  - Un solo filtro per comando e `FIRST`/`LAST` valgono solo con `UNIQUE`; i
    token del filtro possono comparire ovunque tra gli operandi.
  - Il filtro richiede l'intero record dentro i bound (i `BOUNDS *`
    predefiniti): una riga rimossa non può conservare colonne fuori dai bound,
    altrimenti
    `SORT <opzione> needs the whole record in the bounds (BOUNDS *)`.
    Non prende `X`/`NX` (vedi sopra).
  - Il filtro è stabile: `FIRST`/`LAST` seguono l'ordine originale delle chiavi
    uguali, anche con `D`. Quando l'intervallo sta nel budget di memoria è un
    solo passo di undo; il merge esterno (su disco o in memoria) applica il
    filtro durante la fusione e riporta lo stesso suffisso
    ` - too large for UNDO` di un `SORT` esterno normale.

### TRIM

```
TRIM [labela labelb] [X | NX]
```

- Toglie i blank finali (solo `0x20`; tab e altri spazi bianchi non sono blank
  del modello) dal testo delle righe selezionate. Senza operandi agisce su
  tutto il file; un intervallo è due label (`.ZFIRST`/`.ZLAST` e `.ZF`/`.ZL`
  comprese) o due numeri di riga 1-based, e sono accettate le forme con il
  trattino (`5-15`, `.A-.B`). `X` limita alle righe escluse, `NX` alle altre.
- Una riga di soli blank diventa vuota; il padding formale di `NULLS ON` non fa
  parte del testo e non viene mai toccato.
- L'intero comando è un singolo passo di undo. Prima conta le righe da
  cambiare, quindi `TRIM` senza effetti riporta `No trailing blanks` e non apre
  nessuno step (un redo pendente sopravvive). Oltre 100.000 righe cambiate o
  circa 64 MiB di pre-immagini undo la storia viene scartata e lo stato dice
  `Trimmed N lines - too large for UNDO`.
- La barra di stato mostra l'avanzamento; `Esc` ferma il comando.
  Un'interruzione durante la passata di conteggio non cambia nulla
  (`Trim interrupted`), una durante quella di applicazione conserva le righe già
  tagliate (`Trimmed N lines (interrupted)`).
- Rifiutato sui file a record fissi (`TRIM is incompatible with fixed
  records`) e in VIEW come gli altri comandi di modifica. L'ordine e i flag
  delle righe non cambiano, quindi i blocchi pendenti `I[n]`/`TS`/`TE` restano
  validi.

### FLIP

```
FLIP [.labela [.labelb]]
```

Senza intervallo inverte l'esclusione su tutto il file; una singola label
inverte solo quella riga (a differenza di `FIND`, dove una singola label apre un
intervallo). Le label si possono scrivere con o senza punto; `.ZFIRST`/`.ZLAST`
sono accettate. Ogni riga dell'intervallo passa da esclusa a visibile e
viceversa (`N lines flipped`): solo visualizzazione, non imposta mai il
marcatore di modifica, nessun passo di undo. Label sconosciuta o intervallo
invertito è un errore rosso e non cambia nulla.

### LOCATE e altri comandi utili

- `LOCATE .label` / `L .label` va a una label; `LOCATE CHG` / `LOCATE ERR` alla
  prima riga `==CHG>`/`==ERR>`; `LOCATE` con una stringa usa il risultato di
  `FIND`.
- `TOP`/`BOTTOM`, `UP`/`DOWN`/`LEFT`/`RIGHT` accettano `MAX`; `UP MAX`/`DOWN MAX`
  vanno agli estremi dei dati.
- `RESET` / `RES` accetta `CHANGE`, `COMMAND`, `ERROR`, `EXCLUDED`, `FIND`,
  `HIDE`, `LABEL`, `SOURCE` (ignorato), `SPECIAL` e `ALL` in qualsiasi ordine,
  più un range inclusivo di due label o due numeri di riga. Senza operandi fa
  tutto tranne `LABEL`; `ALL` fa tutto, label comprese. `CHANGE`/`ERROR`
  cancellano solo il proprio flag, `COMMAND` elimina i comandi di riga in
  sospeso, `EXCLUDED` mostra le righe escluse, `FIND` spegne solo
  l'evidenziazione, `HIDE` ripristina i messaggi delle righe escluse, `LABEL`
  rimuove le label e `SPECIAL` toglie le righe
  `=COLS>`/`=BNDS>`/`=TABS>`/`=MASK>`. Rimuove le righe ma non le definizioni
  delle tab e della maschera (restano nel profilo di sessione).
- `CAPS ON|OFF` converte in maiuscolo i caratteri digitati (opzione di
  profilo). `NUM ON|OFF` (e i suoi sinonimi) è accettato per compatibilità ma
  non ha effetto: i numeri di riga sono sempre mostrati. `PROFILE` riporta `CAPS`,
  `BOUNDS`, `TABS`, `NULLS`, `HEX` (`visualizzazione/modifica`, ad esempio
  `HEX OFF/RO`, `HEX ON/RW`, `HEX DATA/RO`) e `LRECL`. `NULLS ON|OFF` (stato di sessione, default `OFF`) mostra il
  **padding formale**: le celle dalla fine del testo fino a LRECL sono
  dipinte come `•` (U+2022) grigi. Gli spazi finali realmente presenti nella
  riga restano spazi normali; sono formali solo le celle dopo il testo. In
  `HEX` le celle formali mostrano spazi al posto dei nibble (sia `VERT` sia
  `DATA`). Il flag non modifica mai il file, `FIND`/`CHANGE`/`SAVE`
  ignorano le celle formali, e una riga più corta di LRECL mostra i bullet fino
  alla larghezza del record (una riga vuota è tutta bullet). La selezione
  rettangolare segue il flag: con `NULLS OFF` resta rettangolare e le celle
  oltre il testo vengono copiate come spazi reali; con `NULLS ON` si ferma alla
  fine del testo, sia a video sia nel buffer di copia/taglio (le celle formali
  non vengono mai materializzate). `NULLS ON` è
  rifiutato con `--lrecl`: un record fisso ha padding `0x00`, non spazi
  formali. `TABS ON|OFF|STD|ALL` imposta la modalità tabs
  (`STD`/`ALL` cambiano solo il report di `PROFILE`).
- `LABEL name` imposta una label sulla riga corrente; `RENUM` è accettato ma
  non ha effetto (il testo libero non ha un'area di sequenza).
- `CUT [buffer]` / `PASTE [buffer]` usano i buffer interni con nome (vedere
  sotto).
- `RETRIEVE [n]` mette sulla riga comando l'n-esimo comando precedente (non
  eseguito); `F12` fa lo stesso.
- `SAVE`, `END`, `CANCEL`, `UNDO`, `REDO`, `HELP`.
- `HILITE AUTO|COBOL|...|LATEX|OFF` imposta il linguaggio di evidenziazione
  (`HILITE` da solo riporta quello corrente).

### Buffer interni CUT/PASTE

`CUT` e `PASTE` usano buffer interni con nome dell'applicazione (non gli
appunti di sistema). I marcatori `C/CC/M/MM` più `CUT [nome]` copiano (`C/CC`)
o spostano (`M/MM`) il blocco; `CUT` senza marcatori e senza range copia
l'intero file (righe escluse comprese; `X`/`NX` tengono solo le righe
escluse/non escluse). Un range può essere `.ZFIRST .ZLAST`, due label o due
numeri di riga. `APPEND` aggiunge a una clipboard esistente, `REPLACE` è il
default; `ASCII`, `EBCDIC`, `UTF8` ed `EDITSET` sono accettati e ignorati.
`CUT DISPLAY` non è supportato. In VIEW `CUT` copia soltanto.

`PASTE [nome]` incolla sui marcatori `A/B/O/OO`, dopo/prima di una label
(`AFTER`/`BEFORE label`) oppure in un file vuoto senza label; su un file non
vuoto serve uno dei due target. Anche `A` su `Top of Data` e `B` su
`Bottom of Data` sono marcatori validi (incolla dopo la cima / prima del fondo).
`KEEP` è il default, `DELETE` rimuove la
clipboard dopo un incollaggio riuscito, `ASIS` è accettato e ignorato. `OO`
verifica che il numero di righe corrisponda, altrimenti non cambia nulla;
`O`/`OO` riempiono solo le celle vuote dentro i `BOUNDS`. Sui record fissi
(`--lrecl`) le righe inserite sono troncate a LRECL per carattere (riportato
come `K truncated`), mentre un overlay che supererebbe il record è rifiutato.
Un record fisso è una sequenza di byte: la clipboard conserva ogni carattere,
quindi i byte 0x0A/0x0D (U+000A/U+000D nel testo) sono dati, non fine riga, e
attraversano `CUT`/`PASTE` senza modifiche. La stessa riga incollata in un tab
di testo viene rifiutata, perché un file di testo non può contenere un
terminatore dentro un record senza spezzarlo in due; il messaggio indica la
riga della clipboard.

Il nome predefinito è `DEFAULT`; sono disponibili altri 50 nomi, 8 MiB
ciascuno. I buffer sono file sotto `~/.mvsedit/clip`, condivisi tra le
finestre, quindi `CUT` in una finestra e `PASTE` in un'altra funzionano. Sono
dati di sessione: una clipboard viene cancellata quando nessuna finestra viva
può più leggerla (controllo all'avvio e all'uscita), e `PASTE ... DELETE` la
rimuove esplicitamente. I corpi sono cifrati su disco: ogni finestra tiene in
memoria una coppia di chiavi effimera e solo una clipboard di cui la finestra è
destinataria può essere decifrata, quindi il testo non resta mai in chiaro su
disco. Le clipboard di un formato precedente (v1/v2/v3) sono rimosse al primo
avvio. Una finestra avviata dopo la scrittura della clipboard non è
tra i suoi destinatari e `PASTE` la rifiuta; una finestra che può leggerla la
risalva con `CUT nome APPEND` (o `REPLACE`) e poi anche quella nuova può
leggerla.

### TREE / JTREE (albero delle chiamate COBOL)

`TREE` (e `JTREE`) apre una nuova finestra con l'albero delle chiamate
`PERFORM` di un programma COBOL. Il programma deve essere riconosciuto o
impostato come COBOL (`HILITE COBOL`), altrimenti il comando risponde in rosso.
`TREE` parte dalla prima label della `PROCEDURE DIVISION`; `TREE label` da
quella label.

![La finestra TREE: l'albero delle PERFORM di un programma COBOL, con nodi SECTION, chiamate esterne >> e un ciclo marcato con *](docs/screenshot_tree.png)

*La finestra `TREE`: nodi `SECTION`, chiamate esterne `>>` e il marcatore `*`
di un ciclo che torna su un antenato.*

- Ogni `PERFORM label` diventa figlio del ramo che lo contiene, nell'ordine in
  cui compare nel sorgente; il codice di una label finisce al primo `EXIT` (o
  alla label successiva, se prima).
- Un `PERFORM` di una label assente dal file (sta in una `COPY` della procedure
  division) è mostrato tra parentesi: `(FINE-DUMP)`.
- Un `PERFORM` che torna su un antenato (un ciclo) è marcato con `*` (`A*`) e
  l'attraversamento si ferma lì, così un ciclo non gira all'infinito.
- Le `SECTION` hanno un codice che finisce alla `SECTION` successiva (o a fine
  file), non al primo `EXIT`; il nodo section è marcato `(section)`.
- Le prime sei colonne (area di sequenza) e le colonne 73+ (area di
  identificazione) sono ignorate nella ricerca delle label; la colonna 7 è
  l'indicatore: uno spazio è una riga di codice normale, `D`/`d` una riga di
  debug (sempre codice), `*`/`/` un commento, `-` una continuazione della riga
  precedente (saltata: non è uno statement a sé) e qualsiasi altro carattere un
  errore di compilazione (la riga è ignorata).
- Si legge anche un programma in formato libero (senza indicatore): lì lo
  statement inizia dal primo carattere non blank e una riga che inizia con `*`
  è un commento. Altrimenti la label sta nelle colonne 8-11 (Area A).
- Le chiamate esterne compaiono come foglie con `>>`: `CALL 'PROG' USING ...` →
  `>> PROG (call)` (il contenuto del letterale, senza apici; una variabile
  mostra il nome della variabile), e `LINK PROGRAM(x)` dentro
  `EXEC CICS ... END-EXEC` → `>> x (link)` (l'operando `PROGRAM(...)` può
  estendersi su più righe). I programmi esterni non vengono espansi.
- Una catena di `PERFORM` patologicamente profonda si ferma dopo 1.000 livelli:
  l'albero viene costruito e reso senza ricorsione e `TREE` chiude il ramo con
  una riga `... (tree truncated)` invece di fallire o produrre un testo senza
  limite.

`TREE` apre un'area di testo in sola lettura (font fisso, selezionabile e
copiabile); `JTREE` mostra lo stesso albero come `JTree`, inizialmente tutto
chiuso, con menu contestuale (`Expand`, `Collapse`, `GOTO`). Entrambi usano la
famiglia del font del terminale alla dimensione dei menu (un gradino sotto la
griglia dell'editor, mai sotto 10 px) e la finestra è larga solo quanto la riga
più profonda — una label COBOL più la sua annidatura — invece di una larghezza
fissa. `GOTO` esegue
`L n` sulla label del nodo cliccato; è disabilitato sui nodi esterni `>> ...` e
sui nodi `(LABEL)` non presenti nel file. `TREE` è ammesso solo sotto 200.000
righe (e, quando il testo non è già in memoria — VIEW o EDIT su disco — sotto
circa 256 MB stimati).

### STRUCT / STRUCTURE (layout del record COBOL)

```
STRUCTURE|STRUCT [group-01] [labela labelb]
```

`STRUCT [group-01] [labela labelb]` (o `STRUCTURE`) apre una finestra di sola
lettura con il layout del record di una copybook COBOL in formato fisso.
Funziona in EDIT e in VIEW.

![La finestra STRUCT: il layout del record di una copybook COBOL con livello, nome, picture/clausole, tipo e posizioni in byte](docs/screenshot_struct.png)

*La finestra `STRUCT`: livello, nome, picture/clausole, tipo e posizioni in
byte 1-based di un record di copybook.*

- Si accetta solo un nome di **livello 01**: si usa la prima occorrenza
  nell'intervallo di ricerca e la si verifica. Un nome di livello 05/77 e un
  nome 88 sono errori (`STRUCT: 'X' is not a level-01 name (line N)`,
  `STRUCT: 'X' is a condition name (88)`). Senza nome il file, o l'intervallo
  delle label, deve contenere esattamente un livello 01: con più di uno il
  comando riporta `STRUCT: name required (N level-01 records)`, con nessuno
  `STRUCT: no level-01 record found`.
- Un livello 01 che fa **`REDEFINES`** di un livello 01 precedente è un'altra
  vista della stessa area di memoria, non un secondo record: conta come parte
  dello stesso record e, senza nome, la finestra mostra il record base seguito
  dalle sue ridefinizioni (ognuna con la propria intestazione). Anche una
  catena di ridefinizioni conta come un'unica area; un livello 01 che non
  ridefinisce l'area è un nuovo record.
- L'intervallo di label (due label o numeri di riga, `.ZFIRST`/`.ZLAST`
  comprese) limita solo la ricerca del record, non taglia il layout. La
  struttura va dal livello 01 scelto al successivo livello 01 (uno che non
  ridefinisce l'area), al successivo livello 77, a un'intestazione
  `SECTION`/`DIVISION` o alla fine del file.
- Il sorgente si legge nel formato fisso COBOL: le colonne 1-6 sono ignorate,
  la colonna 7 è l'indicatore (spazio = codice, `D`/`d` = riga di debug, sempre
  codice, `*`/`/` = commento, `-` = continuazione, qualsiasi altro carattere =
  errore di compilazione, la riga è ignorata), le colonne
  8-72 sono il codice e le colonne 73+ sono ignorate. Una `COPY` dentro la
  struttura scelta rifiuta il comando (`STRUCT: COPY statement not expanded
  (line N)`); una `COPY` prima del livello 01 o dopo il record successivo non
  fa parte della struttura e non conta.
- La tabella è monospaziata: `LVL`, `NAME`, `PICTURE / CLAUSES`, `TYPE`,
  `START`, `END`, `LEN`. Le posizioni sono byte 1-based, `LEN` è una occorrenza
  e `END` è l'ultimo byte di tutte le occorrenze; `OCCURS` compare nella colonna
  delle clausole. La finestra usa il font del terminale alla dimensione dei
  menu, è selezionabile e copiabile.
- La `PIC` è mostrata nella notazione con parentesi quando possibile e i
  conteggi non tengono mai gli zeri non significativi: `PIC 9999999999999V99`
  e `PIC 9(00013)V9(00002)` diventano entrambe `9(13)V9(2)`. Una picture
  modificata conserva simboli e separatori come scritti
  (`9,999,999,999,999.99` e `9.999.999.999.999,99` non cambiano), ma anche i
  suoi conteggi sono normalizzati (`9(03),999` → `9(3),999`).
- La colonna `TYPE` usa i codici in stile File Manager: `AN` alfanumerico
  (`PIC X`/`A`), `ZD` zoned decimal (`PIC 9`/`S9`, picture edited), `BI`
  binary (`COMP`/`COMP-4`/`COMP-5`/`BINARY-*`), `PD` packed decimal
  (`COMP-3`/`PACKED-DECIMAL`), `FP` floating point (`COMP-1`/`COMP-2`), `DB`
  DBCS (`PIC G`/`DISPLAY-1`), `NA` national (`PIC N`/`NATIONAL`), `GR` gruppo,
  `PT` pointer, `IX` index e `??` non supportato o sconosciuto.
- Lunghezze: `COMP`/`COMP-4`/`COMP-5` 2/4/8 byte per 1-4/5-9/10-18 cifre,
  `COMP-3` (cifre + 2) / 2, `COMP-1` 4, `COMP-2` 8 (gli alias
  `COMPUTATIONAL-1/2/3` sono equivalenti), `BINARY-CHAR`/`BINARY-SHORT`/
  `BINARY-LONG`/`BINARY-DOUBLE` 1/2/4/8, `NATIONAL`, `DISPLAY-1` e `PIC G` due
  byte per posizione, `SIGN LEADING SEPARATE`/`SIGN TRAILING SEPARATE` un byte
  in più (il byte del segno, in testa o in coda), mentre un
  `SIGN LEADING`/`SIGN TRAILING` incorporato (overpunch) non ne aggiunge,
  `POINTER`/`INDEX` 4. Le picture di display contano un byte per posizione
  (`S`, `V` e `P` non occupano byte, `CR`/`DB` due), gli `OCCURS` annidati
  moltiplicano, `REDEFINES` riparte dall'item ridefinito e non avanza il
  cursore.
- `BIT` e `OBJECT REFERENCE` non sono supportati: la riga mostra `??` e
  lunghezza zero invece di una dimensione indovinata.
- `SYNC` non viene mai applicato: la tabella inizia con
  `* SYNC ignored: offsets are unaligned`. I livelli 66 e 88 non sono storage e
  vengono esclusi (un nome 88 ha un messaggio dedicato). Il limite di righe è
  quello di `TREE` (200.000 righe e circa 256 MB stimati in VIEW o in EDIT su
  disco).

## Visualizzazione esadecimale

- `HX` (prefisso) mostra la riga marcata in esadecimale: due righe sotto la
  riga di caratteri, la prima con i nibble alti e la seconda con quelli bassi,
  una cella per carattere dalla colonna 9. `HXn` agisce su `n` righe;
  `HXX`/`HXX..HXX` su un blocco. Entrambi commutano: se la prima riga marcata è
  già esadecimale, il comando spegne la visualizzazione per il gruppo.
- `HEX` (primario) imposta la modalità esadecimale dell'intera finestra:
  `HEX ON` (`HEX VERT`) mostra i nibble sotto ogni riga, `HEX DATA` mostra una
  stringa esadecimale continua (due caratteri per byte, su due righe), `HEX OFF`
  spegne la modalità e cancella ogni `HX`/`HXX`. `HEX` senza operando commuta
  off/on. Un blocco esadecimale è chiuso da una sottile riga bianca e occupa tre
  righe (testo, nibble alti, nibble bassi). Le righe di caratteri, il righello
  `=COLS>`, le righe `=BNDS>`/`=TABS>`/`=MASK>` e il segnaposto delle righe escluse non
  vengono mai mostrati in esadecimale.
- I byte visualizzati provengono da `Settings > Charset Hex` (code page EBCDIC
  sul mainframe; qui `ISO-8859-1` per default). Con un charset multibyte un
  carattere che non sta in un byte mostra `-` (non modificabile) su entrambe le
  righe. Ogni carattere occupa **una cella**, compreso un carattere UTF-8 a
  4 byte (una coppia surrogata in Java): mostra un solo `-` per riga e il testo
  che segue resta allineato al cursore. La riga di caratteri è disegnata cella
  per cella come un 3270: un
  `TAB`, un segno a larghezza zero o un glifo con avanzamento diverso resta
  comunque nella sua cella, così le righe esadecimali non si spostano mai
  rispetto al testo e al cursore.
- Quando il record è più stretto della finestra i nibble si fermano a LRECL:
  le celle a destra del record non mostrano cifre, sia in `VERT` sia in `DATA`
  (come il padding formale di `NULLS ON`). Il padding dentro il record resta
  invariato (il byte spazio in VIEW, `0x00` in EDIT); semplicemente non viene
  disegnato oltre l'ultima colonna del record.
- `HEX RW` / `HEX RO` scelgono se le righe dei nibble sono campi modificabili
  (**stato di sessione**, non salvato; una nuova finestra parte in `HEX RO`).
  È una differenza voluta da ISPF, dove le righe esadecimali sono sempre
  modificabili: qui partono in sola lettura (nibble blu, il cursore le salta) e
  vengono sbloccate con `HEX RW` (verdi, il cursore vi entra con le frecce o un
  clic). In un EDIT bloccato (`LOCK`) le righe dei nibble restano in sola
  lettura qualunque sia `RW`/`RO`: sono blu con `HEX RO` e arancioni
  `#f28500` con `HEX RW`, e il cursore non vi entra. `TAB`/`Shift+Tab` saltano
  le due righe. `HEX DATA` non è mai
  modificabile ed è incompatibile con `HEX RW` (`Error: HEX DATA is
  incompatible with HEX RW`, e viceversa).
- Digitando un nibble si ricostruisce il byte e lo si ridecodifica con il
  *Charset Hex*; il carattere resta la fonte di verità e cambiando il carattere
  si ricalcolano i nibble. Un byte senza un singolo carattere nel charset è
  rifiutato (`Invalid hex value for current charset`); un tasto non esadecimale
  dà `Invalid hexadecimal digit` (messaggi rossi, la tastiera non si blocca).
  Dopo un nibble valido il cursore avanza di una cella. `HEX OFF` (o il toggle
  `HEX`) spegne la visualizzazione e conserva `RW`/`RO`.
- I caratteri di controllo (C0 `00`-`1F`, `DEL` `7F`, C1 `80`-`9F` e il trattino
  morbido `AD`) sono disegnati come `□` (U+25A1) sullo schermo, un carattere per
  cella; il file conserva il valore originale. Scrivere `0A`/`0D` con `HEX RW`
  è accettato ma avverte che il byte spezzerà il record in due al caricamento
  successivo.
- In modalità a **record a lunghezza fissa** (`--lrecl`) le righe esadecimali
  mostrano i byte grezzi del file finché `Charset Hex` coincide con il charset
  di lettura. Scegliendo un altro `Charset Hex` il menu diventa efficace: i
  nibble sono mappati dal testo logico con quel charset e, in EDIT, il padding
  oltre il testo è `0x00` (in VIEW è il byte spazio del charset scelto); un
  carattere che non è un byte mostra `-`. La ricodifica è lossy per costruzione
  (due byte che decodificano allo stesso carattere tornano come uno). Il
  messaggio di stato dice quale
  sorgente è in uso: `Charset Hex ... (fixed records: the file bytes)` oppure
  `... (fixed records: bytes mapped from the text)`.

## Evidenziazione della sintassi

Il linguaggio è rilevato dall'estensione e dal contenuto e può essere forzato
dal menu `Language` o con `HILITE`. Supportati: COBOL, BMS, JCL, REXX, pannelli
ISPF, C/C++, Java, XML, HTML, YAML, JSON, SQL, Bash, Batch, Properties/INI,
CSS, JavaScript, TypeScript e LaTeX. Tutti i lexer sono integrati; non serve
alcuna libreria esterna.

COBOL usa il formato fisso: colonne 1-6 gialle, colonna 7 come indicatore
(`*`/`/` significa riga di commento, ciano dalla colonna 7), colonne 73-80
gialle, stringhe tra apici bianche, testo normale verde, Area A blu,
`EXEC..END-EXEC` ciano scuro. Le parole chiave sono rosse. L'Area A accetta
anche nomi di paragrafo che iniziano con cifre (`000-Main-Logic.`). Il loader
tollera anche i record numerati in stile screenshot (sei colonne di sequenza più
l'indicatore). La lista delle parole riservate (comprese le costanti figurative
`ZERO`, `HIGH-VALUE`, `QUOTE`, `NULLS`, ...) è inclusa nell'editor, quindi è
sempre quella spedita con la versione in esecuzione.

Gli altri linguaggi colorano commenti, stringhe, numeri, parole chiave,
attributi, chiavi e tag con la palette esistente; per i linguaggi simili a C le
direttive `#include`/`#define` sono blu. JCL colora il campo nome, gli operatori
(`JOB EXEC DD PROC PEND SET IF THEN ELSE INCLUDE JCLLIB`), i nomi degli operandi
prima di `=` e le stringhe tra apici. CSS colora i selettori come sezioni, le
proprietà come chiavi, le at-rule come parole chiave, i numeri con unità e i
colori esadecimali come numeri. JavaScript e TypeScript condividono un lexer
(parole chiave ECMAScript più tipi e modificatori TypeScript, template literal
tra apici inversi che possono continuare sulle righe successive). LaTeX colora i
comandi (`\section`, `\frac`, `\%`, `\\`) come parole chiave, i nomi degli
ambienti in `\begin{...}`/`\end{...}` come sezioni, i commenti `%` fino a fine
riga, la matematica (`$...$`, `$$...$$`, `\(...\)`, `\[...\]` e gli ambienti
matematici) come variabili e il testo letterale di `\verb|...|` e di
`verbatim`/`lstlisting`/`minted` come stringhe; la matematica display e il
verbatim possono continuare sulle righe successive.

## VIEW e file di grandi dimensioni

Un file può essere aperto in **VIEW** invece che in EDIT. In VIEW il contenuto
resta su disco e viene letto su richiesta; il buffer è in sola lettura.

- VIEW viene scelto all'apertura in base a una stima della memoria necessaria
  (un campione dei primi 256 KB), **meno la memoria già occupata dagli altri
  tab aperti**: il 55% dell'heap è un budget per l'intera finestra, non per
  ogni file, quindi un file piccolo aperto mentre c'è già un grande EDIT in
  memoria può finire in EDIT su disco o in VIEW. Se anche un'apertura in EDIT
  esaurisce la memoria, il file viene riaperto in VIEW con la nota `Opened in
  VIEW: out of memory`. Si forza con `--view` (nessun effetto senza file). Un
  file a record
  fissi (`--lrecl`) apre in VIEW quando il charset non è biunivoco; quando è
  troppo grande per l'EDIT in memoria passa all'EDIT su disco o, se anche il
  disco è insufficiente, alla VIEW; `--view` lo forza sempre.
- Quando il file non sta in memoria ma il disco ha spazio per il journal di
  modifica e per la copia temporanea di salvataggio, una domanda offre
  **`View` / `Edit` / `Annulla`** (con `View` preselezionato) e avvisa che
  `FIND`, `CHANGE` e `SAVE` sono più lenti; i tre tasti sono localizzati tranne
  `View` ed `Edit`, che restano in inglese in ogni lingua. `Annulla` non apre
  nulla: da riga di comando nessuna finestra compare, in un editor già aperto
  il file corrente resta com'è. Chiudere la finestra o premere `Esc` equivale
  a `View`.
  `--edit-large` sceglie l'EDIT su disco senza chiedere;
  `--view` forza comunque la VIEW. Se anche il disco è insufficiente il file
  apre in VIEW con la nota consueta. La modifica su disco è descritta sotto.
  La domanda è centrata: sulla finestra quando c'è, altrimenti sullo schermo
  salvato dall'applicazione (aperta da riga di comando finiva sullo schermo
  principale).
- Il tab di una VIEW mostra lo stesso nome del dataset; i
  numeri di riga del prefisso sono blu in VIEW (verdi in EDIT).
- L'indice è costruito in background: la finestra compare subito, il terminale
  resta bloccato (come una cella protetta) e la barra di stato mostra
  `VIEW: indexing NN%`; al termine `VIEW (read-only): N lines` (più eventuali
  note di apertura). Ogni tasto durante l'indicizzazione è rifiutato con
  `VIEW: indexing NN% - keyboard locked` e i menu (Save, Open, End, ...) sono
  disabilitati. `Esc` non sblocca nulla finché l'indice non è pronto.
- Consentiti: lettura e navigazione (`FIND`/`RFIND`, `LOCATE`, `TOP`/`BOTTOM`,
  `UP`/`DOWN`/`LEFT`/`RIGHT`, scroll col mouse, clic/trascinamento/doppio clic,
  `Shift+frecce`, `Ctrl+C`), `EXCLUDE`/`FLIP`/`SHOW` e i prefissi `X`/`XX`/`S`/
  `SS`, `HEX`, `COLS`, `BOUNDS`, `PROFILE`, `TABS`, `LRECL`, `NUM`, `LABEL`,
  `NULLS`, `HX`/`HXX`,
  `C`/`CC`, `CUT` (solo copia), `CREATE`/`REPLACE` (C/CC, un range di label o
  tutto), `STRUCT`/`STRUCTURE`, `RESET`, `RETRIEVE`, `HILITE`, `HELP`, `END`,
  `CANCEL`.
- Bloccati (tastiera bloccata, Reset = `Esc`): `CHANGE`/`RCHANGE`, `DELETE`,
  `SORT`, `TRIM`, `UNDO`/`REDO`, `CAPS`, `SAVE`/`SAVE AS`, `PASTE`, `COPY`,
  `CREATE`/`REPLACE` con `M`/`MM`,
  digitazione nei dati, marcatori, righe
  `=BNDS>`/`=TABS>`/`=MASK>` e messaggio delle righe escluse; prefissi `M`/`MM`,
  `A`/`B`/`O`/`OO`, `I`/`In`, `D`,
  `R`/`RR`, `TE`/`TF`/`TS`, `UC`/`LC`, `<<`/`>>`/`((`/`)`. Il tentativo mostra
  un rosso `Command not available in VIEW (read-only): <command>` e blocca la
  tastiera; i marcatori del prefisso restano al loro posto per poterli
  correggere.
- L'uso di memoria resta costante: solo le righe mostrate sono tenute (lette su
  richiesta), con una cache limitata delle righe decodificate e una finestra di
  stati di evidenziazione. Un file da 2 GB (26,8 milioni di record con
  `--lrecl`) si apre, salta alla riga 20.000.000 e scorre avanti e indietro con
  un heap da 96 MB. Il prezzo: un salto in un'area mai letta oltre 20.000 righe
  riparte da uno stato neutro, quindi un costrutto multi-riga che attraversa il
  salto può essere colorato in modo approssimativo; scorrendo o tornando
  indietro lo stato esatto viene ripristinato.

### LOCK / UNLOCK (EDIT in sola lettura)

`LOCK` rende di sola lettura per la sessione un tab EDIT pulito e non vuoto;
`UNLOCK` lo rende di nuovo modificabile. Un EDIT bloccato conserva il
contenuto in memoria o su disco e resta un tab EDIT (non viene riaperto, non
viene reindicizzato e non diventa VIEW); la differenza rispetto a VIEW si vede:
i numeri di riga del prefisso diventano arancioni `#f28500` invece che blu.

- `LOCK` viene rifiutato su un buffer modificato (`File has unsaved changes -
  SAVE or UNDO before LOCK`) e su uno vuoto (`Nothing to lock - empty
  buffer`), compreso un file vuoto aperto da disco. `UNLOCK` funziona su
  qualsiasi EDIT bloccato. `LOCK`/`UNLOCK` non accettano operandi (`Invalid
  LOCK operand`), non cambiano il flag di modifica e non entrano nella
  cronologia degli undo. Ripetere il comando è un no-op informativo (`Already
  locked` / `Not locked`).
- Un buffer VIEW non si può bloccare né sbloccare: `LOCK` risponde `LOCK is
  only available in EDIT (VIEW is already read-only)` e `UNLOCK` risponde
  `Cannot UNLOCK a VIEW buffer (read-only)`, bloccando la tastiera come ogni
  altro rifiuto in VIEW.
- Le operazioni consentite e bloccate sono le stesse di [VIEW e file di grandi
  dimensioni](#view-e-file-di-grandi-dimensioni): navigazione, ricerca,
  `EXCLUDE`/`FLIP`/`SHOW`, `HEX`, `COLS`, `BOUNDS`, `PROFILE`, `TABS`, `LRECL`,
  `NULLS`, `NUM`, `LABEL`, `HX`/`HXX`, `C`/`CC`, `CUT` (solo copia),
  `CREATE`/`REPLACE` con `C`/`CC` o un range di label, `STRUCT`/`STRUCTURE`,
  `RESET`, `RETRIEVE`, `HILITE`, `HELP`, `EDIT`/`VIEW`, `COMPARE`,
  `LOCK`/`UNLOCK` funzionano ancora. Ogni modifica (`CHANGE`/`RCHANGE`,
  `DELETE`, `SORT`, `TRIM`, `UNDO`/`REDO`, `CAPS`, `SAVE`/`SAVE AS`, `PASTE`,
  `COPY`, `CREATE`/`REPLACE` con `M`/`MM`, digitazione, prefissi di modifica)
  viene rifiutata con `Command not available while locked (read-only):
  <command>` e blocca la tastiera fino a `Esc`; i marcatori del prefisso
  restano per la correzione. `CUT` con marcatori `M`/`MM` copia soltanto,
  come in VIEW.
- Il blocco appartiene allo stato di sessione del tab: non viene salvato nelle
  preferenze e non è condiviso tra finestre. Aprire un altro file nello stesso
  tab lo azzera; ricaricare lo stesso file dopo una modifica esterna lo
  conserva finché il tab resta un EDIT. `END`/`CANCEL` e l'uscita non
  richiedono di sbloccarlo prima.

### Modifica su disco di un file molto grande

Quando il file non sta in memoria ma il disco sì, `[Edit]` (o `--edit-large`)
lo apre in **EDIT su disco**: il file è modificabile, ma il contenuto resta su
disco.

- Il file originale non viene mai copiato: le righe non modificate si leggono su
  richiesta da esso e solo le righe modificate o inserite stanno in un journal
  (cancellato alla chiusura del buffer). La memoria cresce
  con il testo modificato, non con la dimensione del file. La barra di stato
  mostra `EDIT (disk): N lines - FIND, CHANGE and SAVE are slower`
  (`N records` per un file `--lrecl`).
- L'indice è costruito in background come in VIEW (`EDIT: indexing NN%`);
  durante l'indicizzazione la tastiera è bloccata.
- Tutto è modificabile: digitazione, comandi di riga (`I`, `D`, `R`, `C`, `M`,
  `A`, `B`, `O`, `TE`/`TF`/`TS`, ...), `CHANGE`, `EXCLUDE`/`HIDE`, `SORT`,
  etichette, `HEX`, `COLS`, `BOUNDS`, `TABS`, `MASK`, `UNDO`/`REDO`,
  `SAVE`/`SAVE AS`. Cambiano la velocità e le scorciatoie: una scansione
  completa (`FIND ALL`, `CHANGE ALL`, `EXCLUDE ALL`) legge il file, e il
  salvataggio scrive tutte le righe in un file temporaneo che sostituisce
  l'originale solo a scrittura completa (lo stesso salvataggio atomico
  dell'EDIT normale). Per un file a record fissi il salvataggio scrive record
  binari: un record non modificato viene copiato byte per byte, uno modificato
  o inserito viene codificato e completato a `LRECL` con `0x00`, e una riga che
  non ci sta più è un errore esplicito che lascia intatto l'originale.
- `SAVE`/`SAVE AS` richiedono spazio nella cartella di destinazione per una
  copia temporanea del file. Se il journal riempie lo spazio disponibile, il
  resto del testo modificato resta in memoria (la modifica non si perde);
  quando anche la memoria è esaurita vale il normale comportamento di
  out-of-memory.
- `UNDO`/`REDO` mantengono i soliti 50 livelli e il budget di 64 MiB: si
  salvano solo le righe cambiate, mai l'intero file. Uno step che da solo
  supera il budget (un `CHANGE ALL`, una copia/ripetizione di blocco o un
  `SORT` in memoria su un range enorme) viene scartato, non conservato in
  parte: la modifica resta e il comando dice `- too large for UNDO`.
- Il journal è **cifrato** (AES-128-GCM con chiave casuale tenuta solo in
  memoria) e il file è `0600` dentro una cartella `0700`: il
  testo modificato non resta mai in chiaro su disco, nemmeno dopo un crash, e un
  journal corrotto viene rifiutato invece di essere mostrato come testo. La
  protezione copre altri utenti, backup e blocchi liberati, non root o un
  processo dello stesso utente che legge la memoria dell'editor.
- La cartella del journal si sceglie in quest'ordine: `--swap-dir DIR` da riga di
  comando, `MVSEDIT_SWAP_DIR=DIR` nell'ambiente quando l'opzione manca, poi la
  cartella temporanea di sistema (`java.io.tmpdir`, che si cambia con
  `-Djava.io.tmpdir=DIR`; alcuni JVM rispettano anche `$TMPDIR`). Una cartella temporanea su **ramdisk** (`tmpfs`/`ramfs`)
  farebbe consumare RAM al journal invece di liberarla, quindi in quel caso il
  default diventa `~/.mvsedit/swap`; la guardia vale solo per il default, un
  `--swap-dir` o una variabile espliciti vengono sempre rispettati. La cartella
  deve già esistere ed essere scrivibile: un `--swap-dir` errato è un errore
  d'uso, un `MVSEDIT_SWAP_DIR` errato viene ignorato con un avviso e si usa il
  default. Lanciato da un'icona del desktop, preferire `--swap-dir`: il launcher
  può non vedere l'ambiente della shell.
- I record a lunghezza fissa (`--lrecl`) si modificano su disco quando il
  charset è biunivoco (o la sua variante `-B`): le righe si leggono come
  record, il testo modificato viene codificato con il charset di lettura e ogni
  record scritto è esattamente `LRECL` byte, completato con `0x00`. La barra di
  stato dice `EDIT (disk): N records ...`; `SAVE`/`SAVE AS` scrivono i record in
  streaming e sostituiscono il file in modo atomico. Un file con una riga oltre
  4 MB, o con un charset non biunivoco, non apre in EDIT su disco e ripiega in
  VIEW con una nota.

### Record a lunghezza fissa (`--lrecl`)

Un file di byte può essere letto come una sequenza di **record di `LRECL`
byte** invece che di righe di testo: la divisione è a passi di byte, quindi un
file EBCDIC senza interruzioni di riga (o con byte 0x0A/0x0D che non sono fini
riga) appare comunque come una griglia di record.

```bash
java -jar mvsedit-clone-1.0.0-B3-SNAPSHOT.jar --charset IBM037 --lrecl 250 data.dat
```

- Con `--lrecl`, `--charset` accetta **qualunque charset JVM single-byte** (la
  stessa regola del menu `Charset Hex`: un byte = un carattere, EBCDIC incluso),
  non solo i charset già selezionati nel menu: `ISO-8859-1` (sinonimo `latin1`),
  `IBM037`, `IBM280`, `IBM1047`, `IBM037-B`, `IBM273-B`, ma anche `IBM500`,
  `IBM850`, `windows-1252`, `KOI8-R`, `TIS-620`, `x-MacRoman`, ... Il nome è
  quello di `Charset.forName` (senza distinzione di maiuscole, alias inclusi).
  Per le varianti `-B`, `--charset` accetta anche le grafie `<base>B`,
  `<base>_B` e `<base>-B-one-to-one` (`ibm037b`, `ibm037_b`, ...), ma solo se il
  base ha davvero una variante. I charset multibyte (`UTF-8`, `UTF-16/32`,
  quelli CJK) e quelli senza encoder sono rifiutati: un byte non sarebbe un
  carattere.
  Senza `--lrecl` (modalità testo) `--charset` segue invece tutto il catalogo
  `Charset File` — UTF-8 e i charset multibyte di testo inclusi, EBCDIC
  rifiutato perché un file di testo si divide sui terminatori di riga ASCII. In
  modalità testo imposta il charset di lettura **e** scrittura del tab e lascia
  `Charset Hex` sulla preferenza salvata. Senza `--charset` si usa `ISO-8859-1`
  per i record fissi.
  Con `--lrecl` il charset scelto diventa anche il `Charset Hex` **di quella
  finestra** (il menu lo mostra, la preferenza salvata non viene riscritta),
  così le righe esadecimali e `FIND X'..'` lavorano sui byte reali del file.
- Le varianti EBCDIC **biunivoche** (`IBM037-B`, `IBM273-B`, ... 28 in tutto)
  tengono distinti tutti i byte: le tabelle EBCDIC della JVM mandano sia 0x15
  sia 0x25 a U+000A e ricodificano solo 0x15, quindi un byte 0x25 non
  sopravviveva al round trip. La variante `-B` mappa 0x25 su LF e 0x15 su NEL,
  e il ritorno è altrettanto esatto; gli altri 254 byte sono quelli del base.
  Sono provider di charset della JVM, quindi compaiono in
  `Charset Hex > Select...` e sono accettate da `--charset`. `IBM1047` e
  `x-IBM1097` sono già biunivoci e mantengono la mappatura Java senza suffisso.
- `--lrecl N` richiede un intero fra 1 e 32760 (il limite dei record ISPF).
  Senza `--view` il charset decide il
  modo: un charset **biunivoco** apre in **EDIT** con quel charset; un EBCDIC
  del gruppo A apre in EDIT con la variante `-B` (per esempio `--charset
  IBM037` usa `IBM037-B`, con un messaggio in barra di stato); ogni altro
  charset single-byte apre in **VIEW** con quel charset, perché un byte
  non tornerebbe esattamente. `--view` forza sempre la VIEW, ma conserva il
  charset byte-fedele (un base EBCDIC del gruppo A usa comunque la variante
  `-B`); un file troppo grande per l'EDIT apre
  in EDIT su disco quando il charset è biunivoco (o la sua variante `-B`) e lo
  swap ha spazio, altrimenti in VIEW con lo stesso charset byte-fedele. La
  larghezza non ha un limite superiore
  artificiale (è un `int`); non viene mai ricalcolata dal contenuto e non si
  cambia. La barra di stato mostra `FIXED n` e un doppio clic spiega che la
  lunghezza viene dal file.
- In **EDIT** il testo in memoria è **logico**: un record corto resta corto
  (niente padding sintetico), mentre `HEX` e il salvataggio materializzano il
  record. Su disco ogni record è sempre esattamente `LRECL` byte: il testo è
  codificato con il charset di lettura e completato con `0x00`, senza alcun
  terminatore di riga. Quindi `SAVE`/`SAVE AS` scrivono sempre record fissi
  binari. Un file vuoto ha 0 record; il primo `I`/`Enter` crea una riga logica
  vuota, salvata come un record di `LRECL` byte, tutti `0x00`. La digitazione,
  `CHANGE`/`F6`, l'incolla o qualunque operazione che farebbe crescere una riga
  oltre `LRECL` viene rifiutata (niente troncamenti silenziosi); un carattere
  non codificabile nel charset di lettura fa fallire il salvataggio con un
  messaggio esplicito.
- `HEX` mostra i byte grezzi del file su tutto il record, padding `0x00`
  incluso, finché `Charset Hex` coincide con il charset di lettura (vedere
  [Visualizzazione esadecimale](#visualizzazione-esadecimale)); con un altro
  charset i nibble si ricavano dal testo logico e il padding resta `0x00`.
  `NULLS ON` è rifiutato sui record fissi
  (`NULLS ON is incompatible with fixed records (padding is 0x00)`).
- **Charset File** resta attivo: cambiarlo salva la preferenza e sposta il
  radio, ma un buffer fixed continua a usare il charset di lettura (la barra di
  stato resta neutra e un messaggio lo spiega).
- In **VIEW** il comportamento è invariato: righe = `ceil(size / LRECL)`, un
  file vuoto ha 0 righe, l'ultimo record più corto è mostrato completato con il
  byte spazio del charset (0x40 in EBCDIC, 0x20 in Latin-1), l'apertura è
  istantanea (la riga `n` è il blocco a `n × LRECL`) e il messaggio è
  `FIXED record 250 byte, IBM037 - VIEW (read-only): N lines`.
- Drag & drop, `Open` e `New Window` aprono sempre in **modo testo
  standard**: il modo fixed si attiva con `--lrecl` da riga di comando oppure
  con `File > Open Special...` e `Fixed` spuntato. Un file fixed salvato e poi
  riaperto con `Open...` torna quindi testo: è voluto, non c'è rilevamento
  automatico del formato. `Open Special` con `Fixed` offre solo charset
  single-byte biunivoci (un base EBCDIC seleziona la variante `-B`); `--lrecl`
  accetta anche un single-byte non biunivoco, ma lo apre in VIEW con un avviso.
  `--charset` segue la stessa distinzione tra testo e fixed di `Open Special`:
  il testo accetta tutta la lista `Charset File` (UTF-8 compreso), il fixed
  richiede single-byte.
- I byte di controllo sono mostrati come `□` sulla riga di caratteri, come
  ovunque: in EBCDIC l'intervallo di controllo è 0x00-0x3F (0x40 è lo spazio);
  in ASCII/Latin-1 è 0x00-0x1F più 0x7F.

## Set di caratteri

`Settings` offre due charset indipendenti:

- **Charset Hex** decodifica i byte di `FIND X'..'` e delle righe `HX`/`HEX`.
  Sono offerti solo charset single-byte (un byte deve essere un carattere),
  EBCDIC incluso; il menu parte con `ISO-8859-1` e `IBM037`.
- **Charset File** è la codifica usata per leggere e scrivere i file. Sono
  offerti solo charset con terminatori di riga ASCII: EBCDIC, UTF-16/32 e i
  charset stateful `ISO-2022-*` non compaiono mai (un file EBCDIC a record
  fissi si apre con `--charset`/`--lrecl`, oppure con `Open Special` e
  `Fixed`). Il menu parte con `UTF-8` e `ISO-8859-1`.

Entrambi i menu mostrano solo i charset scelti; `Select...` apre il selettore:

- Sinistra: un albero di tutti i charset della JVM raggruppati per famiglia
  (`UNICODE`, `ISO`, `DOS`, `EBCDIC`, `WINDOWS`, `MAC`, `ASIA`, `ALTRO`),
  chiusi all'apertura, con il codice e una descrizione breve quando disponibile.
- Destra: i charset selezionati nell'ordine del menu, solo codice; il primo è il
  ripiego se il charset attivo viene rimosso.
- Doppio clic (o `Aggiungi`) aggiunge in coda; doppio clic nella lista (o
  `Rimuovi`) rimuove. Il charset attivo (spuntato) è in grassetto e non può
  essere rimosso. `OK` applica e salva subito, `Annulla`/`Esc` lascia tutto
  com'era. Una lista vuota significa i default. Due caselle filtrano **solo
  l'albero**, sono spente a ogni apertura e non vengono salvate: `Mostra
  varianti legacy` mostra anche le varianti legacy `x-*` (i charset Mac, che
  esistono solo come `x-Mac*`, sono sempre visibili), mentre `EBCDIC
  one-to-one` tiene solo gli EBCDIC che mappano ogni byte in modo biunivoco —
  i 28 charset base vengono sostituiti dalle varianti `-B`, e `IBM1047`/
  `x-IBM1097` restano com'erano. Menu e lista scelti non sono filtrati, quindi
  possono contenere sia un base sia la sua variante `-B`. Il popup usa i font
  predefiniti dell'interfaccia, non il font del terminale.

Entrambi i charset sono salvati subito al cambiamento (con più finestre vince
l'ultima modifica) e ripristinati all'avvio. Cambiare `Charset File` **non**
rilegge il file aperto: vale dal successivo `OPEN`/`SAVE`.

Aprendo un file di **testo** con `--charset C` viene selezionato **C** in
`Charset File`: se C è già in lista viene selezionato il suo radio, altrimenti
compare una voce extra temporanea (tooltip che indica che è il charset di
apertura), valida per quella finestra e mai salvata — la lista salvata e il
charset attivo restano com'erano, e la voce sparisce alla chiusura della
finestra. `Charset Hex` non viene toccato.
Aprendo un file **fixed** con `--charset C`, C viene selezionato sia in
`Charset Hex` sia in `Charset File` (stessa regola della voce temporanea),
perché il charset effettivo dei record guida lettura, scrittura e righe
esadecimali.
`File > Open Special...` sceglie
il charset di un tab. Senza `Fixed` è un valore di `Charset File` usato per
lettura e scrittura; un single-byte non biunivoco produce un avviso in status
bar (UTF-8 e gli altri charset testuali multibyte no). Con `Fixed` la combo
offre solo charset single-byte biunivoci da `Charset File` + `Charset Hex` (un
base EBCDIC è sostituito dalla variante `-B`) e il charset scelto vale per
lettura, scrittura e `Charset Hex`. Un charset scelto che non è in una lista
salvata diventa una voce temporanea selezionata, valida per quel tab e mai
salvata.

Lettura e scrittura usano `Settings > Charset File`. Con `UTF-8`, un file che non
è UTF-8 valido viene letto come `ISO-8859-1` con un avviso (niente buffer vuoto,
niente caratteri di sostituzione); con altri charset non c'è validazione, quindi
un charset sbagliato dà testo illeggibile (i byte non validi diventano U+FFFD)
senza errori. Il salvataggio usa sempre l'impostazione corrente, quindi dopo un
fallback un `SAVE` riscrive il file come UTF-8. Il charset con cui è stato letto
il file corrente compare in grassetto a sinistra nella barra di stato (rosso +
tooltip se differisce dall'impostazione).

## File e salvataggio

- Ogni file è **testo libero**: una riga del file = un record, tenuto intero
  (nessun troncamento a 72 colonne, nessuna area di numerazione di sequenza). Il
  vecchio layout dedicato `FB80` non c'è più.
- **LRECL** è il numero massimo di caratteri per riga: è il limite destro dello
  scroll orizzontale. All'apertura è la lunghezza della riga più lunga (80 per un
  file nuovo). È mostrato a destra nella barra di stato (`LRECL 80`); un doppio
  clic apre un popup per cambiarlo. Non c'è un limite superiore artificiale; il
  limite reale è la memoria, e una riga oltre il tetto VIEW di 4 MB mostra solo
  le prime colonne, con una nota di apertura. Ridurre LRECL fa adattare la
  finestra al record; non tronca mai il testo esistente. Una digitazione che
  farebbe crescere una riga oltre LRECL viene rifiutata: la tastiera si blocca
  (`Esc` per il reset), così il testo digitato non va perso in un troncamento
  silenzioso. Sovrascrivere celle dentro una riga già più lunga resta possibile,
  purché la riga non cresca ulteriormente.
- `SAVE` scrive le righe 1:1, senza padding, in modo atomico (file temporaneo
  nella stessa cartella + rename) e controlla la dimensione: un'interruzione
  lascia intatto il file precedente, mai un file scritto a metà. Durante la
  scrittura la status bar mostra `| Saving name NN%` (aggiornata ogni 250 ms),
  sia per la modifica in memoria sia per l'EDIT su disco. Il buffer è
  marcato salvato solo dopo una scrittura riuscita; un fallimento mostra
  `Save failed: ...` in rosso e `END` continua ad avvertire. `SAVE` senza file
  (o con un `Save As` annullato) non scrive nulla e non cancella il flag di
  modifica.
- I file nuovi sono creati `0644` (`rw-r--r--`; la umask può solo restringerlo).
  I file sovrascritti conservano gli attributi esistenti: permessi POSIX,
  gruppo e proprietario (dove il sistema lo consente), read-only/nascosto/
  sistema/archivio e ACL Windows, ACL dove la vista esiste. La copia è best
  effort: un attributo rifiutato non fa mai fallire il salvataggio.

## Limiti noti e differenze deliberate da ISPF

- Le righe esadecimali partono **in sola lettura** (`HEX RO`) e vengono
  sbloccate con `HEX RW`; ISPF le tiene sempre modificabili.
- `TREE`/`JTREE`, `STRUCT`/`STRUCTURE`, `TRIM`, `LOCK`/`UNLOCK`, `LRECL`,
  `MODEL` e `START` sono estensioni del clone, non comandi primari ISPF;
  l'EDIT bloccato mostra numeri di riga arancioni (`#f28500`).
- `NULLS ON|OFF` mostra il padding formale fino a LRECL come bullet grigi (solo
  visualizzazione) ed è rifiutato sui record fissi; in ISPF `NULLS` riguarda i
  null nel dato.
- In VIEW, `CUT` copia soltanto: le righe non vengono mai rimosse.
- L'editor lavora su testo libero; l'area di sequenza di sei colonne e
  l'indicatore di colonna 7 sono contenuto normale del file (il highlighter
  COBOL li riconosce comunque).
- Una riga è materializzata fino a 4 MB in VIEW (e per i record fissi): oltre
  viene mostrata solo la testa, con una nota. EDIT non ha questo tetto.
- `F4` non è associato.

## Documentazione

- `README.md` — lo stesso manuale in inglese.
- `help.txt` (nelle risorse dell'applicazione) — un riassunto condensato di questo manuale.
- `F1` / `HELP` nell'editor — un riferimento rapido condensato; il menu
  `Help` apre anche i riferimenti ai comandi di riga, ai comandi primari e
  alle estensioni primarie, e `About` mostra la versione in uso e i crediti.
  Ogni pagina si apre in un pannello monospaziato, in sola lettura e
  selezionabile, largo quanto la sua riga più lunga (fino a un massimo fisso)
  e con l'altezza limitata, quindi una pagina breve resta stretta e una lunga
  scorre invece di diventare una colonna alta.
- `README.md` della radice del progetto — come compilare e installare.
