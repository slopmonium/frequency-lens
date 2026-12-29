# Multiblock Lens

[Back to README](../README.md)

*Requires the [StarT fork](https://github.com/StarT-Dev-Team/GTM-StarT-Fork) of GregTech CEu Modern, 1.7.1
or later.*

Right-click a multiblock's controller, or any hatch of a formed one, to find out why it isn't working.

- [Recipe](#recipe)
- [Incomplete structures](#incomplete-structures)
- [Cleanrooms](#cleanrooms)
- [Machines that aren't running](#machines-that-arent-running)
- [Machines without recipes](#machines-without-recipes)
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
you've built so far. So is a charcoal pile, whose walls can be up to 5 blocks from the igniter.

When every block is right, the lens names the rule that still isn't met: an active transformer needs an
energy hatch and a dynamo hatch, a power substation needs a battery that stores energy, an object holder has
to face its controller, and a large miner has to stand upright.

The outlines show while you hold the lens in either hand, and update as you build. They go away once the
structure forms. To clear them yourself, sneak + right-click the air.

## Cleanrooms

GregTech measures a cleanroom from its controller to the first wall it meets, so one missing block can make
it expect a very different size. The lens finds the size you are building to and outlines only what is wrong
with that.

![A cleanroom with five blocks to fix: two missing plascrete blocks, a wrong wall block, plascrete in place of a filter, and a muffler hatch inside](screenshots/multiblock-cleanroom.jpg)

It also reports:

- a room that is too small or too large (5 to 15 blocks each way), or a controller that isn't in the middle
  of the ceiling
- machines that aren't allowed inside, such as generators, miners and mufflers
- a block below the controller that GregTech takes for the floor
- mixed filters, too many doors, and a missing energy or maintenance hatch

On a formed cleanroom, the lens says how clean it is, and whether it lacks power or maintenance.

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
| Generators | A full dynamo hatch, a missing or blocked rotor, no lubricant, and blocked air intakes |
| Machine | Turned off, maintenance problems, a blocked muffler, and too much carbon monoxide in the air |
| Hatches | Switched off, no powered ME network or channel, and a pattern buffer proxy that isn't linked |
| Assembly lines | Which bus or hatch has the wrong thing in it |
| Fusion reactors | Not enough energy to start: still charging, or too few energy hatches |
| Large boilers | No water, also while running, since a hot boiler explodes without it |

If the machine stopped partway through a recipe, the lens shows that recipe and what ran out. If it is
running, the action bar says what it is making.

## Machines without recipes

Some multiblocks don't work from a list of recipes. The lens checks what each of them needs instead.

| Machine | What is reported |
|---|---|
| Fluid drilling rig, bedrock ore miner | No deposit under the chunk, power, and room for the product |
| Large miner | Power, drilling fluid in the first tank, full output buses, and whether it is done |
| Active transformer, power substation | No power coming in, full dynamo hatches, and how much is stored |
| Data bank, network switch, central monitor | Power, and connected computers that need a bridge component |
| Computation array (HPCA) | Power, cooling, coolant, overheating, and damaged components |
| Primitive pump | How much it pumps, a biome without water, and a full hatch |
| Charcoal pile igniter | Air between the logs, and whether it still has to be lit |

## Limits

- The lens suggests one block for each position, although GregTech may accept others there.
- GregTech doesn't always say why it turns a recipe down. When none of the lens's own checks explain it, the
  lens says so.
- With empty inputs there is nothing to compare, so only problems with the machine itself are shown.
- The outlines are cleared when you go more than 160 blocks from the controller or change dimension.
