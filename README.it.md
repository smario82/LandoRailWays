# LandoRailWay

**Una rete ferroviaria completa per Minecraft (NeoForge 26.4.1)**: stazioni con nome, instradamento
automatico con i binari deviatori, portali Nether ↔ Overworld, binari veloci, una mappa della rete
in tempo reale e treni merci automatici.

| | |
|---|---|
| Mod ID | `lrw` |
| Minecraft | 26.4.1 |
| Loader | NeoForge 26.4.1.7-beta |
| Versione | 0.2.0 |
| Licenza | MIT |

> 🇬🇧 English version: [README.md](README.md)

---

## Funzioni in breve

- 🚉 **Stazioni passeggeri**: scegli una destinazione dalla lista, premi *Parti* e viaggia.
- 🔀 **Binari deviatori** che instradano ogni vagonetto da soli fino alla destinazione (Dijkstra).
- 🔍 **Scoperta automatica della rete**, che si aggiorna da sola quando cambiano i binari.
- 🌋 **Portali Nether ↔ Overworld** che fanno parte di un'unica rete.
- 🗺️ **Mappa schematica della rete** (stile metropolitana) con anteprima del percorso, ricerca e vagonetti in tempo reale.
- ⚡ **8 binari veloci** (rame, smeraldo, diamante, netherite; alimentati e auto alimentati).
- 📦 **Terminali merci e vagonetti merci**: trasporto automatico con tramogge, redstone e caricamento dei chunk.
- 🔁 **Stazioni di transito**: i vagonetti diretti altrove le attraversano senza fermarsi.
- ℹ️ **Informazioni di viaggio** nella barra delle azioni: destinazione, distanza rimanente, velocità, prossima stazione.

---

## Blocchi e oggetti

| Blocco | Ricetta |
|---|---|
| **Stazione LRW** | binari, binari alimentati e binari attivatori attorno a un banco da lavoro |
| **Binario deviatore LRW** (`deviation_rail`) | 4 binari attorno a un comparatore |
| **Terminale merci LRW** | lingotti di ferro, cassa, 2 tramogge, redstone |
| **Binari veloci** (×6) | lingotti d'oro + rame / smeraldo / diamante / netherite + bastone (alimentato) o torcia di redstone (auto alimentato) + redstone |

I vagonetti LRW (passeggeri e merci) non si fabbricano: li generano le stazioni e i terminali.

---

## Stazioni passeggeri

### Costruire una stazione

```
  vista dall'alto

        ║ A        A = binario ATTIVATORE (arrivo), attaccato a un lato della stazione
  ══ P [S]         P = binario ALIMENTATO (partenza), dritto, attaccato a un altro lato
                   S = blocco Stazione LRW
```

- Il binario di partenza deve essere **alimentato** (leva, torcia di redstone o un binario veloce auto alimentato).
- Il binario attivatore di arrivo **non** va alimentato.

### Come si usa

1. Piazza il blocco. Si apre la schermata di registrazione, dove scegli il **nome pubblico** della stazione.
2. Clic destro sulla stazione per vedere tutte le altre stazioni. Ogni voce mostra il tuo soprannome
   personale, le coordinate e la dimensione. L'ultima destinazione è già selezionata.
3. Premi **Parti**. Sul binario alimentato compare un vagonetto LRW con la destinazione: sali e parte.
4. Quando raggiunge un binario attivatore accanto alla stazione di destinazione, il vagonetto viene
   ritirato (non lascia oggetti). Anche i vagonetti LRW rotti o vuoti spariscono senza lasciare nulla.

Le destinazioni non raggiungibili sono in fondo alla lista, in grigio con ✘. Puoi partire lo stesso,
ma i deviatori useranno le loro uscite predefinite.

