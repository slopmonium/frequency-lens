package net.blumonium.frequencylens.shots;

import com.buuz135.functionalstorage.block.tile.DrawerTile;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.storage.QuantumTankMachine;
import net.minecraft.core.BlockPos;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.capability.IFluidHandler;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * The machines, storages and pipes of a platinum line. Every product goes into a locked drawer of its own, and from
 * there to the next machine. Hydrogen and hydrochloric acid that are left over go back to their tanks.
 */
final class Platline extends NamedLine {
    Platline(LineRig rig) {
        super(rig);
    }

    void build() {
        // ---- what comes in
        BlockPos ore = place("ore", 0, 0);
        rig.enderDrawer(ore, UUID.randomUUID().toString());
        rig.refill(ore, ChemicalHelper.get(TagPrefix.crushedPurified, GTMaterials.Chalcopyrite, 64));
        BlockPos nitric = tank("nitric acid", 6, 0, GTMaterials.NitricAcid);
        BlockPos hydrochloric = tank("hydrochloric acid", 14, 0, GTMaterials.HydrochloricAcid);
        BlockPos sulfuric = tank("sulfuric acid", 34, 0, GTMaterials.SulfuricAcid);
        BlockPos hydrogen = tank("hydrogen", 42, 0, GTMaterials.Hydrogen);
        BlockPos carbon = drawer("carbon", 50, 0, GTMaterials.Carbon);
        rig.refill(carbon, ChemicalHelper.get(TagPrefix.dust, GTMaterials.Carbon, 64));

        // ---- sludge and aqua regia
        BlockPos sludgeReactor = machine("sludge reactor", 0, 6, GTMachines.CHEMICAL_REACTOR[GTValues.HV]);
        BlockPos mixer = machine("aqua regia mixer", 10, 6, GTMachines.MIXER[GTValues.MV]);
        BlockPos sludge = drawer("sludge", 0, 12, GTMaterials.PlatinumGroupSludge);
        BlockPos copper = fluidDrawer("copper solution", 5, 12, GTMaterials.SulfuricCopperSolution, true);
        BlockPos regia = fluidDrawer("aqua regia", 10, 12, GTMaterials.AquaRegia, false);
        LineMultiblock centrifuge = multiblock("sludge centrifuge", 2, 18, "large_centrifuge", GTValues.IV);

        items(List.of(bottom(ore)), List.of(side(sludgeReactor)));
        items(List.of(east(sludgeReactor)), List.of(side(sludge)));
        fluids(List.of(south(sludgeReactor)), List.of(side(copper)));
        fluids(List.of(side(nitric)), List.of(top(sludgeReactor), side(mixer)));
        fluids(List.of(south(mixer)), List.of(side(regia)));
        items(List.of(side(sludge)), centrifuge.items(IO.IN));
        fluids(List.of(side(regia)), centrifuge.fluids(IO.IN).subList(0, 1));

        // ---- what the sludge falls apart into
        BlockPos rawPlatinum = drawer("raw platinum", 14, 24, GTMaterials.PlatinumRaw);
        BlockPos rawPalladium = drawer("raw palladium", 18, 24, GTMaterials.PalladiumRaw);
        BlockPos inert = drawer("inert mixture", 22, 24, GTMaterials.InertMetalMixture);
        BlockPos rarest = drawer("rarest mixture", 26, 24, GTMaterials.RarestMetalMixture);
        BlockPos residue = drawer("sludge residue", 30, 24, GTMaterials.PlatinumSludgeResidue);
        items(centrifuge.items(IO.OUT), List.of(side(rawPlatinum), side(rawPalladium), side(inert), side(rarest), side(residue)));

        // ---- platinum and palladium
        BlockPos platinumCell = machine("platinum electrolyzer", 14, 30, GTMachines.ELECTROLYZER[GTValues.HV]);
        BlockPos platinum = metal("Platinum", 14, 36, GTMaterials.Platinum);
        BlockPos chlorine = fluidDrawer("chlorine", 16, 36, GTMaterials.Chlorine, true);
        items(List.of(side(rawPlatinum)), List.of(side(platinumCell)));
        items(List.of(east(platinumCell)), List.of(side(platinum)));
        fluids(List.of(south(platinumCell)), List.of(side(chlorine)));

        BlockPos palladiumReactor = machine("palladium reactor", 20, 30, GTMachines.CHEMICAL_REACTOR[GTValues.HV]);
        BlockPos palladium = metal("Palladium", 20, 36, GTMaterials.Palladium);
        BlockPos ammonium = drawer("ammonium chloride", 22, 36, GTMaterials.AmmoniumChloride);
        items(List.of(side(rawPalladium)), List.of(side(palladiumReactor)));
        items(List.of(east(palladiumReactor)), List.of(side(palladium), side(ammonium)));

        // ---- ruthenium and rhodium
        LineMultiblock inertReactor = multiblock("inert reactor", 32, 6, "large_chemical_reactor", GTValues.EV);
        BlockPos sulfate = fluidDrawer("rhodium sulfate", 34, 14, GTMaterials.RhodiumSulfate, false);
        BlockPos rutheniumTetroxide = drawer("ruthenium tetroxide", 38, 14, GTMaterials.RutheniumTetroxide);
        items(List.of(side(inert)), inertReactor.items(IO.IN));
        fluids(List.of(side(sulfuric)), inertReactor.fluids(IO.IN));
        items(inertReactor.items(IO.OUT), List.of(side(rutheniumTetroxide)));
        BlockPos rhodiumCell = machine("rhodium electrolyzer", 34, 20, GTMachines.ELECTROLYZER[GTValues.MV]);
        BlockPos rhodium = metal("Rhodium", 34, 26, GTMaterials.Rhodium);
        BlockPos trioxide = fluidDrawer("sulfur trioxide", 36, 26, GTMaterials.SulfurTrioxide, true);
        BlockPos oxygen = fluidDrawer("oxygen", 38, 26, GTMaterials.Oxygen, true);
        fluids(List.of(side(sulfate)), List.of(side(rhodiumCell)));
        items(List.of(east(rhodiumCell)), List.of(side(rhodium)));
        fluids(List.of(south(rhodiumCell)), List.of(side(trioxide), side(oxygen)));
        BlockPos rutheniumReactor = machine("ruthenium reactor", 42, 20, GTMachines.CHEMICAL_REACTOR[GTValues.MV]);
        BlockPos ruthenium = metal("Ruthenium", 42, 26, GTMaterials.Ruthenium);
        BlockPos dioxide = fluidDrawer("carbon dioxide", 44, 26, GTMaterials.CarbonDioxide, true);
        items(List.of(side(rutheniumTetroxide)), List.of(side(rutheniumReactor)));
        items(List.of(side(carbon)), List.of(top(rutheniumReactor)));
        items(List.of(east(rutheniumReactor)), List.of(side(ruthenium)));
        fluids(List.of(south(rutheniumReactor)), List.of(side(dioxide)));

        // ---- osmium and iridium
        LineMultiblock rarestReactor = multiblock("rarest reactor", 50, 6, "large_chemical_reactor", GTValues.IV);
        BlockPos acidic = fluidDrawer("acidic osmium", 50, 14, GTMaterials.AcidicOsmiumSolution, false);
        BlockPos iridiumResidue = drawer("iridium residue", 56, 14, GTMaterials.IridiumMetalResidue);
        items(List.of(side(rarest)), rarestReactor.items(IO.IN));
        items(rarestReactor.items(IO.OUT), List.of(side(iridiumResidue)));
        LineMultiblock tower = multiblock("distillation tower", 48, 32, "distillation_tower", GTValues.HV);
        BlockPos osmiumTetroxide = drawer("osmium tetroxide", 46, 38, GTMaterials.OsmiumTetroxide);
        BlockPos water = fluidDrawer("water", 54, 38, GTMaterials.Water, true);
        fluids(List.of(side(acidic)), tower.fluids(IO.IN));
        items(tower.items(IO.OUT), List.of(side(osmiumTetroxide)));
        BlockPos osmiumReactor = machine("osmium reactor", 46, 44, GTMachines.CHEMICAL_REACTOR[GTValues.HV]);
        BlockPos osmium = metal("Osmium", 46, 50, GTMaterials.Osmium);
        items(List.of(side(osmiumTetroxide)), List.of(side(osmiumReactor)));
        items(List.of(east(osmiumReactor)), List.of(side(osmium)));
        BlockPos residueCentrifuge = machine("iridium centrifuge", 58, 20, GTMachines.CENTRIFUGE[GTValues.HV]);
        BlockPos iridiumChloride = drawer("iridium chloride", 58, 26, GTMaterials.IridiumChloride);
        BlockPos iridiumReactor = machine("iridium reactor", 58, 32, GTMachines.CHEMICAL_REACTOR[GTValues.HV]);
        BlockPos iridium = metal("Iridium", 58, 38, GTMaterials.Iridium);
        items(List.of(side(iridiumResidue)), List.of(side(residueCentrifuge)));
        items(List.of(east(residueCentrifuge)), List.of(side(iridiumChloride), side(residue)));
        items(List.of(side(iridiumChloride)), List.of(side(iridiumReactor)));
        items(List.of(east(iridiumReactor)), List.of(side(iridium)));

        // ---- acid and hydrogen go around
        fluids(List.of(side(hydrochloric)), concat(List.of(top(mixer), top(palladiumReactor)), rarestReactor.fluids(IO.IN)));
        fluids(List.of(south(iridiumReactor)), List.of(side(hydrochloric)));
        fluids(tower.fluids(IO.OUT), List.of(side(water), side(hydrochloric)));
        fluids(List.of(side(hydrogen)), List.of(top(osmiumReactor), top(iridiumReactor)));
        fluids(inertReactor.fluids(IO.OUT), List.of(side(sulfate), side(hydrogen)));
        fluids(rarestReactor.fluids(IO.OUT), List.of(side(acidic), side(hydrogen)));
        fluids(List.of(south(osmiumReactor)), List.of(side(water)));
        rig.layPipes();
        rig.last(() -> {
            ((QuantumTankMachine) MetaMachine.getMachine(rig.level, hydrogen)).setAllowInputFromOutputSideFluids(true);
            takeOnOutputSide(true);
        });
    }

