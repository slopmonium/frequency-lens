package net.blumonium.frequencylens.shots;

import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import net.blumonium.frequencylens.shots.LineRig.Face;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Void miners, and what the Star Technology modpack does with everything they bring up: raw ores that go straight to
 * the ore plant, a residue of rare ores, and a slurry that falls apart into minerals and a molten mixture of ores.
 */
final class VoidLine extends NamedLine {
    private static final List<String> MOLTEN = List.of("bauxite", "pitchblende", "molybdenite", "ilmenite", "bastnasite", "tungstate", "cooperite");
    static final int EXTRACTORS = 4;
    private static final int LITTLE_FLUID = 100_000;

    private Face drillingPipe;
    /** Everything the line made so far. */
    final Map<Item, Long> dusts = collected();
    final Map<Item, Long> sideline = collected();
    LineMultiblock excavator;

    VoidLine(LineRig rig) {
        super(rig);
    }

    private static Map<Item, Long> collected() {
        return new TreeMap<>((a, b) -> ForgeRegistries.ITEMS.getKey(a).compareTo(ForgeRegistries.ITEMS.getKey(b)));
    }

    void build() {
        // ---- the miners
        BlockPos drilling = tank("drilling fluid", 28, 0, GTMaterials.DrillingFluid);
        List<LineMultiblock> miners = new ArrayList<>();
        for (int i = 0; i < EXTRACTORS; i++) {
            miners.add(multiblock("extractor " + (i + 1), i * 14, 8, "void_extractor", 0, GTValues.MV));
        }
        excavator = multiblock("excavator", 58, 8, "void_excavator", 0, GTValues.EV);
        BlockPos residue = fluidDrawer("rare ore residue", 24, 18, material("rare_ore_residue"), false);
        BlockPos slurry = fluidDrawer("raw ore slurry", 44, 18, material("raw_ore_slurry"), false);
        BlockPos rawOres = place("raw ores", 4, 18);
        rig.chest(rawOres, null);
        drillingPipe = side(drilling);
        fluids(List.of(drillingPipe), fluidsOf(Stream.concat(miners.stream(), Stream.of(excavator)).toList(), IO.IN));
        fluids(fluidsOf(Stream.concat(miners.stream(), Stream.of(excavator)).toList(), IO.OUT), List.of(side(residue), side(slurry)));
        items(Stream.concat(miners.stream(), Stream.of(excavator)).flatMap(miner -> miner.items(IO.OUT).stream()).toList(), List.of(side(rawOres)));

        // ---- the raw ores
        // A forge hammer would make gems of coal, sodalite and realgar.
        BlockPos mill = machine("ore macerator", 4, 24, GTMachines.MACERATOR[GTValues.MV]);
        BlockPos crushedA = drawer("crushed ores", 2, 30, "crushed_%s_ore", "coal", "gold", "sodalite", "pentlandite");
        BlockPos crushedB = drawer("more crushed ores", 6, 30, "crushed_%s_ore", "realgar", "silver");
        items(List.of(side(rawOres)), List.of(side(mill)));
        items(List.of(east(mill)), List.of(side(crushedA), side(crushedB)));

        // ---- the residue
        BlockPos residueCell = machine("residue electrolyzer", 20, 24, GTMachines.ELECTROLYZER[GTValues.MV]);
        BlockPos sludges = drawer("sludges", 20, 30, "%s_sludge_dust", "chromite", "rare", "vanadium_magnetite", "cobaltite");
        BlockPos sludgeA = machine("sludge centrifuge 1", 17, 36, GTMachines.CENTRIFUGE[GTValues.MV]);
        BlockPos sludgeB = machine("sludge centrifuge 2", 23, 36, GTMachines.CENTRIFUGE[GTValues.MV]);
        BlockPos metallic = drawer("metallic residue", 23, 42, "%s_dust", "rare_metallic_residue");
        BlockPos rare = drawer("rare dusts", 17, 42, "%s_dust", "chromite", "rare_earth", "vanadium_magnetite", "cobaltite");
        BlockPos metallicCell = machine("metallic electrolyzer", 23, 48, GTMachines.ELECTROLYZER[GTValues.HV]);
        BlockPos silver = drawer("silver and calcite", 23, 54, "%s_dust", "silver", "calcite");
        fluids(List.of(side(residue)), List.of(side(residueCell)));
        fluids(List.of(south(residueCell)), List.of(side(slurry)));
        items(List.of(east(residueCell)), List.of(side(sludges)));
        items(List.of(side(sludges)), List.of(side(sludgeA), side(sludgeB)));
        items(List.of(east(sludgeA), east(sludgeB)), List.of(side(metallic), side(rare)));
        items(List.of(side(metallic)), List.of(side(metallicCell)));
        items(List.of(east(metallicCell)), List.of(side(silver)));
        rig.collect(rare, sideline);
        rig.collect(silver, sideline);

        // ---- the slurry
        BlockPos slurryCentrifuge = machine("slurry centrifuge", 40, 24, GTMachines.CENTRIFUGE[GTValues.HV]);
        BlockPos minerals = drawer("minerals", 36, 30, "crushed_%s_ore", "lepidolite", "pyrochlore", "pyrolusite", "magnesite");
        BlockPos mixed = fluidDrawer("mixed mineral residue", 40, 30, material("mixed_mineral_residue"), false);
        BlockPos molten = fluidDrawer("molten ore mixture", 50, 30, material("molten_ore_mixture"), false);
        fluids(List.of(side(slurry)), List.of(side(slurryCentrifuge)));
        items(List.of(east(slurryCentrifuge)), List.of(side(minerals)));
        fluids(List.of(south(slurryCentrifuge)), List.of(side(mixed), side(molten)));
        BlockPos mineralCell = machine("mineral electrolyzer", 40, 36, GTMachines.ELECTROLYZER[GTValues.EV]);
        BlockPos beryllium = drawer("beryllium and zavaritskite", 44, 42, "crushed_%s_ore", "beryllium", "zavaritskite");
        BlockPos sulfuric = fluidDrawer("sulfuric mixture", 34, 42, material("sulfuric_mineral_mixture"), false);
        BlockPos oxygenous = fluidDrawer("oxygenous mixture", 39, 42, material("oxygenous_mineral_mixture"), false);
        fluids(List.of(side(mixed)), List.of(side(mineralCell)));
        items(List.of(east(mineralCell)), List.of(side(beryllium)));
        fluids(List.of(south(mineralCell)), List.of(side(sulfuric), side(oxygenous)));
        BlockPos sulfuricCentrifuge = machine("sulfuric centrifuge", 34, 48, GTMachines.CENTRIFUGE[GTValues.EV]);
        BlockPos oxygenousCentrifuge = machine("oxygenous centrifuge", 40, 48, GTMachines.CENTRIFUGE[GTValues.EV]);
        BlockPos sulfides = drawer("sulfides", 34, 54, "crushed_%s_ore", "barite", "chalcopyrite", "bornite");
        BlockPos oxides = drawer("oxides", 40, 54, "crushed_%s_ore", "tantalite", "pollucite", "cassiterite");
        fluids(List.of(side(sulfuric)), List.of(side(sulfuricCentrifuge)));
        fluids(List.of(side(oxygenous)), List.of(side(oxygenousCentrifuge)));
        items(List.of(east(sulfuricCentrifuge)), List.of(side(sulfides)));
        items(List.of(east(oxygenousCentrifuge)), List.of(side(oxides)));

        // ---- the molten ores: each layer of the tower has another one
        LineMultiblock tower = multiblock("distillation tower", 56, 30, "distillation_tower", MOLTEN.size() - 2, GTValues.EV);
        BlockPos metals = drawer("metal mixture", 64, 30, "%s_dust", "metal_mixture");
        BlockPos stone = drawer("stone dust", 56, 38, "%s_dust", "stone");
        rig.refill(stone, item("stone_dust").copyWithCount(64));
        fluids(List.of(side(molten)), tower.fluids(IO.IN));
        items(tower.items(IO.OUT), List.of(side(metals)));
        List<Face> layers = tower.fluids(IO.OUT).stream().sorted((a, b) -> Integer.compare(a.pos().getY(), b.pos().getY())).toList();
        List<BlockPos> autoclaves = new ArrayList<>();
        for (int i = 0; i < MOLTEN.size(); i++) {
            BlockPos autoclave = machine("autoclave " + (i + 1), 48 + 4 * i, 44, GTMachines.AUTOCLAVE[GTValues.HV]);
            fluids(List.of(layers.get(i)), List.of(side(autoclave)));
            autoclaves.add(autoclave);
        }
        items(List.of(side(stone)), autoclaves.stream().map(NamedLine::top).toList());
        BlockPos crystals = place("crystals", 56, 50);
        rig.chest(crystals, null);
        items(autoclaves.stream().map(NamedLine::east).toList(), List.of(side(crystals)));
        BlockPos crystalMill = machine("crystal macerator", 56, 56, GTMachines.MACERATOR[GTValues.MV]);
        BlockPos crushedC = drawer("crushed crystals", 54, 62, "crushed_%s_ore", "bauxite", "pitchblende", "molybdenite", "ilmenite");
        BlockPos crushedD = drawer("more crushed crystals", 58, 62, "crushed_%s_ore", "bastnasite", "tungstate", "cooperite");
        items(List.of(side(crystals)), List.of(side(crystalMill)));
        items(List.of(east(crystalMill)), List.of(side(crushedC), side(crushedD)));

        // ---- the ore plants, one for the ores that take distilled water, and one for the others
        LineMultiblock plantA = orePlant("water ore plant", 10, 64);
        LineMultiblock plantB = orePlant("persulfate ore plant", 38, 64);
        BlockPos water = tank("distilled water", 4, 60, GTMaterials.DistilledWater);
        BlockPos persulfate = tank("sodium persulfate", 32, 62, GTMaterials.SodiumPersulfate);
        BlockPos chestA = place("ore dusts", 12, 76);
        BlockPos chestB = place("more ore dusts", 40, 76);
        rig.chest(chestA, null);
        rig.chest(chestB, null);
        rig.collect(chestA, dusts);
        rig.collect(chestB, dusts);
        fluids(List.of(side(water)), plantA.fluids(IO.IN));
        fluids(List.of(side(persulfate)), plantB.fluids(IO.IN));
        items(List.of(side(crushedA), side(crushedB), side(minerals)), plantA.items(IO.IN));
        items(List.of(side(beryllium), side(sulfides), side(oxides), side(crushedC), side(crushedD)), plantB.items(IO.IN));
        items(plantA.items(IO.OUT), List.of(side(chestA)));
        items(plantB.items(IO.OUT), List.of(side(chestB)));
        rig.layPipes();
        rig.last(() -> excavator.setRunning(false));
    }