Casella **Transito consentito** (spenta di default; solo proprietario e operatori): vedi [Stazioni di transito](#stazioni-di-transito).

---

## Binari deviatori

Ogni deviatore ha un **lato speciale** e un **modo**. Si impostano entrambi nella sua GUI (clic destro a mano vuota).

- **Entrata unica** (diramazione): i vagonetti entrano solo dal lato speciale; gli altri 3 lati sono uscite.
- **Uscita unica** (confluenza): i vagonetti entrano dagli altri 3 lati ed escono sempre dal lato speciale.
- **Uscita predefinita**: dritto, sinistra o destra. Si usa quando non si conosce un percorso.

Ogni vagonetto LRW decide la forma del deviatore **quando entra** e la mantiene finché non esce: due
vagonetti di fila possono quindi prendere rami diversi. Il binario mostra sempre l'ultimo ramo usato.
I vagonetti vanilla lo trattano come un binario fisso sul ramo mostrato.

> Consiglio: posa prima i binari dei rami, poi piazza il deviatore.

---

## Scoperta della rete e instradamento

La mod segue i binari da ogni **partenza di stazione** e da ogni **uscita di deviatore** fino al nodo
successivo e salva il grafo in `<mondo>/lrw_network.json`.

- La scansione lavora un po' a ogni tick e riparte da sola quando:
  - piazzi, rompi o riconfiguri un deviatore;
  - registri o rompi una stazione;
  - un blocco di binario sorvegliato cambia forma o sparisce (dopo 5 secondi di calma).
- Per ogni destinazione, un **Dijkstra** al contrario dice a ogni deviatore quale uscita usare.
  Costo = lunghezza del tratto + 8 per nodo, così a parità di strada vince il percorso con meno deviatori.
- I problemi vengono rilevati e segnalati:
  - *non collegato*;
  - *binario interrotto*;
  - *contromano* (un tratto che arriva a un deviatore o a una partenza nel verso sbagliato);
  - *anello senza nodi*;
  - *troppo lungo*.

### Comandi

| Comando | Chi | Descrizione |
|---|---|---|
| `/lrw rete stato` | tutti | Riepilogo della rete e problemi |
| `/lrw rete dettagli` | tutti | Ogni nodo con i suoi tratti in uscita |
| `/lrw rete mappa` | tutti | Apre la mappa della rete |
| `/lrw rete ricostruisci` | operatori | Nuova scansione completa |
| `/lrw binari info` | tutti | Velocità attuali dei binari veloci |
| `/lrw binari set <materiale> <velocità>` | operatori | Cambia e salva la velocità di un binario veloce |
| `/lrw binari ricarica` | operatori | Rilegge `config/lrw_rails.json` |
| `/lrw tachimetro` | tutti | Accende/spegne il tachimetro sui vagonetti non LRW |

---

## Portali Nether ↔ Overworld

I portali sono nodi del grafo, quindi la rete comprende entrambe le dimensioni. La mod teletrasporta
da sola i vagonetti LRW, passeggero compreso, alla stessa velocità.

```
  sezione (il binario attraversa il portale)

          O
          p          p = blocco portale
          p          O = telaio di ossidiana
  = = = = p = = = =  = = binari, all'altezza della fila più bassa del portale
  # # # # O # # # #  # = terreno; l'ossidiana in basso è interrata
```

- La fila più bassa di blocchi portale deve essere **all'altezza dei binari**: l'ossidiana in basso è interrata di un blocco.
- I binari arrivano e ripartono **dritti e perpendicolari** al portale.
- Il portale collegato dall'altra parte deve **esistere già**. Viene trovato come lo trova il gioco.

**Lato di marcia.** Sul doppio binario si viaggia sempre dallo stesso lato: chi entra sul binario di
sinistra esce sul binario di sinistra dall'altra parte. Il default è `AUTO`, che deduce il lato dalla rete.
Nella configurazione si può forzare `LEFT` o `RIGHT`.

---

## Mappa della rete

Si apre con **N**, che puoi cambiare in *Opzioni > Controlli*, oppure con `/lrw rete mappa`.

- **Impaginazione stile metropolitana**:
  - i nodi vicini vengono uniti in un unico punto;
  - l'ordine dei punti cardinali resta quello vero, ma le distanze sono compresse;
  - le linee sono solo orizzontali, verticali o a 45°.
- **Navigazione**: trascina per spostarti, rotellina per lo zoom; schede **Overworld / Nether**, **Su di me**, **Aggiorna**.
- **Anteprima del percorso**: clic su una stazione (partenza), poi su un'altra (arrivo). Il percorso si
  illumina in giallo con lunghezza e numero di deviatori. Il clic destro lo cancella.
- **Portali**: clic su un portale (viola) per passare al suo gemello nell'altra dimensione.
- **Vista di dettaglio** (zoom ≥ 3×):
  - si vedono i singoli nodi e la forma vera dei binari;
  - le frecce indicano il verso di marcia, con una corsia per ogni verso;
  - colori: stazioni bianche, diramazioni verdi, confluenze arancioni, portali viola, problemi rossi.
- Campo **Cerca stazione...**: centra la mappa sulla prima stazione che corrisponde; Invio passa alla successiva.
- Pulsante **Vagonetti: ON/OFF** (spento di default):
  - mostra in tempo reale tutti i vagonetti LRW caricati, azzurri per i passeggeri e arancioni per le merci;
  - passando con il mouse su un vagonetto si vedono chi è a bordo e la destinazione.
- Pulsante **Mappa** nella GUI della stazione: apre la mappa con il percorso da quella stazione già
  evidenziato, più un pulsante **Parti**. Si può partire solo entro 8 blocchi dalla stazione.

---

## Informazioni di viaggio

Durante il viaggio la barra delle azioni mostra, ogni mezzo secondo:

```
→ Destinazione · mancano N blocchi · velocità b/s (b/min) · stazione X tra M
```

---

## Binari veloci

Otto binari portati dalla mod NETro:

| Materiale | Velocità (blocchi/tick) |
|---|---|
| rame | 1.2 |
| smeraldo | 1.6 |
| diamante | 2.6 |
| netherite | 4.0 |

Ogni materiale esiste in versione **alimentata** (redstone) e **auto alimentata** (sempre accesa).

L'alta velocità è sicura:
- lo spostamento extra avviene a piccoli passi, e solo su binari veloci accesi, dritti e in piano;
- quando il blocco successivo è qualcos'altro (curva, salita, deviatore, stazione, portale, fine
  binario), il vagonetto si ferma al bordo del blocco e prosegue a velocità normale;
