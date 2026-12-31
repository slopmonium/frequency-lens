# Line Lens

[Back to README](../README.md)

*Requires the [StarT fork](https://github.com/StarT-Dev-Team/GTM-StarT-Fork) of GregTech CEu Modern, 1.7.1
or later. [Pipez](https://modrinth.com/mod/pipez) is optional.*

Right-click a pipe, a GregTech machine or a multiblock's controller to watch the whole line it belongs to, and find out
what keeps that line from making more.

- [Recipe](#recipe)
- [Watching a line](#watching-a-line)
- [What belongs to a line](#what-belongs-to-a-line)
- [How it finds the cause](#how-it-finds-the-cause)
- [Limits](#limits)

## Recipe

```
 . G .      G = any glass pane (forge:glass_panes)
 G C G      C = any MV circuit (gtceu:circuits/mv)
 S . .      S = steel rod (forge:rods/steel)
```

## Watching a line

The lens follows the pipes both ways from the block you clicked. The window opens at once, updates every second, and
adds up everything since the click. Closing it ends the watch.

![The report for a line with a compressor and a macerator: the compressor waits for the macerator, which is always running](screenshots/line-slow-machine.png)

*The compressor stands still because the macerator before it can't keep up.*

The cause is at the top, followed by every machine, storage and end of the line. Hover over a row to see the rest of
its text and its position. After you close the window, the cause stays outlined in red while you hold the lens. To clear
it, sneak + right-click the air.

![A pipe between a drawer and a macerator, outlined in red](screenshots/line-marked.jpg)

*Here the pipe is the slowest part.*

Machines of a kind that do the same share a row, so a line with a hundred macerators still fits. When machines of one
kind make different things, the name says what each makes.

![The report for a platinum line with 13 machines and 31 storages](screenshots/line-platinum.png)

*A whole platinum line: the iridium waits for a Large Chemical Reactor that never pauses, and more power would make that
faster.*

![The report for a line of void miners with 25 machines and 27 storages](screenshots/line-void-miners.png)

*Void miners of the Star Technology modpack, and everything that processes their ores: the pipe for the drilling fluid is
too slow for four of them.*

A warning counts down the first 30 seconds. Storage between machines hides a shortage for a while, so leave a slow line
open for longer than that.

## What belongs to a line

| Block | What is watched |
|---|---|
| GregTech multiblocks and machines | How much of the time they run, and what they wait for: ingredients, room or power |
| Pipez item, fluid and universal pipes | What moves through each connection, compared with the most it can move |
| GregTech item and fluid pipes | What goes in and comes out at each block |
| Conveyors, pumps and machines that push into the next block | What they move |
| Drawers, storage controllers, chests, barrels, super chests and super tanks | Whether they fill up, drain, or are empty or full |
| Any other block | What the pipes put in and take out |

A line ends at an **Ender Drawer**, an **Ender Item Link** or an **Ender Fluid Link**. The window shows how much comes in
or goes out there. It also ends at an **ME network**, where nothing is measured.

## How it finds the cause

The lens starts at the machines at the end of the line. If one of them waits for something, it goes back to where that
comes from, and so on, until it finds one of these:

- a machine that is always running, and so can't make more
- a pipe or cover that moves too little although there is enough to move
- an end of the line where too little comes in
- a storage that nothing fills, or a full one that nothing empties
- a machine that is switched off, lacks power or is incomplete
- a by-product that no storage takes

A machine at the end of the line that never pauses while its ingredients pile up is listed as well, even when other
machines wait for something else.

When a machine is full instead, it goes the other way, to what should take its product.

A line can also block itself: the hydrogen that some machines make is used by others further on, its tank is full, and
so everything waits for everything else. The window then names the storage to make room in.

## Limits

- A watch only knows what happened while the window was open.
- When machines in a circle wait for each other and no storage is full, the lens can't tell which one is the cause,
  and says so.
- Parts in unloaded chunks aren't watched. The window says when there are any.
- Only the nearest 512 blocks that aren't pipes are followed. The window says when a line is longer.
- Drawers with pusher or puller upgrades, hoppers, and other mods' pipes aren't followed.
- The watch ends when you go more than 128 blocks from the block you clicked.
- For a detailed look at one multiblock, use the [Multiblock Lens](multiblock-lens.md).