    /** From EV to IV, which makes it work four times as fast. */
    void upgradeInertReactor() {
        upgradeEnergy("inert reactor", GTValues.IV);
    }

    /** A super tank takes nothing on its output side, unless that is allowed. The distillation tower's acid ends there. */
    void takeOnOutputSide(boolean takes) {
        BlockPos tank = places.get("hydrochloric acid");
        ((QuantumTankMachine) MetaMachine.getMachine(rig.level, tank)).setAllowInputFromOutputSideFluids(takes);
        rig.refreshPipes(tank);
    }

    private LineMultiblock multiblock(String name, int x, int z, String id, int voltage) {
        return multiblock(name, x, z, id, voltage, part ->
                part instanceof FluidHatchPartMachine hatch && hatch.tank.getHandlerIO() == IO.OUT && id.equals("large_chemical_reactor")
                        ? GTMachines.FLUID_EXPORT_HATCH_4X[GTValues.EV]
                        : part instanceof ItemBusPartMachine bus ? (bus.getInventory().getHandlerIO() == IO.IN ? GTMachines.ITEM_IMPORT_BUS
                        : GTMachines.ITEM_EXPORT_BUS)[GTValues.HV] : null);
    }

    /** Both reactors that make hydrogen. */
    private Stream<LineMultiblock> hydrogenMakers() {
        return multiblocks.stream().filter(multiblock -> multiblock.controller.equals(machines.get("inert reactor"))
                || multiblock.controller.equals(machines.get("rarest reactor")));
    }