- non servono tratti cuscinetto e nessun nodo viene mai saltato.

Le velocità si configurano in `config/lrw_rails.json` o con i comandi
(nei comandi i materiali si scrivono in inglese: `copper`, `emerald`, `diamond`, `netherite`).

---

## Merci

### Terminale merci LRW

- Quando lo piazzi, una GUI chiede un **nome** e una **destinazione** (un altro terminale merci).
  - I terminali merci hanno una lista propria, separata dalle stazioni passeggeri.
  - *Shift + clic destro* riapre questa GUI; *clic destro* apre l'inventario.
- **Inventario da 54 slot**: le tramogge possono inserire ed estrarre, e un **comparatore** legge il livello di riempimento.
- **Accanto a un binario alimentato = lancio.** Con un **impulso redstone**, tutto il contenuto passa su un
  vagonetto merci che parte verso la destinazione.
- **Accanto a un binario attivatore = arrivo.** I vagonetti merci in arrivo vengono svuotati nel terminale
  e ritirati. Se il terminale è pieno, il vagonetto aspetta e scarica man mano che le tramogge liberano spazio.
- Con entrambi i binari fa entrambe le cose.

### Vagonetto merci LRW

- Ha 54 slot e nessun passeggero. Usa la stessa rete: deviatori, portali, binari veloci.
- **Carica i chunk** (quello in cui si trova e il successivo), anche dopo un riavvio del server.
- Se resta fermo per 30 s lontano da un terminale:
  - smette di caricare i chunk;
  - compare in rosso sulla mappa ("✘ merci ferme");
  - riprende appena si rimette in moto.
