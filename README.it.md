# LandoRailWay (modid `lrw`)

Mod NeoForge 26.3: rete ferroviaria con stazioni, destinazioni e (prossimamente) deviazioni automatiche.

## Stato: fase (a) — stazioni, partenza, arrivo

### Come si costruisce una stazione

```
  vista dall'alto (doppio binario)

        ║ A        A = binario ATTIVATORE (arrivo), attaccato a un lato
  ══ P [S]         P = binario ALIMENTATO (partenza), dritto, attaccato a un altro lato
                   S = blocco Stazione LRW
```

- Il binario di partenza deve essere **alimentato** (leva, torcia di redstone, oppure un binario
  sempre acceso di NETro): un binario alimentato spento frena il vagonetto.
- Il binario attivatore di arrivo NON va alimentato.

### Funzionamento
1. Piazzi il blocco → si apre la GUI di registrazione → scegli il nome pubblico.
2. Click destro → lista delle altre stazioni (soprannome personale + coordinate e dimensione O/N),
   con l'ultima destinazione già selezionata.
3. "Parti" → sul binario alimentato compare un vagonetto LRW con l'indirizzo, ci sali e parte.
4. Quando il vagonetto arriva su un binario attivatore attaccato a una stazione viene ritirato
   (nessun oggetto lasciato). Un vagonetto rotto o rimasto vuoto sparisce anch'esso senza oggetti.

### File importanti
- `<mondo>/lrw_stations.json` — elenco condiviso delle stazioni (nome, posizione, dimensione,
  soprannomi e ultima destinazione per giocatore).
- `config/lrw-synced.toml` (o `<mondo>/syncedconfig/lrw-synced.toml` per un singolo mondo) — `maxNodes`, `emptyCartTimeoutSeconds`, `departureSpeed`.

## Fase c1 — binario deviatore

Ogni deviatore ha un **lato speciale** e un **modo** (dalla GUI, click destro a mano vuota):
- **Entrata unica** (diramazione): si entra solo dal lato speciale, gli altri 3 lati sono uscite.
- **Uscita unica** (confluenza): si entra dagli altri 3 lati e si esce sempre dal lato speciale.
- **Uscita di default / ramo mostrato**: dritto, sinistra o destra (per chi entra dal lato speciale).

Ogni vagonetto LRW decide la forma del binario **quando entra** e la mantiene finché non esce:
due vagonetti di fila possono quindi prendere strade diverse. Lo scambio mostra sempre l'ultima
strada usata. In c1 la diramazione usa sempre l'uscita di default (in c3 la sceglierà Dijkstra).
I vagonetti vanilla trattano il deviatore come uno scambio fisso sul ramo mostrato.

Consiglio di costruzione: posa prima i binari dei rami, poi piazza il deviatore. I binari vanilla
vicini non possono cambiare la forma del deviatore.

### Texture (6, ruotate dal blockstate)
`textures/block/deviation_rail_{in|out}_{straight|left|right}.png`, disegnate con il **lato
speciale in alto** (nord):
- `straight`: binario dall'alto al basso;
- `left`: curva dall'alto al bordo **destro** dell'immagine (chi viaggia verso sud gira a sinistra = est);
- `right`: curva dall'alto al bordo **sinistro** dell'immagine;
- `in` / `out`: il segno sul lato speciale (provvisorio: verde = entrata, rosso = uscita).

## Fase c2 — scoperta della rete

La mod segue i binari da ogni **partenza di stazione** e da ogni **uscita di deviatore** fino al nodo
successivo e salva il grafo in `<mondo>/lrw_network.json`. La scansione lavora un po' per tick
(`scanStepsPerTick`) e riparte da sola, 2 secondi dopo che:
- piazzi o rompi un deviatore, o cambi entrata/uscita nella sua GUI;
- registri o rompi una stazione;
- avvii un mondo che non ha ancora il file della rete.
Dalla fase c4 riparte da sola anche quando cambiano i binari (vedi sotto).

Comandi:
- `/lrw rete stato` — riepilogo, stazioni senza partenza, tratti con problemi;
- `/lrw rete dettagli` — ogni nodo con i suoi tratti in uscita;
- `/lrw rete ricostruisci` — nuova scansione completa (operatori).

Esiti di un tratto: **OK**, **non collegato** (uscita del deviatore senza binario: normale),
**binario interrotto**, **contromano** (arriva a un deviatore da una sua uscita, o contro una
partenza), **anello senza nodi**, **troppo lungo** (`maxSegmentLength`), **portale** (fase d).

