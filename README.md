# Frequency Lens

A small add-on for [Functional Storage](https://modrinth.com/mod/functional-storage) on **Minecraft Forge 1.20.1**.

## Features

### Linked frequency
* **Right-click an Ender Drawer** with the lens to link the lens to that drawer's frequency.
* **While you hold a linked lens** (either hand), every Ender Drawer on that frequency within render
  distance gets a **purple outline**. The outlines draw over the level geometry, so drawers behind walls,
  inside buildings or underground are visible. The highlight refreshes every 2 seconds and disappears as
  soon as you put the lens away.
* **Sneak + right-click the air** to unlink the lens.

### Item search
* **Right-click the air** to open the lens menu. It has one *phantom* filter slot.
  * Click the slot while holding an item, shift-click an item in your inventory, or press a hotbar
    number key over the slot. The slot takes a copy of the item type; your item stays where it is.
  * Click the slot with an empty hand (or shift-click it) to clear it.
* When an item is set, the lens searches the nearby Ender Drawers (within the server's view distance).
  Every drawer whose frequency contains that item gets a **gold outline**. The menu and the action bar
  show how many drawers and frequencies were found.
* Gold outlines stay visible whether or not you hold the lens, until you clear the filter. The search
  runs again when you log in or change dimension, if a lens in your inventory still has a filter.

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

The mod must be installed on both the client and the server.

## Configuration

`config/frequencylens-common.toml`
* `scanning.chunksPerTick` (default `32`): how many loaded chunks one scan looks at per server tick.
* `scanning.frequencyRefreshTicks` (default `40`): how often a held, linked lens refreshes its highlight.

`config/frequencylens-client.toml`
* `highlight.fillBoxes` (default `true`): draw a translucent fill as well as the outline.

## How it works

* **State on the item.** The linked frequency and the filter item are stored in the lens's NBT
  (`LensData`).
* **Scanning (`scan/ScanJob`, `scan/ScanManager`).** A scan is a job that goes through the loaded
  chunks around the player a slice at a time, `chunksPerTick` chunks per server tick. A search
  therefore never stalls the server, and block entities are only read on the server thread, where it
  is safe to read them. Chunks are never loaded or generated. Item searches cache the
  "does this frequency contain the item?" result per frequency, so each shared inventory is checked
  once per search.
* **Phantom slot (`menu/LensMenu`, `menu/GhostSlot`).** This is the usual filter-slot pattern.
  `AbstractContainerMenu#clicked` is intercepted for the slot and stores a 1-count copy of the cursor
  item; `quickMoveStack` copies instead of moving. `canDragTo` and `canTakeItemForPickAll` keep
  drag-splitting and double-click collection away from the slot. The lens's own inventory slot is
  locked while the menu is open.
* **Rendering (`client/HighlightRenderer`).** Outlines are drawn in `RenderLevelStageEvent` with custom
  render types that turn depth testing off, so they show through the world. Purple outlines are drawn
  only while the held lens is linked to that frequency; gold outlines are drawn until the filter is
  cleared.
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
take screenshots. It also logs PASS/FAIL checks for clearing, shift-click and the locked slot. It is
never included in the release jar.

```
xvfb-run -s "-screen 0 1600x900x24 +extension GLX" ./gradlew runScreenshots
```

## License

MIT
