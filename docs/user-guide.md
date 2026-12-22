# User guide

[Back to README](../README.md)

- [Recipe](#recipe)
- [Linking to a frequency](#linking-to-a-frequency)
- [Searching for an item or fluid](#searching-for-an-item-or-fluid)
- [Reading the search result](#reading-the-search-result)
- [What counts as a match](#what-counts-as-a-match)

## Recipe

<img src="screenshots/recipe.png" alt="The Frequency Lens recipe in a crafting table" width="373">

```
 . G .      G = any glass pane (forge:glass_panes)
 G E G      E = Eye of Ender
 S . .      S = stick (forge:rods/wooden)
```

## Linking to a frequency

- **Link:** right-click an Ender Drawer with the lens. GregTech Ender Links and AE2 P2P tunnels can be
  linked too: see [Mod integrations](integrations.md).
- **Unlink:** sneak + right-click the air.

While you hold a linked lens in either hand, every storage on that frequency within render distance gets
a **purple** outline. Outlines show through blocks, so you can find drawers behind walls, inside
buildings or underground. They refresh every 2 seconds and disappear when you put the lens away.

![Overview from above: purple outlines and per-frequency search outlines show through trees, terrain and a stone hut](screenshots/overview-through-terrain.jpg)

*From above, outlines show through trees, terrain and walls.*

The lens's tooltip shows its linked frequency and search filter.

<img src="screenshots/tooltip.png" alt="Lens tooltip showing the linked frequency and the search filter" width="570">

## Searching for an item or fluid

Right-click the air to open the lens menu, then set its filter slot. The slot only copies the type, so
your item stays where it is.

| To set | Do this |
|---|---|
| An item | Click the slot with the item, shift-click the item in your inventory, or press its hotbar number key over the slot |
| A fluid | Right-click the slot with a filled bucket, tank or cell |
| Either, with EMI | Drag it from EMI onto the slot |
| Nothing (clear it) | Click the slot with an empty hand, or shift-click it |

<p>
  <img src="screenshots/menu-item-search.png" alt="Lens menu searching for diamonds: 9 places, 3 frequencies" width="380">
  <img src="screenshots/menu-fluid-search.png" alt="Lens menu searching for lava: 2 places, 1 frequency" width="380">
</p>

*Searching for an item (diamonds) and a fluid (lava).*

The lens searches loaded storage within the server's view distance. While you hold it in either hand,
every match is outlined, and the outlines refresh every 2 seconds. The menu and the action bar show how
many places and frequencies were found.

The bottom of the menu says which kinds of storage are searched. Hover it for the list, or click the gear
button to change it in the [lens settings](settings.md#search-in).

## Reading the search result

Each frequency gets its own colour, so you can tell which matches share contents. Hover the "places,
frequencies" line in the menu for the colour key.

<img src="screenshots/menu-frequency-legend.png" alt="Hovering the result line shows the colour key: each frequency in its outline colour with its number of places" width="570">

- The colours are gold, cyan, red, lime, blue, orange, pink, mint and white. Past nine frequencies, extra
  hues are added.
- Purple is never used, because it means the linked frequency.
- A frequency keeps its colour from one search to the next where possible.

## What counts as a match

- **Ender Drawers** that hold the item. All drawers on a frequency share their contents.
- **Normal drawers** that hold the item: standard, compacting and simple compacting, framed or not. They
  have no frequency, so they share one colour and one "Drawers (no frequency)" line in the colour key,
  and they don't count towards the number of frequencies.
- **Locked drawers** set to the item, even when empty. An unlocked drawer forgets its item once empty, so
  it doesn't match.
- **GregTech Ender Links** whose channel holds the item or fluid: see [Mod
  integrations](integrations.md#gregtech-ceu-modern).

Storage controllers aren't matched themselves, since each of their drawers is found individually.

<img src="screenshots/menu-drawers-legend.png" alt="Colour key for a redstone search: Drawers (no frequency) 2 places, and one Ender Drawer frequency with 1 place" width="570">

*A redstone search. Two normal drawers share the pink line, and the Ender Drawer has its own.*
