# Settings

[Back to README](../README.md)

- [Lens settings](#lens-settings): [Search in](#search-in), [Tracer lines](#tracer-lines), [Activity
  arrows](#activity-arrows)
- [Config files](#config-files)

## Lens settings

Click the gear button in the lens menu to open **Lens Settings**. The back arrow, Escape or the inventory
key returns to the menu. Settings are saved on the lens, so each lens keeps its own. Hover a setting's
name to see what it does.

### Search in

Chooses which kinds of storage a search looks in. Click a kind to skip it or search it again. Skipped
kinds are crossed out here and listed in the lens's tooltip.

| Kind | Searched for | Needs |
|---|---|---|
| Ender Drawers | Items | |
| Drawers | Items | |
| Ender Item Links | Items | GregTech |
| Ender Fluid Links | Fluids | GregTech |

<img src="screenshots/settings-search-in.png" alt="Lens Settings with the Search in toggles, Ender Item Links crossed out, and its tooltip" width="570">

*With Ender Item Links skipped, this search drops from 9 places to 6.*

### Tracer lines

*Off by default.* Draws a line from your feet to every highlighted storage while you hold the lens. Each
line matches the storage's highlight colour and shows through blocks.

<img src="screenshots/tracers.png" alt="Tracer lines from the player's feet to every highlighted drawer, coloured like the highlights" width="570">

### Activity arrows

*Off by default.* Shows an arrow in the middle of each highlighted storage that items or fluids are
moving through.

| Arrow | Meaning |
|---|---|
| ↑ | Going in |
| ↓ | Coming out |
| ↕ | Both |

An arrow stays for 3 seconds after the last move. It works per block, even though Ender Drawers on one
frequency share an inventory: the arrow appears on the drawer the items went through. That covers pipes
and hoppers, player clicks, the drawer's own upgrades, and storage controllers linked to it. On GregTech
Ender Links, the arrow shows which way the cover is moving things between its machine and the channel.

<img src="screenshots/activity.png" alt="Activity arrows inside highlighted drawers and GregTech tanks: up where things go in, down where they come out, both ways on a drawer with both" width="570">

*Hoppers fill and empty normal drawers (orange), feed an Ender Drawer (green), and feed a storage
controller linked to another (cyan). The second drawer on each Ender frequency is idle, so it has no
arrow. In front, one GregTech Ender Fluid Link fills the linked channel (purple) and another drains it.*

## Config files

`config/frequencylens-common.toml`

| Option | Default | Description |
|---|---|---|
| `scanning.chunksPerTick` | `32` | How many loaded chunks one scan looks at per server tick |
| `scanning.refreshTicks` | `40` | How often, in ticks, a held lens rescans its highlights |

To reduce the server load from scanning, lower `chunksPerTick` or raise `refreshTicks`.

`config/frequencylens-client.toml`

| Option | Default | Description |
|---|---|---|
| `highlight.fillBoxes` | `true` | Draw a translucent fill as well as the outline |
