# Transit 0.3.0: junctions with stops (design)

Status is built in Transit 0.3.0 (Stop Panel, junction routing). Picking a stop is decided as a button panel on the block (the owner's call, round `transit-panel`). The face was changed after the first design to a 3 by 3 grid; see "Layout" and "As built".
Rounds `transit-junctions`, `transit-pick-stop` and `transit-panel` are closed. Parts marked FIXED do not depend on the
panel. What is still open is listed under "Open for later".

## Today
A line is a chain of Tube Mouth, curve, node (straight through), curve, ..., Tube Mouth. `TubeRoute.find` walks it
from the entrance mouth's back end and stops at the first mouth it meets. Every part has at most two ends, so there
is only ever one way to go.

## What changes
- **Junction.** A new part with more than two ends. Curves join its ends like a node's. Breaking it removes every
  curve on it, as with nodes.
- **Stops.** Every Tube Mouth that is not the entrance is a stop. A stop can have a name.
- **Picking.** A Stop Panel, a module with a bunch of buttons, on the entrance drive's chassis (or a redstone signal on
  it) picks a stop. The trip then follows the shortest path through the network to that stop.

## FIXED parts (no answers needed)
- **Graph route finding.** `TubeRoute.find(level, entrance, facing, maxLength, target)` searches the network
  (Dijkstra over ends, cost = curve length + 1 block per part crossed). Visited set is over (pos, dir) ends, so loops
  never trap it. Inside a junction any end can go to any other end except the one it came in by.
  The search stops at the target mouth. With no target given it keeps the old behaviour on a plain line
  (the only mouth reachable), so 0.2.x lines work unchanged.
- **Stop list.** `TubeRoute.stops(level, entrance, facing, maxLength)` returns every mouth reachable from the
  entrance within the drive's length, with its length. Used by the picker and by mobs.
- **Refusals.** The old keys stay (no_tube, dead_end, unloaded, too_long, exit_blocked). New: `no_stop` (no stop
  picked and the line branches) and `stop_gone` (the picked stop is no longer reachable: broken, unloaded or too far).
- **Length limit.** max_length applies to the path actually taken, not the whole network.
- **Junction ends** in the search use the junction block's centre as the turning point, so the traveller's path
  through a junction is a short curve inside the block (drawn with Fundamentum `Curve.between` of the two ends).
- **Old saves.** A traveller saved mid-trip keeps only its exit in its data, as now. Nothing else is saved per trip.

## Gameplay choices
1. Junction look and placement.
2. How a rider picks a stop.
3. How stops get names.
4. What mobs do at a branching entrance.
5. Stops along the way (through-stations).
6. Costs.