    void blockHydrogenMakers() {
        hydrogenMakers().forEach(multiblock -> {
            multiblock.blockOutputs(GTMaterials.Hydrogen.getFluid());
            multiblock.setRunning(true);
        });
    }

    /** A mistake that is easy to make: the hydrogen left over then has nowhere to go. */
    void fillHydrogen() {
        // What uses hydrogen has to run dry first, or it would go on making room for a while.
        hydrogenMakers().forEach(multiblock -> multiblock.setRunning(false));
        tankLevels.put("hydrogen", Integer.MAX_VALUE);
    }

    void relieveHydrogen() {
        tankLevels.remove("hydrogen");
        rig.level.getBlockEntity(places.get("hydrogen")).getCapability(ForgeCapabilities.FLUID_HANDLER).ifPresent(tank ->
                tank.drain(tank.getFluidInTank(0).getAmount() - TANK_LEVEL, IFluidHandler.FluidAction.EXECUTE));
    }

    /** So it doesn't take hours until the hatches are full. */
    int fillOutputs(Material fluid) {
        return multiblocks.stream().mapToInt(multiblock -> multiblock.fillOutputs(fluid.getFluid())).sum();
    }

    void useChlorineAgain() {
        rig.drainAgain(places.get("chlorine"));
    }

    void stopUsingChlorine() {
        rig.stopDraining(places.get("chlorine"));
    }

    /** How much there is of each metal. */
    Map<String, Long> made() {
        Map<String, Long> made = new LinkedHashMap<>();
        for (String metal : List.of("Platinum", "Palladium", "Rhodium", "Ruthenium", "Osmium", "Iridium")) {
            made.put(metal, (long) ((DrawerTile) rig.level.getBlockEntity(places.get(metal))).getHandler().getStackInSlot(0).getCount());
        }
        return made;
    }
}