    void upgradeDrillingPipe() {
        rig.upgradeNow(drillingPipe.next(), drillingPipe.side().getOpposite());
    }

    /** What the lens advises: faster machines where the ores and the slurry pile up, and more power for the plants. */
    void upgradeBusyMachines() {
        replace("ore macerator", GTMachines.MACERATOR[GTValues.IV]);
        replace("slurry centrifuge", GTMachines.CENTRIFUGE[GTValues.IV]);
        upgradeEnergy("water ore plant", GTValues.LuV);
        upgradeEnergy("persulfate ore plant", GTValues.LuV);
    }

    /** Nothing fills the tank any more, and little is left in it. */
    void runOutOfDrillingFluid() {
        tankLevels.put("drilling fluid", 0);
        rig.level.getBlockEntity(places.get("drilling fluid")).getCapability(ForgeCapabilities.FLUID_HANDLER).ifPresent(tank ->
                tank.drain(tank.getFluidInTank(0).getAmount() - LITTLE_FLUID, IFluidHandler.FluidAction.EXECUTE));
    }

    /** The preview has neither energy hatches nor a parallel hatch. */
    private LineMultiblock orePlant(String name, int x, int z) {
        LineMultiblock plant = multiblock(name, x, z, "ore_processing_plant", 0, GTValues.IV);
        rig.addPart(plant, GTMachines.ENERGY_INPUT_HATCH[GTValues.IV]);
        return plant;
    }

