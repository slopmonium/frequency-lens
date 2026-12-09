# Frequency Lens

A small add-on for [Functional Storage](https://modrinth.com/mod/functional-storage) on **Minecraft Forge 1.20.1**.
With the [StarT fork of GregTech CEu Modern](https://github.com/StarT-Dev-Team/GTM-StarT-Fork) installed, it
also works with GregTech's **Ender Item Link** and **Ender Fluid Link** covers.

![Ender Drawers on the lens's linked frequency outlined in purple, and storage holding the searched item in gold](docs/screenshots/ground-linked-and-search.jpg)

*Purple: the Ender Drawers on the lens's linked frequency, including ones behind blocks. Gold: everything
holding the item the lens is searching for (diamonds). The drawers on either side share a different
frequency that holds diamonds, and the thin gold plates are GregTech Ender Item Links holding them too.*

## Features

### Linked frequency
* **Right-click an Ender Drawer** with the lens to link the lens to that drawer's frequency.
  With GregTech, **right-click a machine or pipe face that has an Ender Item or Ender Fluid Link cover**
  to link to that cover's channel (its colour, plus its owner for private links). If you click a face
  with no link, the lens uses the block's only link; with several links, click the one you want.
* **While you hold a linked lens** in either hand (main hand or offhand), every storage on that
  frequency within render distance gets a **purple outline**. Drawers are outlined as whole blocks;
  covers are outlined as a thin plate on the face they sit on. The outlines draw over the level
  geometry, so drawers behind walls, inside buildings or underground are visible. The highlight
  refreshes every 2 seconds and disappears as soon as you put the lens away.
* **Sneak + right-click the air** to unlink the lens.

![Overview from above: purple and gold outlines show through trees, terrain and a stone hut](docs/screenshots/overview-through-terrain.jpg)

*From above, the outlines show through trees, terrain and walls, including drawers buried underground.*

![A lens linked to a GregTech Ender Item Link: the covers on that channel are outlined as purple plates](docs/screenshots/gregtech-ender-links.jpg)

*Linked to a GregTech Ender Item Link: each cover on that channel is outlined as a plate on the face it
sits on.*

### Item and fluid search
* **Right-click the air** to open the lens menu. It has one *phantom* filter slot.
  * **Items:** click the slot while holding an item, shift-click an item in your inventory, press a
    hotbar number key over the slot, or drag an item onto it from **EMI**.
  * **Fluids:** right-click the slot while holding a filled bucket, tank or cell, or drag a fluid onto
    it from **EMI**. The slot shows the fluid.
  * The slot takes a copy of the type only; your item stays where it is.
  * Click the slot with an empty hand (or shift-click it) to clear it.
* **Search in:** the toggles at the bottom of the panel choose which kinds of ender storage are searched:
  Ender Drawers, and with GregTech also Ender Item Links and Ender Fluid Links. A crossed-out toggle is
  skipped. The choice is saved on the lens, and its tooltip lists any skipped kinds. Only kinds from
  installed mods are shown, and a kind is only searched for what it can hold: items for drawers and
  item links, fluids for fluid links.
* When a filter is set, the lens searches the nearby ender storage (within the server's view distance).
  While you hold that lens in either hand, every storage whose shared contents hold the item or fluid
  gets a **gold outline**. The menu and the action bar show how many places and frequencies were found.
* Like the purple outlines, gold outlines are only drawn while you hold the lens, and they refresh
  every 2 seconds while you do.

<p>
  <img src="docs/screenshots/menu-item-search.png" alt="Lens menu searching for diamonds: 9 places, 3 frequencies" width="380">
  <img src="docs/screenshots/menu-fluid-search.png" alt="Lens menu searching for lava: 2 places, 1 frequency" width="380">
</p>

*The lens menu searching for an item (diamonds) and for a fluid (lava, set by right-clicking with a
lava bucket).*

<img src="docs/screenshots/menu-search-in-toggles.png" alt="Search in toggles with Ender Item Links crossed out and its tooltip" width="570">

*The **Search in** toggles with Ender Item Links skipped: the diamond search drops from 9 places to the
6 drawers.*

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
  `gt_fluid:<owner>:<colour>` for a GregTech link. Lenses linked by older versions keep working.
* **Storage kinds (`scan/SourceType`, `scan/SourceProvider`).** Each mod's ender storage is a
  `SourceProvider` that reports what a block entity holds: kind, frequency, position, cover face, and a
  "does it contain this?" test. The GregTech provider (`compat/gtceu`) is created only when GregTech is
  loaded. It reads covers through GregTech's coverable capability and the shared entry from GregTech's
  `VirtualEnderRegistry`. Covers keep that entry in a protected method, so it is read by reflection.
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
  locked while the menu is open. A fluid filter and the selected kinds reach the client through
  vanilla `DataSlot`s, and the kind toggles are vanilla menu-button clicks (`clickMenuButton`).
* **EMI (`compat/emi`).** An `@EmiEntrypoint` plugin registers an `EmiDragDropHandler.SlotBased` for
  the phantom slot. A dropped item or fluid is sent to the server in `SetFilterPacket`. The server accepts it
  only for the lens menu the player actually has open. EMI is never required: the plugin is only
  loaded by EMI itself.
* **Rendering (`client/HighlightRenderer`).** Outlines are drawn in `RenderLevelStageEvent` with custom
  render types that turn depth testing off, so they show through the world. Each colour is drawn only
  while a lens held in either hand matches it (`HighlightRenderer#visibleTargets`). A search result is
  tagged with its filter and selected kinds, so changing either hides the old result at once.
* **Menu texture.** The top panel is `assets/frequencylens/textures/gui/frequency_lens.png`, generated
  by `tools/gen_gui_texture.py`. The player-inventory section below it is drawn at runtime from
  Minecraft's own `generic_54.png`, so it always matches vanilla and any resource pack.

## Building

Requires JDK 17+.

```
./gradlew build
```

The mod jar is written to `build/libs/frequencylens-<version>.jar`. `./gradlew runClient` starts a
development client with Functional Storage, Titanium, EMI and GregTech (StarT fork).

GregTech is a **development-only** dependency. It is compiled against and loaded in dev runs, but it is
optional in `mods.toml` and never bundled. The build pulls a pinned build (`gtceu_start_version` in
`gradle.properties`) from the StarT maven, `https://repo.expandium.net/snapshots`. It compiles against
the LDLib, Registrate and Configuration jars that ship inside GregTech's jar (task
`extractGtceuLibraries`). The pinned version is a snapshot. If the StarT maven drops it, set
`gtceu_start_version` to a newer one listed in that repository's `maven-metadata.xml`.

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
frequencies and GregTech hulls carrying Ender Item/Fluid Link covers. It then drives the real client to
link the lens, open the menu, set the phantom slot and take screenshots. It also logs PASS/FAIL
checks: offhand and put-away visibility, clearing, shift-click, the locked slot, real EMI drag and drop
of an item and of a fluid, the storage-kind toggles, a bucket-set fluid search, and linking to a
GregTech cover. It is never included in the release jar. The screenshots in this README come from
it (cropped, in `docs/screenshots`).

```
xvfb-run -s "-screen 0 1600x900x24 +extension GLX" ./gradlew runScreenshots
```

## License

MIT
