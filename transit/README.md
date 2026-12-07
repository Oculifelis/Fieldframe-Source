# Fieldframe Transit

An optional addon with powered travel tubes, built only on Fieldframe's public API (`dev.fieldframe.api.*` and
`dev.fieldframe.neoforge.api.*`; the `checkApiOnly` task fails the build otherwise). Glass tubes, laid in smooth curves
between straight nodes (placed and bent like Create's Hypertubes), carry **players and mobs** between Tube Mouths. Lines branch at tube nodes, and a Stop Panel module picks the stop.
There is no stress system, and each trip costs RF.

Transit is data-driven. Tube Drive charge, RF, speed, line length, ride cooldown and the mobs that never ride are
datapack files ([docs/DATA.md](docs/DATA.md)).

**Requires Fundamentum** (`fundamentum` 1.17.0 or later, Oculifelis's shared library, which itself requires Curios): the
curve maths (`com.fundamentum.curve.Curve`) and the tube mesh renderer (`com.fundamentum.curve.client.TubeMesh`) live
there so other mods can use them too.

It lives outside Fieldframe because Fieldframe itself has no transport network of any kind (non-negotiable 5, owner's
decision 2026-10-30). Transit carries living things only, never items, fluids or power.

| Path | What |
| --- | --- |
| `shared/` | Textures, lang and the manual page for every edition (a resources source dir). |
| `neoforge-26.1.2/` | The NeoForge 26.1.2 edition (main). Package `dev.fieldframe.transit`. |
| `neoforge-1.21.1/` | Older NeoForge source port; GameTests pass (22/22, including KubeJS). Requires Fieldframe 0.4.1 and Fundamentum 1.30.0. |
| `forge-1.20.1/` | Forge source port; GameTests pass (22/22). Java 17; requires Fieldframe 0.4.1 and Fundamentum 1.30.0. |

NeoForge 1.21.1 and Forge 1.20.1 source ports are at version 0.3.0. The older-edition work was explicitly requested on November 13, 2026. See `COVERAGE.md` for parity and test status.

Created data (blockstates, the node and body models, item definitions, loot, recipes, tags, the GameTest
structure) and the art come from `python tools/gen_transit.py` (needs Pillow); lit faceplates from
`python tools/gen_glow_textures.py`.

## Build and test

```
cd neoforge-26.1.2 && JAVA_HOME="/c/Program Files/Java/jdk-25" ./gradlew publish      # in the main repo: Fieldframe to ../repo
# Fundamentum is read from its own published repo folder (fundamentum_repo in gradle.properties).
cd transit/neoforge-26.1.2 && JAVA_HOME="/c/Program Files/Java/jdk-25" ./gradlew build runGameTestServer
```

`./gradlew runClient -Psmoke` (on the hidden desktop, muted run folder) opens a flat world, lays three curves, saves
`run/screenshots/<shots>-*.png` (`-Pshots=before|after`, default `transit`): the line, close-ups of node, curve, mouths
and drive, the items in frames, three laying previews (valid, long S, too long), a ride from inside and a pig riding
seen from outside; then quits.

`build` runs the unit tests (`TripCostTest`); the GameTests (`TrGameTests`, 10) ride a pig and a player through a
line of two curves and a node, check that a missing drive, a redstone lock, a dead end and items never start a trip,
that breaking a curve ends a trip and takes the whole curve, that tubes in hand lay a curve (cost, new node, carrying
on, refund when broken), that bad curves (too sharp, too long, blocked, into itself) are refused, and that touching
ends join in line.

## How it works

- A **Transit Tube** (`TubeBlock`, `TubeNodeEntity`) placed on a block is a one-block straight node along that
  face's axis, with an end on each side of the axis. Parts whose ends touch in line join with no curve.
- **Laying** (`TubeItem`, `TubePlan`) starts with a right-click on a free end with tubes in hand. The stack glows and the
  client previews the curve as a glowing ghost of the tube, a ring at each end (green, or red with the reason on the
  action bar). Right-click another free end to
  join it, or a block to put a new node there, turned so the curve runs straight into it; laying carries on from its
  far end. Sneak-right-click stops. A curve is a Fundamentum cubic Bezier that leaves and enters each end straight;
  it costs a tube per block of length (plus the new node) and is refused when longer than `max_curve_length` (32),
  bent tighter than `min_bend_radius` (1 block) or doubling back, or through anything solid. Both limits are in the
  server config `fieldframe_transit-server.toml`.
- The blocks a **curve** passes through (`Tubes`, `TubeBodyBlock`) hold invisible Tube Bodies shaped like the
  curve, so it is solid all along. Breaking any body, or the node or mouth at either end, removes the whole curve and
  drops the tubes paid for it. The end a curve was laid from owns it and draws it (`client/TubeRenderer`, a block
  entity renderer using Fundamentum's `TubeMesh`, lit block by block).
- A **Tube Mouth** (`TubeMouthBlock`) opens on its front, and a tube joins its back (its one end). An entrance takes in mobs that step
  into the space in front, and players who walk in looking at it or right-click it (sneaking never enters). Every mouth
  is an exit. A redstone signal locks an entrance, except redstone driving a Stop Panel (below).
- The **Tube Drive** (`TubeDrive`, a Fieldframe module) sits on a chassis side facing an entrance mouth. It fills its own
  charge from the chassis's RF and pays each trip up front. Its `enable` signal (unbound: on) gates the entrance.
- On each **trip** (`TubeRoute`, `TubeTravel`) the route (mouth, curve, node, curve, ..., mouth) is found when the trip starts and refused with a reason (no tube,
  dead end, unloaded, too long, exit blocked). Travellers move with no physics, eyes in the tube, at the drive's speed;
  a tube broken ahead ends the trip there. Logging out or the server stopping ends a trip at the exit.
- A curve laid onto one of a node's four sides makes a **junction** (`TubeRoute`). Riders go straight on
  at every junction unless a stop is picked. Design and as-built notes: [docs/junctions.md](docs/junctions.md).
- The **Stop Panel** is a Fieldframe module on the drive's chassis. Its 3 by 3 button face holds five stops per page,
  nearest first, Straight on, previous and next page and a status lamp. A sign next to a Tube Mouth names the stop
  and a `#RRGGBB` sign line colours it. A redstone signal of N (face or `stop` binding, the stronger counts) picks stop N.
  Redstone that drives the panel never locks the Tube Mouth (`MouthLock`). A chassis carrying the panel counts only
  its own output, not power led through it, and dust in the line that reaches the panel's face is ignored. A lever or
  other power on the mouth itself still locks it.

## Data-driven numbers

Every number is a Tube Drive tunable, so packs change them with Fieldframe's tuning data
(`data/<ns>/fieldframe/tuning/*.json`) or KubeJS `FieldframeEvents.tuning`:

| Tunable | Default | Meaning |
| --- | --- | --- |
| `charge_capacity` | 20,000 RF | the drive's own charge on a Basic chassis |
| `capacity_per_tier` | 20,000 RF | more charge for each chassis tier above Basic (Resonant: 100,000 RF) |
| `charge_rf_per_tick` | 200 RF/t | how fast it fills from the chassis, times the chassis speed |
| `rf_per_trip` | 200 RF | fixed part of a trip |
| `rf_per_block` | 20 RF | per block of tube (curve length, rounded up) |
| `speed` | 0.8 blocks/t | times the chassis speed (Speed upgrades) |
| `max_length` | 160 blocks | longest line a drive pushes on a Basic chassis (all its curves and nodes) |
| `length_per_tier` | 128 blocks | more line length for each chassis tier above Basic (Resonant: 672 blocks) |
| `cooldown` | 40 ticks | how long a traveller waits before it can ride again |

Entity types in the tag `fieldframe_transit:no_tube_travel` never ride (empty by default). Packs add
bosses or other mobs there. [docs/DATA.md](docs/DATA.md) lists everything packs can change.

NeoForge 26.2 and 26.3 editions use the matching Fieldframe 0.3.7, required Fundamentum 1.30.0 and Metallurgy 1.4.4. Build and GameTest results, API adaptations and limits are in [PORTS-26X.md](PORTS-26X.md).
