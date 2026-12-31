package net.blumonium.frequencylens.shots;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.IParallelHatch;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.fluids.store.FluidStorageKeys;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GCYMBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.item.TurbineRotorBehaviour;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ParallelHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.RotorHolderPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.LargeBoilerMachine;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.mojang.logging.LogUtils;
import net.blumonium.frequencylens.client.multiblock.MachineReportScreen;
import net.blumonium.frequencylens.multiblock.MachineReport;
import net.blumonium.frequencylens.multiblock.MachineWatcher;
import net.blumonium.frequencylens.multiblock.MultiblockInspector;
import net.blumonium.frequencylens.multiblock.Multiblocks;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Real generators and other machines, each held back by something else, all running side by side. They are fed
 * and emptied by hand every tick, so what the lens should find is known.
 */
final class BottleneckShots {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int SPACING = 12;

    private static final Item IV_ITEM = Items.HEART_OF_THE_SEA;
    private static final Item LUV_ITEM = Items.DRAGON_EGG;
    private static final Item BULKY_IN = Items.RABBIT_FOOT;
    private static final Item BULKY_OUT = Items.SHULKER_SHELL;
    private static final Item WET_IN = Items.PHANTOM_MEMBRANE;
    private static final Item WET_OUT = Items.ECHO_SHARD;

    private static final int LONG_WATCH = 600;

    private final ShotDirector director;
    private final List<Rig> rigs = new ArrayList<>();
    private boolean ticking;
    private int tick;

