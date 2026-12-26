# LandoRailWay

**A complete railway network for Minecraft (NeoForge 26.4.1)**: named stations, automatic routing
through switch rails, Nether ↔ Overworld portals, fast rails, a live network map and automated
cargo trains.

| | |
|---|---|
| Mod ID | `lrw` |
| Minecraft | 26.4.1 |
| Loader | NeoForge 26.4.1.7-beta |
| Version | 0.2.0 |
| License | MIT |

> 🇮🇹 Versione italiana: [README.it.md](README.it.md)

---

## Features at a glance

- 🚉 **Passenger stations**: pick a destination from a list, press *Depart*, and ride.
- 🔀 **Switch rails** that route every minecart automatically to its destination (Dijkstra).
- 🔍 **Automatic network discovery** that keeps itself up to date when tracks change.
- 🌋 **Nether ↔ Overworld portals** as part of one single network.
- 🗺️ **Schematic network map** (metro-style) with route preview, search and live minecarts.
- ⚡ **8 fast rails** (copper, emerald, diamond, netherite; powered and self-powered).
- 📦 **Cargo terminals and cargo minecarts**: automatic freight with hoppers, redstone and chunk loading.
- 🔁 **Transit stations**: minecarts headed elsewhere pass straight through.
- ℹ️ **Trip info** in the action bar: destination, remaining distance, speed, next station.

---

## Blocks and items

| Block | Recipe |
|---|---|
| **LRW Station** | rails, powered rails, activator rails around a crafting table |
| **Switch rail** (`deviation_rail`) | 4 rails around a comparator |
| **LRW Cargo Terminal** | iron ingots, chest, 2 hoppers, redstone |
| **Fast rails** (×6) | gold ingots + copper / emerald / diamond / netherite + stick (powered) or redstone torch (self-powered) + redstone |

The LRW minecarts (passenger and cargo) are not crafted: stations and terminals spawn them.

---

## Passenger stations

### Building a station

```
  top view

        ║ A        A = ACTIVATOR rail (arrival), touching one side of the station
  ══ P [S]         P = POWERED rail (departure), straight, touching another side
                   S = LRW Station block
```

- The departure rail must be **powered** (lever, redstone torch, or a self-powered fast rail).
- The arrival activator rail must **not** be powered.

### Using it

1. Place the block. A registration screen opens where you choose the station's **public name**.
2. Right-click the station to see every other station. Each entry shows your personal nickname,
   the coordinates and the dimension. Your last destination is already selected.
3. Press **Depart**. An LRW minecart with the destination appears on the powered rail. Get in and it leaves.
4. When it reaches an activator rail next to the destination station, the minecart is removed (no item drop).
   Broken or empty LRW minecarts also disappear without dropping anything.

Unreachable destinations are listed at the bottom, greyed out with ✘. You can still depart,
but the switches will use their default exits.