    private LineMultiblock multiblock(String name, int x, int z, String id, int size, int voltage) {
        Function<MetaMachine, MachineDefinition> bigger = part ->
                part instanceof FluidHatchPartMachine hatch ? hatch.tank.getHandlerIO() == IO.IN ? GTMachines.FLUID_IMPORT_HATCH[GTValues.HV]
                        // The excavator's preview has a single one, for two fluids.
                        : id.equals("void_excavator") ? GTMachines.FLUID_EXPORT_HATCH_4X[GTValues.EV] : GTMachines.FLUID_EXPORT_HATCH[GTValues.HV]
                        : part instanceof ItemBusPartMachine bus
                        ? (bus.getInventory().getHandlerIO() == IO.IN ? GTMachines.ITEM_IMPORT_BUS : GTMachines.ITEM_EXPORT_BUS)[GTValues.HV] : null;
        LineMultiblock multiblock = rig.multiblock(rig.at(x, -1, z), id, size, voltage, bigger);
        places.put(name, multiblock.controller);
        machines.put(name, multiblock.controller);
        multiblocks.add(multiblock);
        return multiblock;
    }

    private static List<Face> fluidsOf(List<LineMultiblock> multiblocks, IO io) {
        return multiblocks.stream().flatMap(multiblock -> multiblock.fluids(io).stream()).toList();
    }

    /** @param name with a gap for each of the kinds */
    private BlockPos drawer(String place, int x, int z, String name, String... kinds) {
        BlockPos pos = place(place, x, z);
        rig.drawer(pos, Stream.of(kinds).map(kind -> item(name.formatted(kind))).toArray(ItemStack[]::new));
        return pos;
    }

    static ItemStack item(String id) {
        ResourceLocation key = new ResourceLocation("gtceu", id);
        if (!ForgeRegistries.ITEMS.containsKey(key)) {
            throw new IllegalStateException("No item " + key);
        }
        return new ItemStack(ForgeRegistries.ITEMS.getValue(key));
    }

    static Material material(String id) {
        Material material = GTCEuAPI.materialManager.getMaterial("gtceu:" + id);
        if (material == null) {
            throw new IllegalStateException("No material " + id);
        }
        return material;
    }
}
