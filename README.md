# Frequency Lens

A small add-on for [Functional Storage](https://modrinth.com/mod/functional-storage) on **Minecraft Forge 1.20.1**.

## Features

### Linked frequency
* **Right-click an Ender Drawer** with the lens to link the lens to that drawer's frequency.
* **While you hold a linked lens** in either hand (main hand or offhand), every Ender Drawer on that
  frequency within render distance gets a **purple outline**. The outlines draw over the level
  geometry, so drawers behind walls, inside buildings or underground are visible. The highlight
  refreshes every 2 seconds and disappears as soon as you put the lens away.
* **Sneak + right-click the air** to unlink the lens.

### Item search
* **Right-click the air** to open the lens menu. It has one *phantom* filter slot.
  * Click the slot while holding an item, shift-click an item in your inventory, press a hotbar
    number key over the slot, or drag an item onto it from **EMI**. The slot takes a copy of the item
    type; your item stays where it is.
  * Click the slot with an empty hand (or shift-click it) to clear it.
* When an item is set, the lens searches the nearby Ender Drawers (within the server's view distance).
  While you hold that lens in either hand, every drawer whose frequency contains the item gets a
  **gold outline**. The menu and the action bar show how many drawers and frequencies were found.
* Like the purple outlines, gold outlines are only drawn while you hold the lens, and they refresh
  every 2 seconds while you do.

## Recipe (shaped)

```
 . G .
 G E G      G = any glass pane (forge:glass_panes)
 S . .      E = Eye of Ender     S = stick (forge:rods/wooden)
```

## Requirements

| Dependency          | Version              |
|---------------------|----------------------|
| Minecraft           | 1.20.1               |
| Forge               | 47.x (tested on 47.4.29) |
| Functional Storage  | 1.20.1-1.2.x         |
| Titanium            | (required by Functional Storage) |
| EMI                 | optional, 1.1+ (adds drag and drop into the filter slot) |

The mod must be installed on both the client and the server.

## Configuration

`config/frequencylens-common.toml`
* `scanning.chunksPerTick` (default `32`): how many loaded chunks one scan looks at per server tick.
* `scanning.refreshTicks` (default `40`): how often a held lens rescans its highlights.

`config/frequencylens-client.toml`
* `highlight.fillBoxes` (default `true`): draw a translucent fill as well as the outline.

## How it works

* **State on the item.** The linked frequency and the filter item are stored in the lens's NBT
  (`LensData`). The filter stores only the item type (no count, no NBT).
* **Scanning (`scan/ScanJob`, `scan/ScanManager`).** A scan is a job that goes through the loaded
  chunks around the player a slice at a time, `chunksPerTick` chunks per server tick. A search
  therefore never stalls the server, and block entities are only read on the server thread, where it
  is safe to read them. Chunks are never loaded or generated. Item searches cache the
  "does this frequency contain the item?" result per frequency, so each shared inventory is checked
  once per search. Scans only run while a lens is held in either hand.
* **Phantom slot (`menu/LensMenu`, `menu/GhostSlot`).** This is the usual filter-slot pattern.
  `AbstractContainerMenu#clicked` is intercepted for the slot and stores a 1-count copy of the cursor
  item; `quickMoveStack` copies instead of moving. `canDragTo` and `canTakeItemForPickAll` keep
  drag-splitting and double-click collection away from the slot. The lens's own inventory slot is
  locked while the menu is open.
* **EMI (`compat/emi`).** An `@EmiEntrypoint` plugin registers an `EmiDragDropHandler.SlotBased` for
  the phantom slot. A dropped stack is sent to the server in `SetFilterPacket`. The server accepts it
  only for the lens menu the player actually has open. EMI is never required: the plugin is only
  loaded by EMI itself.
* **Rendering (`client/HighlightRenderer`).** Outlines are drawn in `RenderLevelStageEvent` with custom
  render types that turn depth testing off, so they show through the world. Each colour is drawn only
  while a lens held in either hand matches it (`HighlightRenderer#visiblePositions`).
* **Menu texture.** The top panel is `assets/frequencylens/textures/gui/frequency_lens.png`, generated
  by `tools/gen_gui_texture.py`. The player-inventory section below it is drawn at runtime from
  Minecraft's own `generic_54.png`, so it always matches vanilla and any resource pack.

## Building

Requires JDK 17+.

```
./gradlew build
```

The mod jar is written to `build/libs/frequencylens-1.0.0.jar`. `./gradlew runClient` starts a
development client with Functional Storage and Titanium.

### Continuous builds and releases

`.github/workflows/build.yml` builds the jar on every push to `main`, on pull requests, and on manual
runs, and uploads it as a workflow artifact.

To publish a release, push a version tag:

```
git tag v1.0.0
git push origin v1.0.0
```

The workflow builds with the tag's version (`v1.2.3` builds `frequencylens-1.2.3.jar`, overriding
`mod_version` in `gradle.properties`) and creates a GitHub Release with the jar attached and
generated release notes.

### Screenshot harness (development only)

`src/screenshots` holds a separate dev-only mod. It builds a demo world with Ender Drawers on several
frequencies, then drives the real client to link the lens, open the menu, set the phantom slot and
take screenshots. It also logs PASS/FAIL checks: offhand and put-away visibility, clearing,
shift-click, the locked slot, and a real EMI drag and drop. It is never included in the release jar.

```
xvfb-run -s "-screen 0 1600x900x24 +extension GLX" ./gradlew runScreenshots
```

## License

MIT