## Fase c3 — instradamento automatico

- Per ogni destinazione la mod esegue un Dijkstra al contrario sul grafo (solo tratti **OK**):
  ogni diramazione sa da quale lato far uscire un vagonetto diretto lì. Costo = lunghezza del
  tratto + 8 per ogni nodo (a parità di strada preferisce meno deviatori). Le tabelle restano in
  cache e si rifanno a ogni nuova scansione.
- Se non c'è un percorso conosciuto il deviatore usa l'uscita di default e il passeggero viene avvisato.
- `maxNodes` (config): oltre questo numero di deviatori il viaggio viene interrotto.
- GUI stazione: le destinazioni senza percorso sono grigie con ✘ e il pulsante diventa
  "Parti (nessun percorso conosciuto!)". Si può partire lo stesso.

## Fase c4 — aggiornamento automatico

Ogni scansione "sorveglia" i blocchi dei tratti (con la forma del binario) e i punti dove un tratto
finisce (uscite non collegate, binari interrotti, lati delle stazioni senza partenza).
Qualunque modifica a uno di questi blocchi (giocatore, esplosione, binario che cade, pistone...)
che cambia la forma o toglie/aggiunge un binario fa ripartire la scansione dopo **5 secondi di calma**.
Un binario alimentato che si accende/spegne non conta.
All'avvio del server la rete viene riscansionata dopo 10 secondi (i blocchi sorvegliati non sono
salvati su file e così si notano anche le modifiche fatte a server spento).
`/lrw rete stato` mostra quanti blocchi sono sorvegliati.

GUI stazione: le destinazioni raggiungibili sono in cima, quelle senza percorso in fondo.

## Fase d — portali Nether ↔ Overworld

La rete è unica fra Overworld e Nether: i portali sono nodi del grafo e il teletrasporto dei
vagonetti LRW lo fa la mod (il gioco non li teletrasporta più da solo).

### Come si costruisce un portale ferroviario
```
  sezione (il binario attraversa il portale)

          O
          p          p = blocco portale
          p          O = ossidiana del telaio
  = = = = p = = = =  = = binari, alla stessa altezza della fila bassa del portale
  # # # # O # # # #  # = terreno; l'ossidiana bassa del telaio è interrata
```
- la fila più bassa di blocchi portale deve essere **all'altezza dei binari** (ossidiana del telaio
  interrata di un blocco);
- i binari arrivano e ripartono **dritti e perpendicolari** al portale, attaccati alla fila bassa,
  da uno o da entrambi i lati;
- dall'altra parte deve esserci **già** il portale collegato (lo trova come fa il gioco: coordinate
  ÷8 / ×8 e portale esistente più vicino). La mod non crea portali.

### Entrate e uscite (lato di marcia)
Sul doppio binario si viaggia sempre dallo stesso lato: chi entra in un portale sul binario di
**sinistra** esce dall'altra parte sul binario di **sinistra** (e lo stesso a destra).
Il lato di marcia (`trafficSide` nella config) di default è **AUTO**: la mod lo deduce dai binari
che arrivano ai portali seguendo la rete. Si può forzare con `LEFT` o `RIGHT`.
- binario attaccato al portale dal lato di marcia per chi **esce** = uscita;
- dal lato opposto = entrata; se ci arriva un tratto dal lato sbagliato è segnalato **contromano**;
- binario esattamente al centro del portale (portali larghi un numero dispari): entrata se la
  scansione ci arriva seguendo la rete, altrimenti uscita.
Se un portale ha più uscite valide, Dijkstra sceglie quella giusta per la destinazione.

Passando dal portale il passeggero ruota di quanto cambia la direzione di marcia: chi guardava
avanti continua a guardare avanti.

### Viaggio
Quando un vagonetto LRW tocca il portale, la mod lo sposta (passeggero compreso) sul binario
d'uscita del portale collegato, con la stessa velocità. Se il portale non è collegato o non ha
uscite, il viaggio si interrompe con un messaggio.
`/lrw rete stato` mostra quanti portali ci sono; `/lrw rete dettagli` le entrate, il teletrasporto
e le uscite di ogni portale.

## Mappa sinottica della rete

Si apre con il tasto **N** (modificabile in Opzioni > Controlli > Tasti, voce "Mappa della rete LRW",
categoria Varie) oppure con `/lrw rete mappa`. Tutti i giocatori la vedono, diagnostica compresa.

