# Multiblock Lens

[Back to README](../README.md)

*Requires the [StarT fork](https://github.com/StarT-Dev-Team/GTM-StarT-Fork) of GregTech CEu Modern, 1.7.1
or later.*

Right-click a multiblock's controller, or any hatch of a formed one, to find out why it isn't working, or what keeps a
running one from doing more.

- [Recipe](#recipe)
- [Incomplete structures](#incomplete-structures)
- [Cleanrooms](#cleanrooms)
- [Machines that aren't running](#machines-that-arent-running)
- [Machines that are running](#machines-that-are-running)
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
| Recipe | Wrong machine mode, missing computation, and conditions such as a cleanroom |
| Data hatches | Research that the hatch or the data bank connected to it lacks, and an optical hatch without a cable or a running data bank, which stops every recipe |
| Generators | A full dynamo hatch, a missing or blocked rotor, no lubricant, and blocked air intakes |
| Machine | Turned off, maintenance problems, a blocked muffler, and too much carbon monoxide in the air |
| Hatches | Switched off, no powered ME network or channel, and a pattern buffer proxy that isn't linked |
| Assembly lines | Which bus or hatch has the wrong thing in it |
| Fusion reactors | Not enough energy to start: still charging, or too few energy hatches |
| Large boilers | No water, also while running, since a hot boiler explodes without it |

If the machine stopped partway through a recipe, the lens shows that recipe and what ran out.

## Machines that are running

On a running machine, the window opens at once and shows what holds the machine back. It updates every second, and
adds up everything since you clicked, so it gets more reliable the longer you leave it open. Closing it ends the
watch. For the first ten seconds, a warning counts down until the numbers are accurate enough to act on.

A machine that happens to be idle between two runs when you click it gets the report above instead, with what it is
waiting for.

![The report for a large steam turbine: its input hatch is too small, with the EU/t each of its parts allows listed below](screenshots/multiblock-bottleneck.png)

*Each part of a generator allows so many EU/t. The red one is the lowest; orange ones would be next.*

| Machine | What can hold it back |
|---|---|
| All generators | Too little fuel, input hatches that run dry between deliveries, a small dynamo hatch, and nothing using the power |
| Large turbines | The rotor holder's tier, the rotor's power, a rotor still speeding up, and input hatches too small for one full batch of fuel |
| Combustion engines | No oxygen, too little of it, or a dynamo hatch too small to use it |
| Large boilers | Heat, throttle, gaps in the fuel, full output hatches, and output hatches too small for the steam made in one go |
| Other machines | Pauses for ingredients, room or power; the energy hatches' voltage; and how many recipes run at once |

Energy hatches with 4 or 16 amps count in full for how far a machine overclocks and how many recipes it runs at
once. As in GregTech, they don't raise the voltage of the recipes it can run: a 4A IV hatch overclocks IV recipes
to LuV, but can't start a LuV recipe.

When a machine does fewer recipes at once than its parallel control hatch allows, the lens says whether power, the
ingredients or the size of a hatch or bus is why. It also points out a parallel control hatch that is set below what
it can do, or that a higher tier would beat.

A tank that is slowly running dry is reported too, with the time left. For turbines, the lens also names
what would hold them back after a better rotor holder.

## Machines without recipes

Some multiblocks don't work from a list of recipes. The lens checks what each of them needs instead.

| Machine | What is reported |
|---|---|
| Fluid drilling rig, bedrock ore miner | No deposit under the chunk, power, and room for the product |
| Large miner | Power, drilling fluid in the first tank, full output buses, and whether it is done |
| Active transformer, power substation | No power coming in, full dynamo hatches, and how much is stored |
| Data bank | Power, no research in it, and reception hatches that reach no running data bank |
| Network switch, central monitor | Power, and connected computers that need a bridge component |
| Computation array (HPCA) | Power, cooling, coolant, overheating, and damaged components |
| Primitive pump | How much it pumps, a biome without water, and a full hatch |
| Charcoal pile igniter | Air between the logs, and whether it still has to be lit |

## Limits

- A watch only knows what happened while the window was open. If deliveries come once a minute, leave it open for a
  few minutes: before that they can look like a shortage or be missed.
- Everything since the click counts the same. After fixing something, close the window and click again for fresh
  numbers.
- Generators from add-ons are only checked for fuel, their dynamo hatch and the use of their power.
- The lens suggests one block for each position, although GregTech may accept others there.
- GregTech doesn't always say why it turns a recipe down. When none of the lens's own checks explain it, the
  lens says so.
- With empty inputs there is nothing to compare, so only problems with the machine itself are shown.
- The outlines are cleared when you go more than 160 blocks from the controller or change dimension.
