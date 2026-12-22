# Frequency Lens

A small add-on for [Functional Storage](https://modrinth.com/mod/functional-storage) on **Minecraft Forge 1.20.1**.
With the [StarT fork of GregTech CEu Modern](https://github.com/StarT-Dev-Team/GTM-StarT-Fork) installed, it
also works with GregTech's **Ender Item Link** and **Ender Fluid Link** covers. With
[Applied Energistics 2](https://modrinth.com/mod/ae2) installed, the lens can also link to a **P2P
tunnel** and show every tunnel on its frequency.

![Ender Drawers on the lens's linked frequency outlined in purple, and storage holding the searched item outlined in one colour per frequency](docs/screenshots/ground-linked-and-search.jpg)

*Purple: the Ender Drawers on the lens's linked frequency, including ones behind blocks. The other
colours show everything holding the item the lens is searching for (diamonds), one colour per
frequency. The cyan drawers on either side share one frequency, the blue ones another, and the red
plates are GregTech Ender Item Links on a third.*

## Features

### Linked frequency
* **Right-click an Ender Drawer** with the lens to link the lens to that drawer's frequency.
  With GregTech, **right-click an Ender Item or Ender Fluid Link cover** to link to its channel (its
  colour, plus its owner for private links). Linking works like a wrench: see the face grid below.
  With Applied Energistics 2, **right-click a P2P tunnel** to link to its frequency. The lens takes
  the exact tunnel under the cursor, so on a cable bus with several tunnels you get the one you
  clicked. Clicks on cables and other AE2 parts work as usual. A tunnel with no frequency yet (none
  set with a Memory Card) says so and leaves the lens alone.
* **While you hold a linked lens** in either hand (main hand or offhand), every storage on that
  frequency within render distance gets a **purple outline**. Drawers are outlined as whole blocks;
  covers are outlined as a thin plate on the face they sit on. The outlines draw over the level
  geometry, so drawers behind walls, inside buildings or underground are visible. The highlight
  refreshes every 2 seconds and disappears as soon as you put the lens away.
* **Sneak + right-click the air** to unlink the lens.

![Overview from above: purple outlines and per-frequency search outlines show through trees, terrain and a stone hut](docs/screenshots/overview-through-terrain.jpg)

*From above, the outlines show through trees, terrain and walls, including drawers buried underground.*

![A lens linked to a GregTech Ender Item Link: the covers on that channel are outlined as purple plates](docs/screenshots/gregtech-ender-links.jpg)

*Linked to a GregTech Ender Item Link: each cover on that channel is outlined as a plate on the face it
sits on.*

![A lens linked to an AE2 P2P tunnel: every tunnel on that frequency is outlined as a purple plate, including buried ones](docs/screenshots/ae2-p2p-tunnels.jpg)

*Linked to an AE2 P2P tunnel on frequency 1A2B. Left: the clicked tunnel is outlined, but the tunnel
on top of the same cable bus is on another frequency, so it isn't. Right: from above, the two other
tunnels on 1A2B show through the ground.*

* **P2P tunnels** are only for the linked frequency. They hold nothing, so item and fluid searches
  never look in them and they don't appear in the lens settings. Every tunnel on the frequency is
  highlighted: the input and all outputs, of any tunnel type. AE2 frequencies belong to one ME
  network, so tunnels on a separate network that happen to use the same four-digit frequency are
  highlighted too.

### GregTech face grid
Holding the lens in your main hand while you look at any GregTech machine, pipe or cable shows
GregTech's tool grid on the face you're looking at, as a wrench does. The grid picks a face the same
way: the **centre** is the face you're looking at, each **edge** is the neighbouring face on that side,
and the **corners** are the back face. So you can link to a cover on a face you can't see.

* Each cell whose face has an Ender Item Link shows a **crate** icon, and each cell for an Ender
  Fluid Link shows a **droplet**. Icons are tinted with the link's channel colour. The cell under
  your crosshair is bright, the others dim.
* **Right-click a cell** to link the lens to the link on that cell's face.
* Right-clicking a cell whose face has no Ender Item or Fluid Link does nothing but say so in the action bar.
  It doesn't open the machine either.

Ender Drawers don't use the grid. They have one frequency per block, so any face links.

![The face grid on a GregTech super tank. Left: the crosshair is on the centre cell, so the fluid-link droplet is bright. Right: the crosshair is on the top edge cell, so the crate for the item link on top is bright](docs/screenshots/gregtech-face-grid.jpg)

*Left: aiming at the centre picks the Ender Fluid Link on this face. Right: aiming at the top edge picks
the Ender Item Link on top of the tank.*

### Item and fluid search
* **Right-click the air** to open the lens menu. It has one *phantom* filter slot.
  * **Items:** click the slot while holding an item, shift-click an item in your inventory, press a
    hotbar number key over the slot, or drag an item onto it from **EMI**.
  * **Fluids:** right-click the slot while holding a filled bucket, tank or cell, or drag a fluid onto
    it from **EMI**. The slot shows the fluid.
  * The slot takes a copy of the type only; your item stays where it is.
  * Click the slot with an empty hand (or shift-click it) to clear it.
* The bottom of the panel says which kinds of storage are searched ("Searching all kinds", or
  "Searching 2 of 4 kinds"). Hover it for the list. The **gear button** opens the lens settings.
* When a filter is set, the lens searches the nearby storage (within the server's view distance).
  While you hold that lens in either hand, every storage that holds the item or fluid gets an
  outline. The menu and the action bar show how many places and frequencies were found.
* **Normal drawers** are searched too, for items: Functional Storage's standard, compacting and simple
  compacting drawers, framed or not. They have no frequency, so they all share **one colour** and one
  "Drawers (no frequency)" line in the colour key, and they don't count towards the frequencies found.
  Storage controllers aren't searched themselves, since their drawers are found one by one. Switch
  Drawers off in the lens settings to search only ender storage.

  <img src="docs/screenshots/menu-drawers-legend.png" alt="Colour key for a redstone search: Drawers (no frequency) 2 places, and one Ender Drawer frequency with 1 place" width="570">

  *A redstone search: two normal drawers share the pink "Drawers" line, and the ender drawer's
  frequency has its own colour. The result counts 3 places on 1 frequency.*

* A drawer **locked** to the searched item counts too, even when it holds none of it, since
  it is still a place for that item. An unlocked drawer forgets its item once empty, so it does not.
* **Each frequency in the result gets its own colour**, so you can tell which matches share contents.
  Colours come from a palette of bright, well-separated hues: gold, cyan, red, lime, blue, orange,
  pink, mint and white. Purple is never used, since it means the linked frequency. A frequency keeps
  the same colour from one search to the next where it can. Two frequencies in one result never share
  a colour while the palette lasts; past nine frequencies, extra hues are added.
* **Hover the "places, frequencies" line** in the menu for the colour key. It lists each frequency in
  its colour, with how many places are on it.
* Like the purple outlines, search outlines are only drawn while you hold the lens, and they refresh
  every 2 seconds while you do.

<p>
  <img src="docs/screenshots/menu-item-search.png" alt="Lens menu searching for diamonds: 9 places, 3 frequencies" width="380">
  <img src="docs/screenshots/menu-fluid-search.png" alt="Lens menu searching for lava: 2 places, 1 frequency" width="380">
</p>

*The lens menu searching for an item (diamonds) and for a fluid (lava, set by right-clicking with a
lava bucket).*

<img src="docs/screenshots/menu-frequency-legend.png" alt="Hovering the result line shows the colour key: each frequency in its outline colour with its number of places" width="570">

*Hovering the result line shows the colour key for the diamond search.*

### Lens settings
The gear button in the lens menu opens **Lens Settings**, drawn over the menu. The back arrow, Escape
or the inventory key returns to the menu. Settings are saved on the lens, so each lens keeps its own.
Hover a setting's name for what it does.

* **Search in:** which kinds of storage searches look in: Ender Drawers, normal Drawers, and with
  GregTech also Ender Item Links and Ender Fluid Links. A crossed-out toggle is skipped, and the lens tooltip lists
  skipped kinds. Only kinds from installed mods are shown, and a kind is only searched for what it can
  hold: items for drawers and item links, fluids for fluid links.

<img src="docs/screenshots/settings-search-in.png" alt="Lens Settings with the Search in toggles, Ender Item Links crossed out, and its tooltip" width="570">

*Search in with Ender Item Links skipped: the diamond search drops from 9 places to 6.*

* **Tracer lines** (off by default): while you hold the lens, a line runs from your feet to every
  highlighted storage, in that storage's highlight colour: purple for your linked frequency, and each
  search frequency's own colour. Like the highlights, the lines show through blocks.

<img src="docs/screenshots/tracers.png" alt="Tracer lines from the player's feet to every highlighted drawer, coloured like the highlights" width="570">

*Tracer lines, seen from behind the player.*

* **Activity arrows** (off by default): an arrow appears in the middle of each highlighted storage that
  items or fluids are moving through, in its highlight colour. **↑** means things are going in, **↓** coming out,
  and **↕** both. An arrow stays for 3 seconds after the last move. It works per block, even for Ender
  Drawers that share one inventory: the arrow goes on the drawer the items actually went through,
  whether a pipe or hopper used it, a player clicked it, its own upgrades moved them, or a **storage
  controller** linked to it did. For GregTech Ender Item and Fluid Links, the arrow shows which way the
  cover itself is moving things between its machine and the channel.

<img src="docs/screenshots/activity.png" alt="Activity arrows inside highlighted drawers and GregTech tanks: up where things go in, down where they come out, both ways on a drawer with both" width="570">

*Activity arrows during a copper search. Hoppers fill and empty the drawers (orange), one feeds an
Ender Drawer (green), and one feeds a storage controller linked to an Ender Drawer (cyan). The second
drawer on each Ender frequency gets no arrow. In front, in purple, are the lens's linked channel's
GregTech tanks: one Ender Fluid Link pushes water into the channel, the other pulls it out.*

<img src="docs/screenshots/tooltip.png" alt="Lens tooltip showing the linked frequency and the search filter" width="570">

## Recipe (shaped)

```
 . G .
 G E G      G = any glass pane (forge:glass_panes)
 S . .      E = Eye of Ender     S = stick (forge:rods/wooden)
```

<img src="docs/screenshots/recipe.png" alt="The Frequency Lens recipe in a crafting table" width="373">

## Requirements

| Dependency          | Version              |
|---------------------|----------------------|
| Minecraft           | 1.20.1               |
| Forge               | 47.x (tested on 47.4.29) |
| Functional Storage  | 1.20.1-1.2.x         |
| Titanium            | (required by Functional Storage) |
| EMI                 | optional, 1.1+ (adds drag and drop of items and fluids into the filter slot) |
| GregTech CEu Modern, StarT fork | optional, 1.7+ (adds Ender Item/Fluid Link covers) |
| Applied Energistics 2 | optional, 15.x (adds P2P tunnel frequencies); the StarT fork of AE2 works too |

The mod must be installed on both the client and the server.

## Configuration

`config/frequencylens-common.toml`
* `scanning.chunksPerTick` (default `32`): how many loaded chunks one scan looks at per server tick.
* `scanning.refreshTicks` (default `40`): how often a held lens rescans its highlights.

`config/frequencylens-client.toml`
* `highlight.fillBoxes` (default `true`): draw a translucent fill as well as the outline.

## How it works

* **State on the item.** The linked frequency, the filter and the skipped storage kinds are stored in the
  lens's NBT (`LensData`). The filter stores only the item or fluid type (no count, no NBT). Frequencies
  are typed keys (`scan/Frequencies`): `fs:<uuid>` for a drawer, `gt_item:<owner>:<colour>` or
  `gt_fluid:<owner>:<colour>` for a GregTech link, `ae2_p2p:<hex>` for a P2P tunnel (the four hex
  digits AE2 shows). Lenses linked by older versions keep working.
* **Storage kinds (`scan/SourceType`, `scan/SourceProvider`).** Each mod's ender storage is a
  `SourceProvider` that reports what a block entity holds: kind, frequency, position, cover face, and a
  "does it contain this?" test. The GregTech provider (`compat/gtceu`) is created only when GregTech is
  loaded. It reads covers through GregTech's coverable capability and the shared entry from GregTech's
  `VirtualEnderRegistry`. Covers keep that entry in a protected method, so it is read by reflection.
  The AE2 provider (`compat/ae2`) is likewise created only when AE2 is loaded. It reads each face of a
  part host (`IPartHost#getPart`) for P2P tunnels, and picks the clicked tunnel with AE2's own part
  selection (`IPartHost#selectPartWorld`). A kind that holds neither items nor fluids (P2P tunnels) is
  left out of searches and the "Search in" setting (`SourceType#searchable`).
* **Face grid (`compat/gtceu/client/LensGridRenderer`).** Registered only when GregTech is loaded, on
  `RenderHighlightEvent.Block`. GregTech draws its own grid only for its tools, so the lens draws a copy
  in the same style. To place each icon, it asks GregTech's `ICoverable.traceCoverSide` which face that
  cell picks. A click goes through the same call on the server, so the icons always match what a click
  links. The channel colour is the cover's client-synced `colorStr`.
* **Scanning (`scan/ScanJob`, `scan/ScanManager`).** A scan is a job that goes through the loaded
  chunks around the player a slice at a time, `chunksPerTick` chunks per server tick. A search
  therefore never stalls the server, and block entities are only read on the server thread, where it
  is safe to read them. Chunks are never loaded or generated. Searches cache the
  "does this frequency contain it?" result per frequency, so each shared inventory or tank is checked
  once per search. Scans only run while a lens is held in either hand.
* **Phantom slot (`menu/LensMenu`, `menu/GhostSlot`).** This is the usual filter-slot pattern.
  `AbstractContainerMenu#clicked` is intercepted for the slot and stores a 1-count copy of the cursor
  item (or, on right-click, the fluid in it); `quickMoveStack` copies instead of moving. `canDragTo` and `canTakeItemForPickAll` keep
  drag-splitting and double-click collection away from the slot. The lens's own inventory slot is
  locked while the menu is open. A fluid filter and every setting's value reach the client through
  vanilla `DataSlot`s.
* **Settings (`settings/`, `client/settings/`).** Each option is a `LensSetting`: a small int read
  from and written to the lens NBT, listed in `LensSettings.ALL`. The lens menu keeps a synced copy of
  each one, and `LensSettingsScreen` is a plain screen drawn over that menu, which stays open on the
  server. A row (`SettingRow`) draws a setting and turns clicks into a new value. The screen shows
  that value at once and sends it in `ChangeSettingPacket`; the server sanitizes it and stores it on
  the lens. The panel grows with its rows and scrolls when they don't fit. **To add an option:** for
  a yes/no option, create a `BooleanSetting` (it gets an on/off switch row automatically); otherwise
  implement `LensSetting` and add a `SettingRow` for it in `SettingRows`. Either way, add it to
  `LensSettings.ALL` and add its `gui.frequencylens.setting.<id>` and `.description` lang keys.
  Tracer lines are drawn by `HighlightRenderer` from the setting on the held lens.
* **Activity arrows (`activity/ActivityTracker`, `mixin/`).** Only the storages a player's lens is
  highlighting, with the setting on, are watched. A few small mixins report each real (not simulated)
  move: on Functional Storage's drawer inventories (`BigInventoryHandler`,
  `CompactingInventoryHandler`), and on GregTech's Ender Link covers' `transfer()` (the channel's total
  before and after). A normal drawer has its own inventory, so a move belongs to it. Ender Drawers on a
  frequency share one inventory, so a move is pinned to the drawer it went through. Pipes get each
  Ender Drawer's own view of the shared inventory from its capability (`EnderDrawerActivityHandler`),
  and a storage controller's list of linked drawers holds the same views (`ConnectedDrawers#rebuild`).
  An Ender Drawer's click and tick handlers mark that drawer too. Normal drawers' ticks aren't hooked,
  and while no lens is watching, the remaining hooks stop after one quick check. Every 10 ticks, each
  player is sent the watched storages with a move in the last 3 seconds (`ActivityPacket`). All hooks
  target mod methods, so nothing needs remapping. Every injection is optional, so a Functional Storage
  or GregTech update that moves a hooked method only stops the arrows for it. The GregTech hooks only
  apply when GregTech is installed.
* **EMI (`compat/emi`).** An `@EmiEntrypoint` plugin registers an `EmiDragDropHandler.SlotBased` for
  the phantom slot. A dropped item or fluid is sent to the server in `SetFilterPacket`. The server accepts it
  only for the lens menu the player actually has open. EMI is never required: the plugin is only
  loaded by EMI itself.
* **Rendering (`client/HighlightRenderer`).** Outlines are drawn in `RenderLevelStageEvent` with custom
  render types that turn depth testing off, so they show through the world. Each colour is drawn only
  while a lens held in either hand matches it (`HighlightRenderer#visibleTargets`). A search result is
  tagged with its filter and selected kinds, so changing either hides the old result at once.
  Each search target carries the index of its frequency in the result's frequency list. The client
  picks the colours (`client/FrequencyColors`): each key hashes to a preferred palette slot, and
  collisions are resolved in key order, so the colours don't depend on scan order.
* **Menu texture.** The top panel is `assets/frequencylens/textures/gui/frequency_lens.png`, generated
  by `tools/gen_gui_texture.py`. The player-inventory section below it is drawn at runtime from
  Minecraft's own `generic_54.png`, so it always matches vanilla and any resource pack.

## Building

Requires JDK 17+.

```
./gradlew build
```

The mod jar is written to `build/libs/frequencylens-<version>.jar`. `./gradlew runClient` starts a
development client with Functional Storage, Titanium, EMI, GregTech (StarT fork) and Applied
Energistics 2 (StarT fork, with GuideME, which AE2 requires).

GregTech is a **development-only** dependency. It is compiled against and loaded in dev runs, but it is
optional in `mods.toml` and never bundled. The build pulls a pinned build (`gtceu_start_version` in
`gradle.properties`) from the StarT maven, `https://repo.expandium.net/snapshots`. It compiles against
the LDLib, Registrate and Configuration jars that ship inside GregTech's jar (task
`extractGtceuLibraries`). The pinned version is a snapshot. If the StarT maven drops it, set
`gtceu_start_version` to a newer one listed in that repository's `maven-metadata.xml`.

AE2 is a development-only dependency in the same way (`ae2_version`). The build uses the StarT fork of
AE2 from the same maven, because the StarT GregTech build calls AE2 API that official AE2 doesn't have.
The lens itself only uses AE2's part API, which official AE2 15.x has as well.

### Continuous builds and releases

`.github/workflows/build.yml` builds the jar on every push to `main`, on pull requests, and on manual
runs, and uploads it as a workflow artifact.

To publish a release, push a version tag:

```
git tag v1.1.0
git push origin v1.1.0
```

The workflow builds with the tag's version (`v1.2.3` builds `frequencylens-1.2.3.jar`, overriding
`mod_version` in `gradle.properties`) and creates a GitHub Release with the jar attached and
generated release notes.

### Screenshot harness (development only)

`src/screenshots` holds a separate dev-only mod. It builds a demo world with Ender Drawers on several
frequencies, GregTech hulls carrying Ender Item/Fluid Link covers, and AE2 P2P tunnels. It then drives
the real client to link the lens, open the menu, set the phantom slot and take screenshots. It also logs
PASS/FAIL checks: offhand and put-away visibility, clearing, shift-click, the locked slot, real EMI drag
and drop of an item and of a fluid, the settings screen (gear, back button, inventory key, Escape) and
its storage-kind toggles, per-frequency search colours and the colour key, a bucket-set fluid search,
linking to a GregTech cover, and the face grid (the centre and an edge cell link to the right covers; a
cell with no link leaves the lens alone and doesn't open the machine). It also checks AE2 P2P tunnels:
clicking each of two tunnels on one cable bus links that tunnel's own frequency, every tunnel on the
frequency is highlighted (buried ones too), and a tunnel without a frequency leaves the lens alone.
Activity arrows are checked with hoppers filling and emptying drawers (in, out, both, idle), two
Ender Drawers on one frequency (only the fed one gets an arrow), a storage controller linked to one of
two Ender Drawers on a frequency, and two GregTech tanks moving water through an Ender Fluid Link
channel. It is never included in the release jar. The screenshots in this README come from it (cropped, in
`docs/screenshots`).

```
xvfb-run -s "-screen 0 1600x900x24 +extension GLX" ./gradlew runScreenshots
```

## License

MIT