**Transit allowed** checkbox (off by default; owner and operators only): see [Transit stations](#transit-stations).

---

## Switch rails

Each switch rail has a **special side** and a **mode**. Set both in its GUI (right-click with an empty hand).

- **Single entry** (diverging): minecarts enter only from the special side; the other 3 sides are exits.
- **Single exit** (merging): minecarts enter from the other 3 sides and always leave through the special side.
- **Default exit**: straight, left or right. It is used when no route is known.

Every LRW minecart decides the switch shape **when it enters** and keeps it until it leaves, so two
minecarts in a row can take different branches. The rail always shows the last branch used.
Vanilla minecarts treat it as a fixed rail on the shown branch.

> Tip: lay the branch rails first, then place the switch.

---

## Network discovery and routing

The mod follows the tracks from every **station departure** and every **switch exit** to the next
node and stores the graph in `<world>/lrw_network.json`.

- The scan runs a little each tick and restarts by itself when:
  - you place, break or reconfigure a switch;
  - you register or break a station;
  - any watched track block changes shape or disappears (after 5 seconds of calm).
- For every destination, a reverse **Dijkstra** tells each switch which exit to use.
  Cost = segment length + 8 per node, so routes with fewer switches win ties.
- Problems are detected and reported:
  - *not connected*;
  - *broken track*;
  - *wrong way* (a track that reaches a switch or departure against its direction);
  - *loop without nodes*;
  - *too long*.

### Commands

| Command | Who | Description |
|---|---|---|
| `/lrw rete stato` | all | Network summary and problems |
| `/lrw rete dettagli` | all | Every node with its outgoing segments |
| `/lrw rete mappa` | all | Open the network map |
| `/lrw rete ricostruisci` | operators | Full rescan |
| `/lrw binari info` | all | Current fast-rail speeds |
| `/lrw binari set <material> <speed>` | operators | Change and save a fast-rail speed |
| `/lrw binari ricarica` | operators | Reload `config/lrw_rails.json` |
| `/lrw tachimetro` | all | Toggle the speedometer on non-LRW minecarts |

---

## Nether ↔ Overworld portals

Portals are nodes of the graph, so the network spans both dimensions. The mod teleports LRW minecarts
itself, passenger included, keeping the same speed.

```
  cross-section (the track goes through the portal)

          O
          p          p = portal block
          p          O = obsidian frame
  = = = = p = = = =  = = rails, at the height of the lowest portal row
  # # # # O # # # #  # = ground; the bottom obsidian is buried
```

- The lowest row of portal blocks must be **at rail level**: the bottom obsidian is buried one block down.
- Rails arrive and leave **straight and perpendicular** to the portal.
- The linked portal on the other side must **already exist**. It is found the same way the game does it.

**Traffic side.** On double track you always drive on the same side: entering on the left track means
exiting on the left track on the other side. The default is `AUTO`, which detects the side from the network.
You can force `LEFT` or `RIGHT` in the config.

---

## Network map

Open it with **N**, which you can rebind under *Options > Controls*, or with `/lrw rete mappa`.

- **Metro-style layout**:
  - nearby nodes are merged into one point;
  - true compass order is kept, but distances are compressed;
  - lines run only horizontally, vertically or at 45°.
- **Navigation**: drag to pan, mouse wheel to zoom; **Overworld / Nether** tabs, **On me**, **Refresh**.
- **Route preview**: click a station (start), then another (destination). The route lights up in
  yellow with its length and number of switches. Right-click clears it.
- **Portals**: click a portal (purple) to jump to its twin in the other dimension.
- **Detail view** (zoom ≥ 3×):
  - you see individual nodes and the real track shapes;
  - direction arrows show the travel direction, with one lane per direction;
  - colours: stations white, diverging switches green, merging switches orange, portals purple,
    problems red.
- **Search** box: centres the map on the first matching station; Enter jumps to the next match.
- **Minecarts: ON/OFF** button (off by default):
  - shows all loaded LRW minecarts live, cyan for passenger carts and orange for cargo carts;
  - hover over a minecart to see its rider and destination.
- **Map** button in the station GUI: opens the map with the route from that station already shown,
  plus a **Depart** button. You can only depart while you are within 8 blocks of the station.

---

## Trip info

While riding, the action bar shows, every half second:

```
→ Destination · N blocks left · speed b/s (b/min) · station X in M
```

---

## Fast rails

Eight rails ported from the NETro mod:

| Material | Speed (blocks/tick) |
|---|---|
| copper | 1.2 |
| emerald | 1.6 |
| diamond | 2.6 |
| netherite | 4.0 |

Each material comes in a **powered** version (redstone) and a **self-powered** version (always on).

High speed is safe:
- the extra movement happens in small steps, and only on straight, flat, powered fast rails;
- when the next block is anything else (curve, slope, switch, station, portal, end of track), the
  minecart stops at the block edge and continues at normal speed;
- no buffer sections are needed, and no node is ever skipped.

Speeds are configurable in `config/lrw_rails.json` or with commands.

---

## Cargo

### LRW Cargo Terminal

- When placed, a GUI asks for a **name** and a **destination** (another cargo terminal).
  - Cargo terminals have their own list, separate from passenger stations.
  - *Shift + right-click* reopens this GUI; *right-click* opens the inventory.
- **54-slot inventory**: hoppers can insert and extract, and a **comparator** reads the fill level.
- **Next to a powered rail = launch.** On a **redstone pulse**, the whole content is moved into a cargo
  minecart that departs for the destination.
- **Next to an activator rail = arrival.** Incoming cargo minecarts are unloaded into the terminal and
  removed. If the terminal is full, the minecart waits and unloads as the hoppers free up space.
- With both rails, it does both.

### LRW Cargo Minecart

- Has 54 slots and no passenger. Uses the same network: switches, portals, fast rails.
- **Loads chunks** (the current chunk and the next one), even after a server restart.
- If it is stuck for 30 s away from a terminal:
  - it stops loading chunks;
  - it shows up in red on the map ("✘ stuck cargo");
  - it resumes once it moves again.
- When broken, it drops its contents but not itself.

---

## Transit stations

By default every station and terminal is a **terminus**. Tick **Transit allowed** in its GUI to make it
a transit stop. It also needs both an arrival activator rail and a departure powered rail.

- A minecart **headed there** stops as usual: passengers get off, cargo is unloaded.
- A minecart **headed elsewhere** "passes through" the block. It is moved from the activator rail to
  the departure rail and continues at the same speed. No physical bypass track is needed.
- If the departure rail is occupied, the minecart waits until it is free.
- Routing (and the map) only runs routes through transit stations.
- In the station GUI the checkbox applies immediately; in the terminal GUI it applies on **Save**.

---

## Configuration

**`config/lrw-synced.toml`** (or `<world>/syncedconfig/lrw-synced.toml`):

| Key | Default | Meaning |
|---|---|---|
| `maxNodes` | 64 | Maximum switches in one trip |
| `emptyCartTimeoutSeconds` | 10 | Empty LRW minecarts are removed after this time |
| `departureSpeed` | 0.4 | Departure speed (blocks/tick) |
| `maxSegmentLength` | 10000 | Longest segment the scanner follows |
| `scanStepsPerTick` | 2000 | Scanner workload per tick |
| `trafficSide` | AUTO | `AUTO`, `LEFT` or `RIGHT` |

**Other files:**
- `config/lrw_rails.json`: fast-rail speeds.
- `<world>/lrw_stations.json`: shared registry of stations and terminals (names, nicknames, last destinations, transit flag).
- `<world>/lrw_network.json`: the scanned network graph.

---

## Building from source

Requirements: **JDK 25**.

```bash
git clone https://github.com/smario82/LandoRailWays.git
cd LandoRailWays
./gradlew build            # the jar ends up in build/libs/
./gradlew runClient        # start a development client
```

In IntelliJ IDEA, open the folder as a Gradle project and use the generated run configurations.

### Project structure

```
com.landonfire.lrw
├── block      station, switch rail, cargo terminal, fast rails
├── entity     LRW passenger/cargo minecarts, trips, transit
├── menu       server-side GUI logic
├── client     screens (station, switch, cargo, network map), renderer
├── network    custom packets
├── routing    graph, scanner, watcher, Dijkstra router, portals, commands
├── rails      fast-rail config and commands
└── station    station registry and helpers
```

---

## Credits

**LandoRailWay** was created by **LandOnFire** ([smario82](https://github.com/smario82)), with a big
help from **Claude** (Anthropic), the AI assistant that wrote most of the code together with me,
step by step, from the first station to the transit system. Thank you, Claude! 🚂

The fast rails come from my other mod, [LandOnFire.NETro](https://github.com/smario82/LandOnFire.NETro).

## License

[MIT](https://opensource.org/licenses/MIT): see `mod_license` in `gradle.properties`.