Impaginazione schematica (stile cartina della metropolitana):
- i nodi vicini (una stazione con i suoi deviatori, le coppie di deviatori del doppio binario)
  diventano un unico punto;
- l'ordine est/ovest e nord/sud resta quello vero, ma le distanze sono compresse e quasi uniformi;
- i collegamenti sono solo orizzontali, verticali o a 45°; il doppio binario è disegnato come due
  linee affiancate.

Uso:
- trascina per spostarti, rotellina per lo zoom (attorno al cursore);
- schede **Overworld / Nether**, pulsante **Su di me** e **Aggiorna**;
- **clic su una stazione** = partenza, **clic su un'altra** = arrivo: il percorso calcolato si
  illumina in giallo con lunghezza e numero di deviatori; **clic destro** lo cancella;
- **clic su un portale** (viola) = passa all'altra dimensione, centrata sul portale gemello;
- passando con il mouse su un punto: stazioni, coordinate, deviatori e problemi;
- in rosso: tratti contromano o interrotti (con ✘ dove finisce il binario) e punti con problemi.

**Vista di dettaglio** (zoom ≥ 3×, fino a 40×): i punti si "aprono" e si vedono i singoli nodi
e la **forma vera dei binari** (la scansione registra i punti dove il binario cambia direzione).
Gli assi sono compressi in modo crescente: binari che nel mondo non si incrociano non si incrociano
nemmeno sulla mappa. Simboli: stazioni (bianco), diramazioni (verde), confluenze (arancio),
portali (viola). Il trattino bianco di un deviatore indica il suo lato speciale (entrata unica per
le diramazioni, uscita unica per le confluenze). Ogni tratto è disegnato singolarmente.

Il verso di marcia è indicato da tre triangoli ▶ su ogni linea (partenza, metà, arrivo). Ogni verso
ha la sua corsia, spostata a destra rispetto a chi viaggia: il doppio binario appare come due linee
affiancate che non si sovrappongono.

### Vagonetti in viaggio
Pulsante **Vagonetti: OFF/ON** nella barra della mappa (spento di default, per risparmiare risorse).
Acceso, la mappa chiede ogni mezzo secondo al server la posizione di tutti i vagonetti LRW caricati in Overworld
e Nether: rombo **azzurro** = passeggeri, **arancio** = merci. Passandoci sopra con il mouse: chi è a
bordo e la destinazione. Lo stato del pulsante resta finché non chiudi il gioco.

### Ricerca e apertura dalla stazione
- Campo **Cerca stazione...** nella barra della mappa: mentre scrivi la mappa si centra sulla prima
  stazione che contiene il testo (anche nell'altra dimensione), con un anello azzurro; **Invio** passa
  alla successiva.
- Pulsante **Mappa** nella GUI della stazione: apre la mappa con il percorso già evidenziato da quella
  stazione alla destinazione selezionata. In questa modalità c'è una seconda riga in alto con il
  pulsante **Parti**: la partenza resta fissa sulla stazione d'origine, un clic su un'altra stazione
  sceglie la destinazione (clic destro: annulla la destinazione). Si può partire solo se si è ancora
  vicini (8 blocchi) al blocco della stazione.

## Informazioni di viaggio
Durante il viaggio la barra delle azioni mostra, ogni mezzo secondo:
`→ destinazione · mancano N blocchi · velocità b/s (b/min)`; quando il prossimo nodo è una
stazione compare anche `stazione X tra M`.
La distanza è quella del percorso scelto da Dijkstra; la velocità è misurata sul movimento reale.
Se il vagonetto non sa su quale tratto si trova (rete appena modificata) mostra solo destinazione e velocità.

## Binari veloci (da NETro)
8 binari con le stesse caratteristiche di NETro: rame, smeraldo, diamante, netherite, ognuno in
versione **alimentata** (redstone) e **auto alimentata** (sempre accesa). Accesi, portano il vagonetto
alla velocità del materiale (in salita restano a velocità normale).

Alte velocità sicure: lo spostamento extra avviene a piccoli passi (meno di mezzo blocco) e solo sopra
binari veloci accesi, dritti e in piano. Appena il blocco successivo è qualcos'altro (binario normale,
curva, salita, deviatore, attivatore, portale, fine binario) il vagonetto si ferma al bordo del blocco
e prosegue a velocità normale (8 b/s): niente slancio, niente frenata, nessun nodo saltato.
Non servono tratti cuscinetto: i binari veloci possono arrivare fino a ridosso di deviatori,
stazioni e portali. Funzionano anche come binario di
partenza delle stazioni.

