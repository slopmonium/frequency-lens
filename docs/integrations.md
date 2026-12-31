# Mod integrations

[Back to README](../README.md)

Every integration is optional and turns on by itself when the mod is installed.

- [GregTech CEu Modern](#gregtech-ceu-modern)
- [Applied Energistics 2](#applied-energistics-2)
- [Pipez](#pipez)
- [EMI](#emi)

## GregTech CEu Modern

*Requires the [StarT fork](https://github.com/StarT-Dev-Team/GTM-StarT-Fork), 1.7 or later.*

The lens works with **Ender Item Link** and **Ender Fluid Link** covers. You can link to a cover's
channel (its colour, plus its owner for private links), and searches look inside the channels. Covers are
outlined as a thin plate on the face they sit on.

![A lens linked to a GregTech Ender Item Link: the covers on that channel are outlined as purple plates](screenshots/gregtech-ender-links.jpg)

*Linked to an Ender Item Link: every cover on its channel is outlined.*

### Face grid

Hold the lens in your main hand and look at a GregTech machine, pipe or cable to see GregTech's tool
grid, as you would with a wrench. It lets you link to a cover on any face, including ones you can't see.

| Part of the grid | Face it picks |
|---|---|
| Centre | The face you're looking at |
| Edge | The neighbouring face on that side |
| Corner | The back face |

A **crate** marks an Ender Item Link and a **droplet** marks an Ender Fluid Link, each in its channel's
colour. The icon under your crosshair is bright and the others are dim. Right-click a cell to link to the
cover on that face. If the face has no Ender Link, the action bar says so and the machine doesn't open.

![The face grid on a GregTech super tank. Left: the crosshair is on the centre cell, so the fluid-link droplet is bright. Right: the crosshair is on the top edge cell, so the crate for the item link on top is bright](screenshots/gregtech-face-grid.jpg)

*Left: the centre picks the fluid link on this face. Right: the top edge picks the item link on top.*

Ender Drawers don't use the grid. They have one frequency per block, so you can click any face.

### Multiblock Lens

With GregTech installed you can also craft the [Multiblock Lens](multiblock-lens.md), which finds problems
with multiblock machines.

### Line Lens

The [Line Lens](line-lens.md) also needs GregTech. It watches a whole production line and finds what holds it back.

## Applied Energistics 2

*Requires 15.x. The StarT fork of AE2 also works.*

Right-click a **P2P tunnel** to link the lens to its frequency and outline every tunnel on it: the input
and all outputs, of any tunnel type.

![A lens linked to an AE2 P2P tunnel: every tunnel on that frequency is outlined as a purple plate, including buried ones](screenshots/ae2-p2p-tunnels.jpg)

*Linked to frequency 1A2B. Left: only the clicked tunnel is outlined, because the one on top of the same
cable bus is on another frequency. Right: the other two tunnels on 1A2B show through the ground.*

- On a cable bus with several tunnels, the lens links to the one under your cursor. Clicks on cables and
  other AE2 parts work as usual.
- A tunnel with no frequency (none set with a Memory Card) says so and leaves the lens unchanged.
- P2P tunnels hold nothing, so item and fluid searches skip them.
- AE2 frequencies belong to one ME network. If a separate network happens to use the same four-digit
  frequency, its tunnels are highlighted too.

## Pipez

*Requires 1.2.x.*

The [Line Lens](line-lens.md) follows item, fluid and universal pipes, and counts what they move.

## EMI

*Requires 1.1 or later.*

Drag an item or fluid from EMI onto the lens menu's filter slot to search for it.
