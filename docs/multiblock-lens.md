# Multiblock Lens

[Back to README](../README.md)

*Requires the [StarT fork](https://github.com/StarT-Dev-Team/GTM-StarT-Fork) of GregTech CEu Modern, 1.7 or
later.*

Right-click a multiblock's controller, or any hatch of a formed one, to find out why it isn't working.

- [Recipe](#recipe)
- [Incomplete structures](#incomplete-structures)
- [Machines that aren't running](#machines-that-arent-running)
- [Limits](#limits)

## Recipe

```
 . G .      G = any glass pane (forge:glass_panes)
 G C G      C = any LV circuit (gtceu:circuits/lv)
 S . .      S = steel rod (forge:rods/steel)
```

## Incomplete structures

Every block that keeps the structure from forming is outlined through walls, and a list in the corner
counts what you need. Look at an outlined block to see what belongs there.

![An electric blast furnace with six blocks to fix: missing blocks are outlined in yellow and wrong ones in red, with a list of what is needed](screenshots/multiblock-structure.jpg)

*Looking at the dirt block: a coil belongs there.*

| Outline | Meaning |
|---|---|
| Yellow | A block is missing here |
| Red | The wrong block is here, or the space should be empty |
| Blue | A hatch or bus the structure still needs can go here |

Structures with a variable size, such as a distillation tower, are checked at the size that fits what
you've built so far.

The outlines show while you hold the lens in either hand, and update as you build. They go away once the
structure forms. To clear them yourself, sneak + right-click the air.

## Machines that aren't running

On a formed multiblock, the lens compares the machine's recipes with what is in its hatches and opens the
closest ones. Use the arrows to see the next closest.

![The report for an electric blast furnace: the closest recipe is a steel ingot, with the missing oxygen, full output bus and lack of energy listed below it](screenshots/multiblock-recipe.png)

*Green slots are fine, orange ones have too little, and red ones are missing or have no room. Hover over a
slot to see the amounts.*

| Area | What is reported |
|---|---|
| Inputs | Missing or too few items and fluids, the programmed circuit, and ingredients split over separate buses |
| Outputs | No room, or no output bus or hatch |
| Power | Voltage too low, not enough energy or steam, and coils too cold |
| Recipe | Wrong machine mode, missing research or computation, and conditions such as a cleanroom |
| Machine | Turned off, maintenance problems, a blocked muffler, and a missing or blocked rotor |

If the machine stopped partway through a recipe, the lens shows that recipe and what ran out. If it is
running, the action bar says what it is making.

## Limits

- The lens suggests one block for each position, although GregTech may accept others there.
- With empty inputs there is nothing to compare, so only problems with the machine itself are shown.
- The outlines are cleared when you go more than 160 blocks from the controller or change dimension.