Velocità in `config/lrw_rails.json` (blocchi/tick: rame 1.2, smeraldo 1.6, diamante 2.6, netherite 4.0).
Comandi:
- `/lrw binari info` — velocità attuali (tutti);
- `/lrw binari set <copper|emerald|diamond|netherite> <velocità>` — cambia e salva (operatori);
- `/lrw binari ricarica` — rilegge il file (operatori);
- `/lrw tachimetro` — accende/spegne il tachimetro sui vagonetti non LRW (sui vagonetti LRW la
  velocità è già nelle informazioni di viaggio).

## Merci: terminale e vagonetto merci

**Terminale merci** (`lrw:cargo_terminal`, ricetta: ferro, cassa, tramogge, redstone):
- al piazzamento si apre la GUI: **nome** e **destinazione** (solo altri terminali merci: lista separata
  dalle stazioni passeggeri). Clic destro accovacciato = riapre questa GUI; clic destro = inventario;
- inventario da **54 slot** (doppia cassa): le tramogge ci entrano e ne escono; il **comparatore** legge
  quanto è pieno;
- accanto a un **binario alimentato** (anche veloce) = **lancio**: con un **impulso redstone** (fronte di
  salita) tutto il contenuto passa su un vagonetto merci che parte verso la destinazione;
- accanto a un **binario attivatore** = **arrivo**: i vagonetti merci che arrivano vengono svuotati nel
  terminale e spariscono. Se il terminale è pieno il vagonetto resta fermo e scarica man mano che le
  tramogge liberano spazio;
- con entrambi i binari fa entrambe le cose.

**Vagonetto merci** (`lrw:lrw_cargo_minecart`):
- 54 slot, nessun passeggero, viaggia sulla rete LRW come quello passeggeri (deviatori, portali, binari veloci);
- **carica i chunk** (quello in cui si trova e quello verso cui va), anche dopo un riavvio del server;
- se resta fermo 30 s lontano da un terminale smette di caricare i chunk e compare sulla mappa in rosso
  ("✘ merci ferme"); se viene rimesso in moto riprende;
- se viene rotto lascia cadere il contenuto, non il vagonetto;
- texture: `textures/entity/lrw_cargo_minecart.png` (per ora copia di quella vanilla), cassa disegnata
  sopra come nel vagonetto vanilla.

## Texture (src/main/resources/assets/lrw/textures/)
| File | Uso |
|---|---|
| `block/station_top.png`, `block/station_side.png` | blocco stazione (sopra/sotto, lati) |
| `block/terminal_top.png`, `block/terminal_side.png` | terminale merci (sopra/sotto, lati) |
| `block/deviation_arrow_in.png`, `block/deviation_arrow_out.png` | freccia disegnata sopra il binario vanilla del deviatore (entrata unica / uscita unica), sfondo trasparente |
| `entity/lrw_minecart.png` | vagonetto (passeggeri e merci), schema del vagonetto vanilla |
| `entity/lrw_chest.png` | cassa del vagonetto merci, schema 64x64 della cassa vanilla (`entity/chest/normal.png`) |
| `item/deviation_rail.png` | oggetto deviatore |
Stazione e terminale merci come oggetti usano il modello 3D del blocco (nessuna texture item necessaria).
Il deviatore usa le texture vanilla `rail` e `rail_corner` più la freccia.

## Stazioni e terminali di transito
Una stazione (o un terminale merci) con la casella **"Di transito"** attiva nella sua GUI (spenta di
default; solo proprietario/operatori) e con **sia** l'arrivo (binario attivatore) **sia** la partenza
(binario alimentato) è **di transito**:
- un vagonetto **diretto lì** si ferma come sempre (passeggeri: scendono; merci: scarico nel terminale);
- un vagonetto diretto **altrove** "trapassa" il blocco: dall'attivatore viene spostato sul binario di
  partenza e riparte nella sua direzione, alla stessa velocità (nessun binario di transito fisico);
- se il binario di partenza è occupato, aspetta fermo sull'attivatore finché si libera.
Dijkstra fa passare i percorsi solo attraverso stazioni e terminali di transito; tutti gli altri sono
capolinea. Nella GUI della stazione la casella si applica subito; in quella del terminale con "Salva". Valgono le stesse regole per passeggeri e merci, e per entrambi i tipi di blocco.