    BottleneckShots(ShotDirector director) {
        this.director = director;
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent event) -> {
            if (ticking) {
                if (event.phase == TickEvent.Phase.START) {
                    tick++;
                    rigs.forEach(Rig::feed);
                } else {
                    rigs.forEach(Rig::sample);
                }
            }
        });
    }

    void plan(MultiblockShots shots) {
        plan();
        Minecraft mc = Minecraft.getInstance();
        director.step("bottleneck: build", 500, () -> MultiblockShots.server(level -> {
            addRecipes(level);
            BlockPos base = shots.base().offset(-40, 90, 0);
            for (int i = 0; i < rigs.size(); i++) {
                rigs.get(i).build(level, base.offset(i % 6 * SPACING, 0, i / 6 * SPACING));
            }
        }));
        director.step("bottleneck: start", 4000, () -> MultiblockShots.server(level -> {
            rigs.forEach(Rig::prepare);
            ticking = true;
        }));
        director.step("bottleneck: watch", 5000, () -> MultiblockShots.server(level -> rigs.forEach(Rig::watch)));
        director.waitUntil("bottleneck: reports", 1000, () -> rigs.stream().allMatch(rig -> rig.done));
        for (Rig rig : rigs) {
            director.step("bottleneck: check", 50, () -> {
                LOG.info("[shots] bottleneck: {}", rig.name);
                if (rig.report != null) {
                    MultiblockShots.log(rig.report);
                }
                director.verify("bottleneck: " + rig.name, rig.report != null && (rig.stopped || !rig.report.limits().isEmpty())
                        && rig.expected.test(rig.report));
                if (rig.later != null) {
                    boolean holds = rig.expected.test(rig.later);
                    if (!holds) {
                        MultiblockShots.log(rig.later);
                    }
                    director.verify("bottleneck: " + rig.name + ", watched for longer", holds);
                }
                if (rig.paused != null) {
                    // Clicked while it waits for power, partway through a recipe.
                    MultiblockShots.log(rig.paused);
                    director.verify("bottleneck: " + rig.name + ", clicked while it waits", MultiblockShots.has(
                            MultiblockShots.first(rig.paused), "Not enough energy") && !MultiblockShots.has(
                            MultiblockShots.first(rig.paused), "Needs"));
                }
            });
        }
        shot(mc, "a turbine with a small rotor holder", "44_multiblock_rotor_holder.png");
        shot(mc, "a turbine with a small input hatch", "45_multiblock_input_hatch.png");
        shot(mc, "a machine with too few ingredients", "46_multiblock_pauses.png");
        Rig last = rigs.stream().filter(rig -> rig.name.equals("a machine with too few ingredients")).findFirst().orElseThrow();
        director.waitUntil("bottleneck: watch one that breaks", 2500, () -> {
            boolean works = last.working;
            if (works) {
                MultiblockShots.click(last.at);
            }
            return works;
        });
        director.check("a machine that will break is watched", 5000, () -> mc.screen instanceof MachineReportScreen screen
                && screen.watchedSeconds() == 2);
        director.step("bottleneck: remove", 200, () -> MultiblockShots.server(level -> {
            ticking = false;
            rigs.forEach(rig -> rig.remove(level));
        }));
        director.check("a machine that breaks ends the watch, and what was seen stays", 3000, () ->
                mc.screen instanceof MachineReportScreen screen && !screen.isLive() && !screen.report().limits().isEmpty()
                        && !MachineWatcher.isActive() && director.actionBar().contains("Stopped watching"));
        director.step("shot: ended", 300, () -> director.shot("47_multiblock_watch_ended.png"));
        director.step("bottleneck: close the ended one", 200, () -> mc.setScreen(null));
    }

    /** As a player would: click, look at the screen while it updates, and close it. */
    private void shot(Minecraft mc, String name, String file) {
        Rig rig = rigs.stream().filter(candidate -> candidate.name.equals(name)).findFirst().orElseThrow();
        director.step("bottleneck: go there", 300, () -> {
            mc.setScreen(null);
            mc.player.getInventory().selected = 3;
            mc.player.getAbilities().flying = true;
            director.teleport(rig.at.offset(-1, 0, -3), -25.0F, 10.0F);
        });
        // Clicked between two runs, a machine that pauses is reported on at once instead of being watched.
        director.waitUntil("bottleneck: click", 2500, () -> {
            boolean works = rig.working;
            if (works) {
                MultiblockShots.click(rig.at);
            }
            return works;
        });
        director.check("clicking " + name + " opens the screen at once", 1000, () -> mc.screen instanceof MachineReportScreen screen
                && screen.isLive() && screen.watchedSeconds() == 0);
        director.check(name + " has numbers after a second", 3000, () -> mc.screen instanceof MachineReportScreen screen
                && screen.watchedSeconds() == 1 && !screen.report().limits().isEmpty());
        MachineReportScreen[] opened = {null};
        director.check("an early look at " + name, 5000, () -> mc.screen instanceof MachineReportScreen screen
                && screen.watchedSeconds() == 3);
        director.step("shot: early look at " + name, 100, () -> {
            opened[0] = (MachineReportScreen) mc.screen;
            director.shot(file.replace(".png", "_early.png"));
        });
        director.check("the watch of " + name + " finds the limit", 20000, () -> mc.screen instanceof MachineReportScreen screen
                && screen == opened[0] && screen.watchedSeconds() >= 11 && rig.expected.test(screen.report()));
        director.step("shot: " + name, 300, () -> director.shot(file));
        director.step("bottleneck: close the screen", 1500, () -> mc.setScreen(null));
        director.check("closing the screen of " + name + " ends the watch", 1000, () -> mc.screen == null
                && !MachineWatcher.isActive());
    }

    // ---- the machines ----------------------------------------------------------------------------

    private void plan() {
        String steam = "steam_large_turbine"; // HV, so 1,024 EU/t and a titanium rotor's 130% make 1,331
        String gas = "gas_large_turbine";
        String engine = "large_combustion_engine";
        FluidStack water = new FluidStack(Fluids.WATER, 1);

        rig("a turbine with a small rotor holder", steam, says("EV Rotor Holder").and(makes(1331, 1331)),
                rig -> rig.hold(3).input(() -> GTMachines.FLUID_IMPORT_HATCH[4]).dynamo(() -> GTMachines.ENERGY_OUTPUT_HATCH[4])
                        .each(() -> { rig.fluid(GTMaterials.Steam.getFluid(1 << 20)); rig.drain(Long.MAX_VALUE); }));
        rig("a turbine with a small input hatch", steam, says("The input hatch is too small").and(says("26,880 mB")).and(says("MV Input Hatch"))
                        .and(makes(672, 1331)),
                rig -> rig.hold(3).input(() -> GTMachines.FLUID_IMPORT_HATCH[1]).dynamo(() -> GTMachines.ENERGY_OUTPUT_HATCH[4])
                        .each(() -> { rig.fluid(GTMaterials.Steam.getFluid(1 << 20)); rig.drain(Long.MAX_VALUE); }));
        rig("a turbine whose power nothing takes", steam, says("Nothing takes power").or(says("The dynamo hatch is full")),
                rig -> rig.hold(3).input(() -> GTMachines.FLUID_IMPORT_HATCH[4]).dynamo(() -> GTMachines.ENERGY_OUTPUT_HATCH[5])
                        .each(() -> rig.fluid(GTMaterials.Steam.getFluid(1 << 20))));
        rig("a turbine on a thin cable", steam, says("Only 5").and(says("is taken from the dynamo hatch")),
                rig -> rig.hold(3).input(() -> GTMachines.FLUID_IMPORT_HATCH[4]).dynamo(() -> GTMachines.ENERGY_OUTPUT_HATCH[4])
                        .full().each(() -> { rig.fluid(GTMaterials.Steam.getFluid(1 << 20)); rig.drain(512); }));
        rig("a turbine with a small dynamo hatch", steam, says("The dynamo hatch is too small").and(says("EV Dynamo Hatch")).and(says("256 EU/t")),
                rig -> rig.hold(3).input(() -> GTMachines.FLUID_IMPORT_HATCH[4]).dynamo(() -> GTMachines.ENERGY_OUTPUT_HATCH[2])
                        .full().each(() -> { rig.fluid(GTMaterials.Steam.getFluid(1 << 20)); rig.drain(256); }));
        rig("a turbine with too little steam", steam, says("Too little Steam").and(says("1,000 mB/t")),
                rig -> rig.hold(3).input(() -> GTMachines.FLUID_IMPORT_HATCH[4]).dynamo(() -> GTMachines.ENERGY_OUTPUT_HATCH[3])
                        .each(() -> { rig.fluid(GTMaterials.Steam.getFluid(1000)); rig.drain(Long.MAX_VALUE); }));
        rig("a turbine filled now and then", steam, says("runs out between deliveries"),
                rig -> rig.hold(3).input(() -> GTMachines.FLUID_IMPORT_HATCH[2]).dynamo(() -> GTMachines.ENERGY_OUTPUT_HATCH[3])
                        .each(() -> { if (tick % 40 == 0) rig.fluid(GTMaterials.Steam.getFluid(1 << 20)); rig.drain(Long.MAX_VALUE); }));
        rig("a gas turbine using up its tank", gas, says("The hatch runs dry in about"),
                rig -> rig.hold(4).input(() -> GTMachines.FLUID_IMPORT_HATCH[5]).dynamo(() -> GTMachines.ENERGY_OUTPUT_HATCH[5])
                        .start(() -> GTMaterials.NaturalGas.getFluid(1 << 20))
                        .each(() -> { rig.fluid(GTMaterials.NaturalGas.getFluid(50)); rig.drain(Long.MAX_VALUE); }));
        rig("a turbine speeding up", steam, says("still speeding up"),
                rig -> rig.hold(3).cold().input(() -> GTMachines.FLUID_IMPORT_HATCH[4]).dynamo(() -> GTMachines.ENERGY_OUTPUT_HATCH[3])
                        .each(() -> { rig.fluid(GTMaterials.Steam.getFluid(1 << 20)); rig.drain(Long.MAX_VALUE); }));
        rig("a turbine with a better rotor holder", steam, makes(2662, 2662).and(says("After that the dynamo hatch")).and(says("4A Dynamo Hatch")),
                rig -> rig.hold(4).input(() -> GTMachines.FLUID_IMPORT_HATCH[4]).dynamo(() -> GTMachines.ENERGY_OUTPUT_HATCH[4])
                        .each(() -> { rig.fluid(GTMaterials.Steam.getFluid(1 << 20)); rig.drain(Long.MAX_VALUE); }));

        rig("an engine with a dynamo hatch too small for oxygen", engine, says("only takes it with a bigger dynamo hatch: ").and(says("4A Dynamo Hatch"))
                        .and(says("3 times as strong"))
                        .and(makes(2048, 2048)),
                rig -> rig.input(() -> GTMachines.FLUID_IMPORT_HATCH_4X[4]).dynamo(() -> GTMachines.ENERGY_OUTPUT_HATCH[4])
                        .each(() -> { rig.engine(null, 0); rig.drain(Long.MAX_VALUE); }));
        rig("an engine without oxygen", engine, says("Give it Oxygen").and(says("3 times")).and(makes(2048, 2048)),
                rig -> rig.input(() -> GTMachines.FLUID_IMPORT_HATCH_4X[4]).dynamo(() -> GTMachines.ENERGY_OUTPUT_HATCH[5])
                        .each(() -> { rig.engine(null, 0); rig.drain(Long.MAX_VALUE); }));
        rig("an engine with oxygen", engine, says("this is the most one engine makes").and(makes(6144, 6144)),
                rig -> rig.input(() -> GTMachines.FLUID_IMPORT_HATCH_4X[4]).dynamo(() -> GTMachines.ENERGY_OUTPUT_HATCH[5])
                        .each(() -> { rig.engine(GTMaterials.Oxygen.getFluid(1), 1); rig.drain(Long.MAX_VALUE); }));
        rig("an engine with too little oxygen", engine, says("runs out: it had some"),
                rig -> rig.input(() -> GTMachines.FLUID_IMPORT_HATCH_4X[4]).dynamo(() -> GTMachines.ENERGY_OUTPUT_HATCH[5])
                        .each(() -> { rig.engine(GTMaterials.Oxygen.getFluid(1), 2); rig.drain(Long.MAX_VALUE); }));
        rig("an extreme engine with liquid oxygen", "extreme_combustion_engine", says("this is the most one engine makes").and(makes(32768, 32768)),
                rig -> rig.input(() -> GTMachines.FLUID_IMPORT_HATCH_4X[5]).dynamo(() -> GTMachines.ENERGY_OUTPUT_HATCH[6])
                        .each(() -> { rig.engine(GTMaterials.Oxygen.getFluid(FluidStorageKeys.LIQUID, 4), 1); rig.drain(Long.MAX_VALUE); }));

        rig("a boiler heating up", "bronze_large_boiler", says("still heating up"),
                rig -> rig.each(() -> { rig.fluid(new FluidStack(water, 1 << 20)); rig.items(new ItemStack(Items.COAL, 64)); rig.empty(); }));
        rig("a hot boiler with full output hatches", "bronze_large_boiler", says("throws steam away"),
                rig -> rig.hot().each(() -> { rig.fluid(new FluidStack(water, 1 << 20)); rig.items(new ItemStack(Items.COAL, 64)); }));
        rig("a hot boiler", "bronze_large_boiler", says("all the steam it can").and(makes(800, 800)),
                rig -> rig.hot().each(() -> { rig.fluid(new FluidStack(water, 1 << 20)); rig.items(new ItemStack(Items.COAL, 64)); rig.empty(); }));

        String mill = "large_maceration_tower";
        rig("a machine with everything", mill, says("the next overclock needs").and(says("no parallel control hatch")).and(status("Works 100% of the time")),
                rig -> rig.power(1).single().each(() -> { rig.ingots(64); rig.charge(Long.MAX_VALUE); rig.empty(); }));
        rig("a machine with too few ingredients", mill, says("It stands idle").and(report -> MultiblockShots.has(MultiblockShots.first(report), "Missing")),
                rig -> rig.power(3).each(() -> { if (tick % 60 == 0) rig.ingots(1); rig.charge(Long.MAX_VALUE); rig.empty(); }));
        rig("a machine with too little power", mill, says("Too little power comes in"),
                rig -> rig.each(() -> { rig.ingots(64); rig.charge(3); rig.empty(); }));
        rig("a machine with ingredients for few parallels", mill, says("of 4 recipes at once: there aren't enough ingredients"),
                rig -> rig.power(5).each(() -> { rig.ingots(2); rig.charge(Long.MAX_VALUE); rig.empty(); }));

        // GregTech overclocks past the voltage of a hatch with more amps, but only runs recipes up to that voltage.
        Predicate<MachineReport> starved = says("It stands idle").and(report -> MultiblockShots.has(MultiblockShots.first(report), "Missing"))
                .and(report -> !MultiblockShots.has(MultiblockShots.first(report), "power"));
        rig("a starved machine on a 4A IV hatch", mill, starved.and(uses(30720, 32768)),
                rig -> rig.energy(() -> GTMachines.ENERGY_INPUT_HATCH_4A[5]).single()
                        .each(() -> { if (tick % 100 == 0) rig.items(new ItemStack(IV_ITEM)); rig.charge(Long.MAX_VALUE); rig.empty(); }));
        rig("a starved machine on a 16A IV hatch", mill, starved.and(uses(122880, 131072)),
                rig -> rig.energy(() -> GTMachines.ENERGY_INPUT_HATCH_16A[5]).single()
                        .each(() -> { if (tick % 100 == 0) rig.items(new ItemStack(IV_ITEM)); rig.charge(Long.MAX_VALUE); rig.empty(); }));
        rig("a busy machine on a 4A IV hatch", mill, says("allow 32,768 EU/t, and the next overclock needs 131,072 EU/t (ZPM)")
                        .and(status("Works 100% of the time")),
                rig -> rig.energy(() -> GTMachines.ENERGY_INPUT_HATCH_4A[5]).single()
                        .each(() -> { rig.items(new ItemStack(IV_ITEM, 64)); rig.charge(Long.MAX_VALUE); rig.empty(); }));
        rig("a machine short of power on a 4A IV hatch", mill, says("Too little power comes in: 8,192 EU/t, and it uses 30,720 EU/t"),
                rig -> rig.energy(() -> GTMachines.ENERGY_INPUT_HATCH_4A[5]).single()
                        .each(() -> { rig.items(new ItemStack(IV_ITEM, 64)); rig.charge(8192); rig.empty(); }));
        rig("a LuV recipe on a 4A IV hatch", mill, report -> MultiblockShots.has(MultiblockShots.first(report), "Needs LuV power; the energy hatches allow IV")
                        && MultiblockShots.has(MultiblockShots.first(report), "amps"),
                rig -> rig.energy(() -> GTMachines.ENERGY_INPUT_HATCH_4A[5]).single().stopped()
                        .each(() -> { rig.items(new ItemStack(LUV_ITEM, 64)); rig.charge(Long.MAX_VALUE); }));
        rig("a turbine on a 4A dynamo hatch", steam, says("EV Rotor Holder").and(makes(1331, 1331)).and(allows("Dynamo hatch", "8,192 EU/t")),
                rig -> rig.hold(3).input(() -> GTMachines.FLUID_IMPORT_HATCH[4]).dynamo(() -> GTMachines.ENERGY_OUTPUT_HATCH_4A[4])
                        .each(() -> { rig.fluid(GTMaterials.Steam.getFluid(1 << 20)); rig.drain(Long.MAX_VALUE); }));
        rig("a turbine on a 16A dynamo hatch", steam, says("EV Rotor Holder").and(makes(1331, 1331)).and(allows("Dynamo hatch", "131,072 EU/t")),
                rig -> rig.hold(3).input(() -> GTMachines.FLUID_IMPORT_HATCH[4]).dynamo(() -> GTMachines.ENERGY_OUTPUT_HATCH_16A[5])
                        .each(() -> { rig.fluid(GTMaterials.Steam.getFluid(1 << 20)); rig.drain(Long.MAX_VALUE); }));
        rig("a turbine on a 16A dynamo hatch nothing is connected to", steam, says("Nothing takes power"),
                rig -> rig.hold(3).input(() -> GTMachines.FLUID_IMPORT_HATCH[4]).dynamo(() -> GTMachines.ENERGY_OUTPUT_HATCH_16A[6])
                        .each(() -> rig.fluid(GTMaterials.Steam.getFluid(1 << 20))));
        rig("a turbine on a 4A dynamo hatch that is too small", steam,
                says("sends out 8,192 EU/t at most, and the machine could make 10,649 EU/t. Use IV Dynamo Hatch"),
                rig -> rig.hold(6).input(() -> GTMachines.FLUID_IMPORT_HATCH[8]).dynamo(() -> GTMachines.ENERGY_OUTPUT_HATCH_4A[4])
                        .each(() -> { rig.fluid(GTMaterials.Steam.getFluid(1 << 20)); rig.drain(8192); }));
        rig("a turbine on a 16A dynamo hatch that is too small", steam,
                says("sends out 32,768 EU/t at most, and the machine could make 42,598 EU/t. Use LuV Dynamo Hatch"),
                rig -> rig.hold(8).input(() -> GTMachines.FLUID_IMPORT_HATCH[8]).dynamo(() -> GTMachines.ENERGY_OUTPUT_HATCH_16A[4])
                        .each(() -> { rig.fluid(GTMaterials.Steam.getFluid(1 << 20)); rig.drain(32768); }));
        rig("an engine with oxygen on a 16A dynamo hatch", engine, says("this is the most one engine makes").and(makes(6144, 6144))
                        .and(allows("Dynamo hatch", "32,768 EU/t")),
                rig -> rig.input(() -> GTMachines.FLUID_IMPORT_HATCH_4X[4]).dynamo(() -> GTMachines.ENERGY_OUTPUT_HATCH_16A[4])
                        .each(() -> { rig.engine(GTMaterials.Oxygen.getFluid(1), 1); rig.drain(Long.MAX_VALUE); }));

        // The other hatches that come in tiers.
        rig("a machine with a small parallel control hatch", mill, says("Master Parallel Control Hatch does up to 16"),
                rig -> rig.power(5).each(() -> { rig.ingots(64); rig.charge(Long.MAX_VALUE); rig.empty(); }));
        rig("a machine with a parallel control hatch set low", mill, says("is set to 2 recipes at once, and can do 4"),
                rig -> rig.power(5).each(() -> { rig.parallel(2); rig.ingots(64); rig.charge(Long.MAX_VALUE); rig.empty(); }));
        rig("a machine with a small input bus", mill, says("of 4 recipes at once: the input buses only hold enough Rabbit's Foot for 2"),
                rig -> rig.power(5).input(() -> GTMachines.ITEM_IMPORT_BUS[1])
                        .each(() -> { rig.fill(new ItemStack(BULKY_IN, 64)); rig.charge(Long.MAX_VALUE); rig.empty(); }));
        rig("a machine with a small output bus", mill, says("of 4 recipes at once: the output buses only have room for the products of 2"),
                rig -> rig.power(5).output(() -> GTMachines.ITEM_EXPORT_BUS[1])
                        .each(() -> { rig.items(new ItemStack(BULKY_OUT, 64)); rig.charge(Long.MAX_VALUE); rig.empty(); }));
        rig("a machine with a small input hatch", "large_chemical_bath",
                says("of 4 recipes at once: the input hatch only holds enough Water for 1").and(says("Use HV Input Hatch")),
                rig -> rig.power(5).input(() -> GTMachines.FLUID_IMPORT_HATCH[1])
                        .each(() -> { rig.items(new ItemStack(WET_IN, 64)); rig.fluid(new FluidStack(water, 1 << 20)); rig.charge(Long.MAX_VALUE); rig.empty(); }));
        rig("a machine with a small output hatch", "large_chemical_bath",
                says("of 4 recipes at once: the output hatch only has room for the Water of 1").and(says("Use HV Output Hatch")),
                rig -> rig.power(5).output(() -> GTMachines.FLUID_EXPORT_HATCH[1])
                        .each(() -> { rig.items(new ItemStack(WET_OUT, 64)); rig.charge(Long.MAX_VALUE); rig.empty(); }));
        rig("a boiler with a small output hatch", "tungstensteel_large_boiler", says("the output hatch is too small").and(says("Use MV Output Hatch")),
                rig -> rig.hot().output(() -> GTMachines.FLUID_EXPORT_HATCH[1])
                        .each(() -> { rig.fluid(new FluidStack(water, 1 << 20)); rig.items(new ItemStack(Items.COAL, 64)); rig.empty(); }));
        rig("an engine with oxygen on a 4A dynamo hatch", engine, says("this is the most one engine makes").and(makes(6144, 6144))
                        .and(allows("Dynamo hatch", "8,192 EU/t")),
                rig -> rig.input(() -> GTMachines.FLUID_IMPORT_HATCH_4X[4]).dynamo(() -> GTMachines.ENERGY_OUTPUT_HATCH_4A[4])
                        .each(() -> { rig.engine(GTMaterials.Oxygen.getFluid(1), 1); rig.drain(Long.MAX_VALUE); }));
    }

    private static Predicate<MachineReport> says(String text) {
        // GregTech colours the tiers in its names.
        return report -> report.problems().stream()
                .anyMatch(problem -> ChatFormatting.stripFormatting(problem.text().getString()).contains(text));
    }

    private static Predicate<MachineReport> uses(long power, long of) {
        return allows("Power used", String.format(java.util.Locale.ROOT, "%,d of %,d EU/t", power, of));
    }

    private static Predicate<MachineReport> allows(String part, String value) {
        return report -> report.limits().stream().anyMatch(limit -> limit.label().getString().equals(part)
                && limit.value().getString().equals(value));
    }

    /** Recipes GregTech has nothing simple like, for machines that are easy to build. */
    private static void addRecipes(ServerLevel level) {
        List<Recipe<?>> recipes = new ArrayList<>(level.getRecipeManager().getRecipes());
        FluidStack water = new FluidStack(Fluids.WATER, 10_000);
        ItemStack flint = new ItemStack(Items.FLINT);
        add(recipes, "iv", GTRecipeTypes.MACERATOR_RECIPES, GTValues.IV, new ItemStack(IV_ITEM), builder -> builder.outputItems(flint));
        add(recipes, "luv", GTRecipeTypes.MACERATOR_RECIPES, GTValues.LuV, new ItemStack(LUV_ITEM), builder -> builder.outputItems(flint));
        add(recipes, "bulky_in", GTRecipeTypes.MACERATOR_RECIPES, GTValues.LV, new ItemStack(BULKY_IN, 128), builder -> builder.outputItems(flint));
        add(recipes, "bulky_out", GTRecipeTypes.MACERATOR_RECIPES, GTValues.LV, new ItemStack(BULKY_OUT),
                builder -> builder.outputItems(new ItemStack(Items.FLINT, 128)));
        add(recipes, "wet_in", GTRecipeTypes.CHEMICAL_BATH_RECIPES, GTValues.LV, new ItemStack(WET_IN),
                builder -> builder.inputFluids(water).outputItems(flint));
        add(recipes, "wet_out", GTRecipeTypes.CHEMICAL_BATH_RECIPES, GTValues.LV, new ItemStack(WET_OUT), builder -> builder.outputFluids(water));
        level.getRecipeManager().replaceRecipes(recipes);
    }

    static void add(List<Recipe<?>> recipes, String name, GTRecipeType type, int tier, ItemStack input, Consumer<GTRecipeBuilder> rest) {
        GTRecipeBuilder builder = type.recipeBuilder(new ResourceLocation("frequencylens_shots", name)).inputItems(input)
                .EUt(GTValues.VA[tier]).duration(100);
        rest.accept(builder);
        GTRecipe recipe = builder.buildRawRecipe();
        if (recipes.stream().anyMatch(other -> other.getId().equals(recipe.getId()))) {
            return;
        }
        type.getLookup().addRecipe(recipe);
        recipes.add(recipe);
    }

    private static Predicate<MachineReport> status(String text) {
        return report -> report.status().getString().equals(text);
    }

    private static Predicate<MachineReport> makes(int makes, int of) {
        return report -> report.status().getString().startsWith(String.format(java.util.Locale.ROOT, "Makes %,d of %,d ", makes, of));
    }

    private void rig(String name, String definition, Predicate<MachineReport> expected, Consumer<Rig> setup) {
        Rig rig = new Rig(name, definition, expected);
        setup.accept(rig);
        rigs.add(rig);
    }

    private static final class Rig {
        final String name;
        final String definition;
        final Predicate<MachineReport> expected;
        final List<BlockPos> placed = new ArrayList<>();

        private int holder = -1;
        private boolean cold;
        private boolean hot;
        private boolean full;
        private boolean single;
        private boolean stopped;
        private int power = -1;
        private Supplier<MachineDefinition> energy;
        private Supplier<FluidStack> first = () -> FluidStack.EMPTY;
        private Supplier<MachineDefinition> input;
        private Supplier<MachineDefinition> output;
        private Supplier<MachineDefinition> dynamo;
        private Runnable each = () -> { };

        private ServerLevel level;
        BlockPos at;
        private MultiblockInspector.Observation observation;
        private int samples;
        MachineReport report;
        MachineReport later;
        MachineReport paused;
        volatile boolean done;
        /** Has more than a moment of work left, for a click that takes a tick or two to arrive. */
        volatile boolean working;

        Rig(String name, String definition, Predicate<MachineReport> expected) {
            this.name = name;
            this.definition = definition;
            this.expected = expected;
        }

        Rig hold(int tier) {
            holder = tier;
            return this;
        }

        Rig cold() {
            cold = true;
            return this;
        }

        Rig hot() {
            hot = true;
            return this;
        }

        /** Starts with full dynamo hatches. */
        Rig full() {
            full = true;
            return this;
        }

        /** Without a parallel control hatch. */
        Rig single() {
            single = true;
            return this;
        }

        /** Not expected to run at all. */
        Rig stopped() {
            stopped = true;
            return this;
        }

        Rig energy(Supplier<MachineDefinition> hatch) {
            energy = hatch;
            return this;
        }

        Rig power(int tier) {
            power = tier;
            return this;
        }

        Rig start(Supplier<FluidStack> fluid) {
            first = fluid;
            return this;
        }

        Rig input(Supplier<MachineDefinition> hatch) {
            input = hatch;
            return this;
        }

        Rig output(Supplier<MachineDefinition> hatch) {
            output = hatch;
            return this;
        }

        Rig dynamo(Supplier<MachineDefinition> hatch) {
            dynamo = hatch;
            return this;
        }

        Rig each(Runnable action) {
            each = action;
            return this;
        }

        void build(ServerLevel level, BlockPos corner) {
            this.level = level;
            MultiblockMachineDefinition machine = (MultiblockMachineDefinition) GTRegistries.MACHINES.get(
                    new ResourceLocation("gtceu", definition));
            BlockState[][][] shape = MultiblockShots.states(machine.getMatchingShapes().get(0));
            for (int x = 0; x < shape.length; x++) {
                for (int y = 0; y < shape[x].length; y++) {
                    for (int z = 0; z < shape[x][y].length; z++) {
                        BlockState state = shape[x][y][z];
                        if (state == null || state.isAir()) {
                            continue;
                        }
                        BlockPos pos = corner.offset(x, y, z);
                        level.setBlock(pos, state, Block.UPDATE_ALL);
                        placed.add(pos);
                        if (state.is(machine.getBlock())) {
                            at = pos;
                        }
                        MetaMachine part = MetaMachine.getMachine(level, pos);
                        if (part instanceof IMaintenanceMachine hatch) {
                            hatch.setMaintenanceProblems(IMaintenanceMachine.NO_PROBLEMS);
                        } else if (part instanceof RotorHolderPartMachine) {
                            replace(part, GTMachines.ROTOR_HOLDER[holder]);
                        } else if (part instanceof FluidHatchPartMachine hatch
                                && (hatch.tank.getHandlerIO() == IO.IN ? input : output) != null) {
                            replace(part, (hatch.tank.getHandlerIO() == IO.IN ? input : output).get());
                        } else if (part instanceof ItemBusPartMachine bus && definition.equals("large_maceration_tower")
                                && (bus.getInventory().getHandlerIO() == IO.IN ? input : output) != null) {
                            replace(part, (bus.getInventory().getHandlerIO() == IO.IN ? input : output).get());
                        } else if (part instanceof EnergyHatchPartMachine && dynamo != null) {
                            replace(part, dynamo.get());
                        } else if (part instanceof EnergyHatchPartMachine && energy != null) {
                            replace(part, energy.get());
                        } else if (part instanceof EnergyHatchPartMachine && power >= 0) {
                            replace(part, GTMachines.ENERGY_INPUT_HATCH[power]);
                        } else if (part instanceof IParallelHatch && single) {
                            level.setBlock(pos, GCYMBlocks.CASING_SECURE_MACERATION.getDefaultState(), Block.UPDATE_ALL);
                        }
                    }
                }
            }
        }

        private void replace(MetaMachine part, MachineDefinition with) {
            MultiblockShots.machine(level, part.getPos(), with, part.getFrontFacing());
        }

        private <T> List<T> parts(Class<T> type) {
            List<T> parts = new ArrayList<>();
            if (MetaMachine.getMachine(level, at) instanceof IMultiController controller) {
                for (IMultiPart part : controller.getParts()) {
                    if (type.isInstance(part)) {
                        parts.add(type.cast(part));
                    }
                }
            }
            return parts;
        }

        void prepare() {
            LOG.info("[shots] bottleneck: {} is {}", name,
                    MetaMachine.getMachine(level, at) instanceof IMultiController controller && controller.isFormed() ? "formed"
                            : MultiblockShots.describe(Multiblocks.inspector().inspectStructure(level, at, player())));
            for (RotorHolderPartMachine rotor : parts(RotorHolderPartMachine.class)) {
                ItemStack stack = GTItems.TURBINE_ROTOR.asStack();
                TurbineRotorBehaviour.getBehaviour(stack).setPartMaterial(stack, GTMaterials.Titanium);
                rotor.setRotorStack(stack);
                rotor.setRotorSpeed(cold ? 0 : rotor.getMaxRotorHolderSpeed());
            }
            if (full) {
                parts(EnergyHatchPartMachine.class).forEach(hatch ->
                        hatch.energyContainer.setEnergyStored(hatch.energyContainer.getEnergyCapacity()));
            }
            if (hot) {
                try {
                    var temperature = LargeBoilerMachine.class.getDeclaredField("currentTemperature");
                    temperature.setAccessible(true);
                    // GregTech only starts making steam while it still warms up.
                    LargeBoilerMachine boiler = (LargeBoilerMachine) MetaMachine.getMachine(level, at);
                    temperature.setInt(boiler, boiler.getMaxTemperature() - 20);
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
            }
            if (!first.get().isEmpty()) {
                fluid(first.get());
            }
        }

        private net.minecraft.server.level.ServerPlayer player() {
            return level.getServer().getPlayerList().getPlayers().get(0);
        }

        void feed() {
            each.run();
        }

        void watch() {
            var result = Multiblocks.inspector().inspectMachine(level, at, player());
            observation = result.observation();
            if (observation == null) {
                // Between two runs, or stopped: try again for a while.
                samples--;
                report = result.report();
                if (stopped || samples < -100) {
                    LOG.info("[shots] bottleneck: {} never ran: {}", name, result.message());
                    done = true;
                }
            }
        }

        void sample() {
            working = MetaMachine.getMachine(level, at) instanceof IRecipeLogicMachine works
                    && works.getRecipeLogic().isWorking() && works.getRecipeLogic().getProgress() <= 1;
            if (paused == null && energy != null && MetaMachine.getMachine(level, at) instanceof IRecipeLogicMachine works
                    && works.getRecipeLogic().isWaiting()) {
                paused = Multiblocks.inspector().inspectMachine(level, at, player()).report();
            }
            if (done || samples == 0 && observation == null) {
                return;
            }
            if (observation == null) {
                watch();
                return;
            }
            samples = Math.max(0, samples);
            if (!observation.sample()) {
                LOG.info("[shots] bottleneck: {} fell apart", name);
                done = true;
            } else if (++samples % 20 == 0) {
                MachineReport now = observation.report();
                if (samples > 200) {
                    // The screen may stay open for long: the answer must hold.
                    if (samples == LONG_WATCH) {
                        later = now;
                        done = true;
                    }
                    return;
                } else if (samples < 200) {
                    return;
                }
                report = now;
                for (FluidHatchPartMachine hatch : parts(FluidHatchPartMachine.class)) {
                    LOG.info("[shots] bottleneck: {} has {} {} {} of {}", name, hatch.tank.getHandlerIO(), hatch.tank.getTanks(),
                            hatch.tank.getStorages()[0].getFluid().getDisplayName().getString() + hatch.tank.getStorages()[0].getFluidAmount(),
                            hatch.tank.getStorages()[0].getCapacity());
                }
            }
        }

        // ---- feeding -----------------------------------------------------------------------------

        void fluid(FluidStack fluid) {
            for (FluidHatchPartMachine hatch : parts(FluidHatchPartMachine.class)) {
                if (hatch.tank.getHandlerIO() == IO.IN) {
                    hatch.tank.fillInternal(fluid.copy(), IFluidHandler.FluidAction.EXECUTE);
                }
            }
        }

        /** @param every the ticks between two doses of oxygen */
        void engine(FluidStack oxygen, int every) {
            fluid(GTMaterials.Lubricant.getFluid(1));
            fluid(GTMaterials.Diesel.getFluid(8000));
            if (oxygen != null && level.getServer().getTickCount() % every == 0) {
                fluid(oxygen);
            }
        }

        void items(ItemStack stack) {
            for (ItemBusPartMachine bus : parts(ItemBusPartMachine.class)) {
                if (bus.getInventory().getHandlerIO() == IO.IN) {
                    bus.getInventory().setStackInSlot(0, stack.copy());
                }
            }
        }

        /** Every slot of the input buses. */
        void fill(ItemStack stack) {
            for (ItemBusPartMachine bus : parts(ItemBusPartMachine.class)) {
                for (int slot = 0; slot < bus.getInventory().getSlots() && bus.getInventory().getHandlerIO() == IO.IN; slot++) {
                    bus.getInventory().setStackInSlot(slot, stack.copy());
                }
            }
        }

        void parallel(int count) {
            for (ParallelHatchPartMachine hatch : parts(ParallelHatchPartMachine.class)) {
                if (hatch.getCurrentParallel() != count) {
                    hatch.setCurrentParallel(count);
                }
            }
        }

        void ingots(int count) {
            items(ChemicalHelper.get(TagPrefix.ingot, GTMaterials.Iron, count));
        }

        /** Takes the products away. */
        void empty() {
            for (ItemBusPartMachine bus : parts(ItemBusPartMachine.class)) {
                if (bus.getInventory().getHandlerIO() == IO.OUT) {
                    for (int slot = 0; slot < bus.getInventory().getSlots(); slot++) {
                        bus.getInventory().setStackInSlot(slot, ItemStack.EMPTY);
                    }
                }
            }
            for (FluidHatchPartMachine hatch : parts(FluidHatchPartMachine.class)) {
                if (hatch.tank.getHandlerIO() == IO.OUT) {
                    hatch.tank.drainInternal(Integer.MAX_VALUE, IFluidHandler.FluidAction.EXECUTE);
                }
            }
        }

        void drain(long amount) {
            for (EnergyHatchPartMachine hatch : parts(EnergyHatchPartMachine.class)) {
                hatch.energyContainer.setEnergyStored(Math.max(0, hatch.energyContainer.getEnergyStored() - amount));
            }
        }

        void charge(long amount) {
            for (EnergyHatchPartMachine hatch : parts(EnergyHatchPartMachine.class)) {
                long room = hatch.energyContainer.getEnergyCapacity() - hatch.energyContainer.getEnergyStored();
                hatch.energyContainer.setEnergyStored(hatch.energyContainer.getEnergyStored() + Math.min(room, amount));
            }
        }

        void remove(ServerLevel level) {
            placed.forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS));
        }
    }
}