- Se viene rotto lascia cadere il contenuto, ma non sé stesso.

---

## Stazioni di transito

Di default ogni stazione e terminale è un **capolinea**. Spunta **Transito consentito** nella sua GUI per
renderlo una fermata di transito. Servono anche un binario attivatore di arrivo e un binario alimentato di partenza.

- Un vagonetto **diretto lì** si ferma come sempre: i passeggeri scendono, le merci vengono scaricate.
- Un vagonetto **diretto altrove** "attraversa" il blocco: viene spostato dal binario attivatore al binario
  di partenza e prosegue alla stessa velocità. Non serve nessun binario di scavalcamento fisico.
- Se il binario di partenza è occupato, il vagonetto aspetta finché si libera.
- L'instradamento (e la mappa) fa passare i percorsi solo attraverso le stazioni di transito.
- Nella GUI della stazione la casella vale subito; in quella del terminale vale dopo **Salva**.

---

## Configurazione

**`config/lrw-synced.toml`** (oppure `<mondo>/syncedconfig/lrw-synced.toml`):

| Chiave | Default | Significato |
|---|---|---|
| `maxNodes` | 64 | Numero massimo di deviatori in un viaggio |
| `emptyCartTimeoutSeconds` | 10 | I vagonetti LRW vuoti vengono ritirati dopo questo tempo |
| `departureSpeed` | 0.4 | Velocità di partenza (blocchi/tick) |
| `maxSegmentLength` | 10000 | Tratto più lungo che lo scanner segue |
| `scanStepsPerTick` | 2000 | Lavoro dello scanner per tick |
| `trafficSide` | AUTO | `AUTO`, `LEFT` o `RIGHT` |

**Altri file:**
- `config/lrw_rails.json`: velocità dei binari veloci.
- `<mondo>/lrw_stations.json`: registro condiviso di stazioni e terminali (nomi, soprannomi, ultime destinazioni, transito).
- `<mondo>/lrw_network.json`: il grafo della rete scansionata.

---

## Compilare dai sorgenti

Requisiti: **JDK 25**.

```bash
git clone https://github.com/smario82/LandoRailWays.git
cd LandoRailWays
./gradlew build            # il jar finisce in build/libs/
./gradlew runClient        # avvia un client di sviluppo
```

In IntelliJ IDEA apri la cartella come progetto Gradle e usa le configurazioni di avvio generate.

### Struttura del progetto

```
com.landonfire.lrw
├── block      stazione, binario deviatore, terminale merci, binari veloci
├── entity     vagonetti LRW passeggeri/merci, viaggi, transito
├── menu       logica delle GUI lato server
├── client     schermate (stazione, deviatore, merci, mappa della rete), renderer
├── network    pacchetti personalizzati
├── routing    grafo, scanner, sorveglianza, router Dijkstra, portali, comandi
├── rails      configurazione e comandi dei binari veloci
└── station    registro delle stazioni e funzioni di supporto
```

---

## Riconoscimenti

**LandoRailWay** è stata creata da **LandOnFire** ([smario82](https://github.com/smario82)), con il grande
aiuto di **Claude** (Anthropic), l'assistente AI che ha scritto con me la maggior parte del codice,
passo dopo passo, dalla prima stazione fino al sistema di transito. Grazie, Claude! 🚂

I binari veloci vengono dall'altra mia mod, [LandOnFire.NETro](https://github.com/smario82/LandOnFire.NETro).

## Licenza

[MIT](https://opensource.org/licenses/MIT): vedi `mod_license` in `gradle.properties`.