## Decided
- Junctions are plain Tube Nodes. A node takes extra curves from its four sides; no new block.
- No Station block in 0.3.0. A line with a stop part way along is a branch to a second mouth.
- Costs stay as they are, with tubes per block of curve and no recipe changes.
- Picking a stop is a Stop Panel with buttons on the block (the owner's call). Stop names and mobs: see "Picking a stop"
  below.

## Picking a stop
**Decided.** The owner's call, round `transit-panel`, item pick-stop-2, closed with Mark complete. His final words:
"no i want it to have a bunch of buttons and when ur looking at onme itll say what it is and u can pick the button on
the block". So the panel is a module with a bunch of buttons on the block. Looking at a button says what it is. A press
on the block picks it. The rest of this section is the design that follows from those words. No code is written yet.

Session defaults inside that decision, kept unless the owner changes them: signs name stops; mobs ride to the signal's
pick, else the set stop, else straight on; one pick per chassis; a redstone signal beats a hand pick; the 3 by 3 layout
on the four side faces below. Fixed around it: nodes branch from the side (no junction block), no Station block in
0.3.0, trip costs unchanged (rf_per_trip plus rf_per_block for the path taken). The Stop Panel is the one new recipe.

Terms used below. A node with three or more joined ends is a junction. A node with two joined ends is a bend, even
when one of them is a side end, and riders always pass it. "Straight on" at a junction means: a rider that came in by
an axis end leaves by the opposite axis end. A rider that came in by a side end has no straight way.

### How modules attach (read from the 26.1.2 code)
- A chassis has six faces and holds one module on each (`ChassisCore.faces`). `ModuleDefinition.faces(...)` limits
  which faces a module may take; the default is all six. A chassis faces one horizontal direction, so FRONT, BACK, LEFT
  and RIGHT are always vertical faces and TOP is always up (`Orientation`). The Configurator removes a module
  (sneak-use).
- Modules on one chassis find each other through `ModuleContext.chassis().peers()` (face, definition, working), as the
  Hot and Cold Junction do. No link to set.
- An empty-hand use on a face reaches `ChassisBlock.interact`, which has the full `BlockHitResult`. It passes the module
  only `onPlayerUse(sneaking)` (used by the Hand Crank): no player and no hit spot. That is the gap the buttons close.
  A taken use costs 0.05 exhaustion and keeps the machine screen from opening; the Configurator still opens it.
- Which face a click acts on comes from `sideFor`, through `EdgeAim`. A click within 3 texels of an edge that borders a
  covered neighbour is redirected to that covered face.
- A module can read redstone on its own face (`ChassisWorld.redstoneInput(face)` with `Exposure.REDSTONE_IN`) and read
  or drive the sixteen signal channels through bindings.
- Lamps on a face come from `ChassisBakedModel.markQuad(quad, sprite, texelRect, lit)`, a full-bright sprite over a
  texel rect, as `FaceGauge` does for the Indicator Panel (sprites `block/mark/lamp_green`, `lamp_amber`, `lamp_red`).
  The chassis already sends per-face data to clients in `ChassisBlockEntity.writeClient` (module, severity, marks,
  gauge), resent with `sendBlockUpdated` and rate limited to once per 4 ticks.
- A new module needs a registration (`FieldframeRegistry.registerModule`), a face texture at
  `<ns>:block/module/<id>`, an item model (plus `items/<id>.json` on 26.x), lang keys `module.<ns>.<id>` and `.desc`
  plus its statuses, a creative tab entry (`FieldframeForgeApi.moduleItem`), a manual paragraph and a shaped recipe
  around `fieldframe:blank_module`. Transit generates the art, models and recipes in `tools/gen_transit.py` for all
  five editions.
- The Tube Drive faces one mouth and announces itself in `DRIVES` under the block in front of its face. Several
  entrances on one chassis means several drives on different faces.

### Stop Panel (decided design)
A new Transit module, Stop Panel (`fieldframe_transit:stop_panel`, category DISPLAY), on a free side face of a chassis
that holds a Tube Drive. The drive's face touches the entrance mouth, so the panel sits at the platform. It is limited
to the four side faces with `faces(FRONT, BACK, LEFT, RIGHT)`: those are always vertical, so a click maps to a texel
with no guessing about how a top or bottom texture is turned.

**Layout.** The face texture is 16 by 16 texels with a 3 by 3 grid of buttons, each 4 texels square on a 5-texel
pitch, the grid starting at texel (1, 1) (`ButtonGrid(3, 3, 1, 1, 5, 4)`). Buttons are numbered 0 to 8, row by row from
the top left as seen facing the face.
- Buttons 0, 1, 2, 3 and 5 are stop buttons, five stops per page. They show the stops nearest first in that order.
- Button 4, the centre, is Straight on.
- Button 6 is Previous page, 7 is Next page.
- Button 8 is a status lamp. It can be looked at and pressed like the others. A press does nothing.

**Setting the stop.** Pressing a stop button saves that stop's position as the pick, so a new nearer stop never shifts
it. Pressing Straight on clears the pick. Pressing the stop that is already picked changes nothing. The list is every
stop the chassis's drives reach within their length, nearest first, ties broken by position (y, then x, then z) so the
numbers stay put.

**Pressing a button (per-button click detection).**
- The use packet already carries the hit spot, so there is no new network packet. The server works the button out.
- In `ChassisBlock.interact`, for an empty main hand (a held Configurator or other item keeps its current path): if the
  clicked face is a side face whose module declares a button grid, map the block-local hit (x, y, z) to a texel. Seen
  facing the face, u runs left to right and v runs down from the top: north u = 1 - x, south u = x, east u = 1 - z, west
  u = z, and v = 1 - y. The texel is (floor(16u), floor(16v)) clamped to 0 to 15. The button is the grid cell whose 4 by 4
  square holds the texel, else none.
- A hit on a button skips the `EdgeAim` redirect and goes to a new `ChassisCore.playerButton(face, button, sneaking)`,
  which calls the module's `onButton`. The redirect has to be skipped: 8 of the 9 buttons touch the 3-texel band, so
  a press next to a covered neighbour would otherwise land on that neighbour's module.
- A taken press costs 0.05 exhaustion, swings the arm and plays the stone button click. The machine screen does not
  open. Sneaking makes no difference on a button.
- A click on the gap or margin between buttons (no button) takes today's path: use, then the machine screen. The panel
  takes no `onPlayerUse`. A press on an unused stop slot, an inert pager button or the status lamp is taken and does
  nothing, so a stray click does not open the screen.
- The mapping is one pure function in `common` with unit tests for all four faces, the gaps and the corners. The
  client HUD uses the same function.

**Looking at a button (tooltip).**
- The server builds a label for each button of the page on show: a `ButtonLabel` of a lang key and string arguments
  (strings only, so no per-edition component serialising). The labels go to clients with the chassis's existing
  per-face sync, sent only when they change, under the same 4-tick limit. The panel re-reads sign names every 40 ticks
  and the stop list whenever a tube link changes.
- A new client layer, `ButtonHud`, is modelled on `ExchangerHud` and registered in `FfClient` in every edition (NeoForge
  uses `RegisterGuiLayersEvent` with `registerAbove(VanillaGuiLayers.CROSSHAIR, ...)`; forge-1.20.1 registers its own
  overlay the way its `ExchangerHud` does). Each frame it takes `mc.hitResult`; when that is a chassis face holding a
  button module, it maps the hit with the same function and draws the button's label under the crosshair. Nothing is
  drawn when no button is hit.
- Jade, when loaded, shows the same label from `FieldframeJadePlugin.Chassis` through `BlockAccessor.getHitResult()`,
  and `ButtonHud` hides itself so only one tooltip shows.
- What each button says, two lines, with "(set)" or "(signal)" added to the first line on the active pick:
  - Stop button. The sign's name, or direction and distance ("38 blocks north-east, 6 up"); then "Stop 2 of 4, 38 blocks".
  - Straight on. "Straight on"; then "Rides to the far end of the line".
  - Previous page, Next page. "Next page"; then "Page 2 of 3".
  - Unused stop slot. "No stop".
  - Status lamp. Says "Idle", "Set by signal Mine" or "Mill is out of reach".

**Overflow (pages).** A page holds 5 stops. Previous and Next turn the page. The page number is saved on the panel
and clamped when the list gets shorter. With one page the pager buttons are inert and their lamps stay dark. A hand pick
saved on another page still rides; its stop shows when that page is turned to. Only the labels for the page on show are
sent to clients.

**Lamps.** Each button's lamp is a 2 by 1 texel strip in the middle of the top row of its 4 by 4 cap, drawn
full-bright with the Fieldframe lamp sprites.
- Stop button. Green for the hand pick, amber for the signal's pick (amber wins on the same button), dark otherwise.
- Straight on. Green while no stop is picked, dark otherwise.
- Previous and Next. Green when that page exists, dark otherwise.
- Status lamp. Amber while a signal is in charge, red when the pick is out of reach or the signal is above the stop
  count, dark otherwise. A spare panel's status lamp is amber.
- **Colour coding.** A sign line that is exactly `#RRGGBB` (the `#` is needed) colours that stop: its cap is tinted and
  its lamp, when lit, shows in that colour (Fieldframe 0.4.1 coloured lamps). Stops without one keep the cyan cap and
  the normal green and amber lamps.

**Redstone and automation.** The panel takes redstone on its own face (`Exposure.REDSTONE_IN`) and has an optional
`stop` signal binding, unbound by default, for Controller Plates and Signal Terminals. The stronger of the two counts:
strength N picks stop N on the whole list, nearest first, whatever page is on show. 0 leaves the hand pick. N above the
stop count is refused `signal_none`, naming the signal strength. While a signal is above 0 it wins for every rider, the pick's button lights amber and
the status lamp says so. Presses still save a hand pick underneath, which applies when the signal drops to 0. A lever
or comparator wired straight to the panel face makes a simple selector with no channels. The Tube Drive gets no new
binding. A chassis with no panel has no way to pick a stop.

**Several entrances on one chassis.** One panel sets the stop for every Tube Drive on its chassis. Its list joins the
stops all of them reach, each at its shortest length. A drive whose line does not reach the pick sends riders straight
on. Two entrances that need different stops take two chassis, each with a drive and a panel. A second panel on one
chassis does nothing, and its status lamp says which face's panel is in charge (the first in side order).

**No panel.** Riders go straight on at every junction and are refused `no_stop` when there is no straight way. A plain
line or a trunk with spurs needs no panel.

**Names.** A sign within one block of a stop mouth names that stop (first line that is not blank and not a colour code, front first, then back). With no sign
the stop shows direction and distance. Signs are vanilla, need no screen, can be edited any time, and show the name in
the world like a station board (CraftBook's cart stations use signs the same way). The departure line also names the
stop as each rider leaves.

**Mobs.** Mobs never press buttons. A mob rides to the signal's pick, else the panel's set stop, else straight on. A
refused mob stays outside, as today.

**Status text.** The machine screen and Jade (without looking at a button) say "To Mill (stop 2 of 4, 38 blocks)",
"Straight on", "Set by signal: Mine" or "Mill is out of reach".

### The Fieldframe change (all five editions)
Fieldframe has no way today for a module to learn which part of a face was clicked, to say what a part is called, or to
light parts of a face one by one. The change adds a small, general button-grid feature to the module API. No new
Fieldframe textures or recipes.

In `common` (compiled into every edition):
- `ButtonGrid` (columns, rows, origin, pitch, size) with the hit-to-button function, and `ButtonLabel` (key, string
  arguments).
- `ModuleDefinition` builder gets `buttons(ButtonGrid)`.
- `ModuleBehavior` gets `onButton(int button, boolean sneaking)` (not taken by default), `buttonLabels()` and
  `buttonLamps()` (none by default). Lamp values are 0 off, 1 green, 2 amber and 3 red per button.
- `ChassisCore.playerButton(face, button, sneaking)` beside `playerUse`.

In each of forge-1.20.1, neoforge-1.21.1, neoforge-26.1.2, neoforge-26.2 and neoforge-26.3 (the same five edits):
- `ChassisBlock.interact`: the button path ahead of `sideFor`.
- `ChassisBlockEntity`: `writeClient` and `readClient` carry each face's button lamps and labels, resent under the
  existing 4-tick limit. `FaceRender` gains a lamp array and a label array.
- `ChassisBakedModel`: one `markQuad` per lit lamp.
- `ButtonHud`, registered in `FfClient`.
- The Jade plugin line.

Fieldframe ships it as one version on every Minecraft version, and Transit 0.3.0 requires that version.

### Transit code
- `StopPanel` behaviour and registration, holding the grid, labels, lamps, hand pick saved as a position, page number, signal
  binding and redstone read.
- Panel and drives meet through a small table keyed by the chassis position, refreshed each tick with the same 10-tick
  stale rule as `DRIVES`; `peers()` tells each side whether the other is installed. A mouth asks its drive for the
  current pick at departure.
- `TubeRoute`: `Search` takes a rule for which ends a rider may leave a part by. Rule ANY (today's loop) serves the
  stop list and picked targets. Rule STRAIGHT serves the default: at a junction, leave only by the opposite axis end
  when the rider came in on the axis (`TubeNodeEntity.onAxis`), and not at all when it came in by a side end. Bends
  always pass. `find(..., null)` uses STRAIGHT instead of refusing every branching line. `stops()` breaks length ties
  by position so stop numbers stay the same.
- A small helper reads the sign name. Old saves have no panel and ride straight on.

### Art, recipe and text
- One face texture, `fieldframe_transit:block/module/stop_panel` (in `transit/shared/assets/fieldframe_transit/`,
  shared by the five editions), 16 by 16 from `T.plate` in `tools/gen_transit.py`: dark housing, the 3 by 3 grid of
  4 by 4 buttons with a light top-left bevel and a dark right and bottom edge, and the status cell drawn as a dim lens.
  No words on the face, since the tooltip names every button. The lamps are Fieldframe's existing sprites. Plus the item
  model the generator writes for each edition. It goes through texture review before any build.
- Recipe (proposal) `["SSS", "SMS", " C "]`, with stone buttons, `fieldframe:blank_module` and a comparator. It is added to
  `RECIPES` in the generator for all five editions, and `RecipeAudit` checks that it loads and resolves.
- Lang covers the name "Stop Panel", a `.desc` line, the status strings and the tooltip lines. The Tubes manual page
  gets a paragraph. The creative tab gets an entry.

### Tradeoffs
- The Fieldframe change touches all five editions, in the use path, client sync, lamp drawing, a HUD layer and Jade.
- The buttons are small (3 texels), so aiming takes some care. The tooltip says where the crosshair is.
- One shared pick per chassis, so the last press wins. The departure line names the stop, so nobody is surprised twice.
- Signals stop at 15, so stops past 15 are picked by hand only.
- Anyone can press a panel, as with a Hand Crank.

### Fallback (not planned)
If the Fieldframe change cannot ship with 0.3.0, the round 1 idea still works with no new module: sneak-use the entrance
mouth with an empty hand to step through its stops, and give the Tube Drive the `stop` signal binding. Same names, mobs,
route rule and stop list, no art, recipe or Fieldframe change, but nothing on the machine shows the pick.

### Considered and dropped
- **Use and sneak-use stepping on the panel.** The earlier recommendation, replaced by the decision above.
- **Junction switches, like rails.** Picking a far stop means wiring redstone to every junction on the way, switches
  catch riders in both directions, and a node needs a powered state with new art in five editions. A redstone "forced
  way" on a node can still come later without changing the panel.
- **Dial.** Stepping in a different shape, plus an animated model in five editions.
- **Small screen.** New client screen code in five editions. The panel's stop list can feed one later.
- **Paper tickets.** Each rider carries a stop, the best multiplayer fit, but a new item variant in five editions and a
  visit-first rule.
- **Steering mid-trip.** Create Hypertube 0.6.0's splitter steers with movement keys. Transit's path is planned and
  paid for at departure, so a mid-trip turn needs a new plan and a second charge.
- **Station block and through-stops.** Not in 0.3.0 (fixed default). A stop mid-line is a side branch to a mouth.

### Why a panel
- It is a physical control at the platform, where the rider stands, and the lamps show the pick on the machine.
- Players, mobs and machines all read one setting.
- Transit plans and pays for the whole path at departure, so the pick belongs at the start of the trip (Create
  schedules, Railcraft routing tables, Create 6 packages addressed to a Frogport). "Straight on" is a switch's resting
  state.

### Shared rules
- **Two riders at one junction.** Each follows its own route, fixed at departure. Riders never wait for or redirect
  each other.
- **Changes mid-trip.** A new pick or a signal change changes only later departures.
- **Stop removed before departure.** Refused `stop_gone`, naming the stop. The panel keeps the pick, so rebuilding the
  stop restores it. Mobs stay out.
- **Stop or tube removed mid-trip.** Today's guards stay. A broken tube ahead ends the trip where the rider is, and an
  exit mouth broken while the rider waits ends the trip there. Proposed: whenever a trip ends early, place the rider at
  the nearest free spot with the same search the saved-trip rescue uses (3 blocks), so nobody ends inside a block. No
  rerouting to another stop: that would need a second payment.
- **Server cost.** One search per departure, capped by max_length. A panel's stop list is cached against a counter
  bumped whenever any tube link changes (`TubePartEntity.put` and `remove`), so a press costs nothing extra and labels
  are rebuilt only on a change. Sign names are re-read every 40 ticks. The mob intake tries every 2 ticks and a refused
  mob waits 1 second before the next try. Nothing new per tick while travelling.

### Open for later
- A signal that picks a stop on another page does not turn the page. The pick's button lights when its page is shown,
  and the status lamp and Jade name the pick.
- Signals stop at 15, so stops past 15 are picked by hand only. A second binding could carry a page offset.
- One pick per chassis. Separate picks for several drives on one chassis would need one panel per drive.
- A redstone signal wired by comparator or dust into the chassis also strongly powers it, which locks the entrance
  mouth beside it. A weak signal (a redstone block, or a signal plate binding) leaves the mouth working.
- The panel on TOP and BOTTOM faces, which needs a rule for how those textures are turned.
- The button grid as a general Fieldframe feature for other modules. Nothing else uses it in 0.3.0.

### Manual page (Stop Panel, draft)
Lay a curve onto the side of a node to branch a line. With no stop set, riders go straight on at every branch. A Stop
Panel on the chassis of a Tube Drive has a button for each stop the line reaches, nearest first. Look at a button to see
where it goes, then press it. Riders then travel the shortest path to that stop. The Straight on button clears the pick.
With more than five stops, the Next and Previous buttons turn the page. A sign beside a mouth names its stop. A
redstone signal on the panel picks a stop by number, nearest first, and beats the buttons.

### Extra tests for the Stop Panel
- Button mapping (unit). All 9 buttons are hit at their centres on each of the four faces; the gap and the margin hit
  none; the corners of a button hit that button.
- Straight on. Entrance on a trunk with two spurs and no panel rides to the far end of the trunk.
- No straight way. Entrance on a spur, no panel, refused `no_stop`.
- Step order. Three stops, two at equal length; repeated stop lists give the same order.
- Button press. Pressing stop button 1 then riding goes to stop 1; pressing stop button 2 goes to stop 2; Straight on
  returns to the default.
- Edge button. A button on the outer ring next to a covered neighbour presses the button and does not reach the
  neighbour's module.
- Gap click. A click between buttons opens the machine screen and changes nothing.
- Pages. 7 stops show 5 on page 1 and 2 on page 2; Next and Previous turn the page; with one page the pager buttons do
  nothing; the page clamps when stops are removed.
- Signal pick. Redstone 2 on the panel face rides to stop 2 over a hand pick of stop 1 and lights stop 2's button amber;
  signal 9 with three stops is refused `signal_none` and the status lamp turns red.
- Pick survives. Add a nearer stop, the panel still rides to the same mouth.
- Labels. A sign beside the stop names its button; with the sign broken, the label shows direction and distance, within
  one sync.
- Two drives, one panel. The drive whose line reaches the pick goes there, the other goes straight on.
- Second panel. A second panel on the chassis changes nothing and its status lamp says which panel is in charge.
- Panel removed. Riders go straight on.
- Mob retry. A refused mob in front of the entrance runs the search at most once a second.

## Tests (planned GameTests)
- Branching route. One entrance, a junction and two stops, each reached by its own path.
- Choosing a stop. The picked stop decides the exit, and the trip's length matches that branch.
- Missing branch. Break one branch. Picking that stop is refused with `stop_gone` and the other still works.
- Blocked branch exit. With the picked stop's exit blocked, the trip is refused with `exit_blocked`.
- Loop in the network. The search ends and finds the shorter path.
- Old plain line. No stop is picked, one mouth is reachable and the trip works as in 0.2.x.

## As built (Transit 0.3.0)
- `StopPanel` (module) and `Stops` (stop list, sign names and colours) in each edition. The first panel in side order
  is in charge; a spare names the face in charge.
- The stop list is re-offered by each entrance every 40 ticks and at once when the panel has none from it. The tube
  link change counter is not used.
- A pick that this entrance's line does not reach, while another entrance on the chassis does, sends riders straight
  on. A pick that no entrance reaches any more goes to the route search and is refused `stop_gone`.
- Refusals: `no_stop`, `stop_gone` (naming the stop), `signal_none` (naming the signal).
- Not built yet: the mob retry delay, and GameTests for panel removed, a loop in the network and two drives on one
  chassis (unit tests cover the merged list).
