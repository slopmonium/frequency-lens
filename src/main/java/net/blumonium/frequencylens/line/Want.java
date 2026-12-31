package net.blumonium.frequencylens.line;

import net.blumonium.frequencylens.multiblock.MachineReport.Icon;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import java.util.function.Predicate;

/**
 * Something a machine needs; more than one kind of item or fluid may do.
 *
 * @param fits what does, given as an {@code ItemStack} or a {@code FluidStack}
 */
public record Want(Icon icon, Component name, boolean fluid, Predicate<Object> fits) {
    public static Want of(Stuff stuff) {
        return new Want(stuff.icon(), stuff.name(), stuff.isFluid(), held -> stuff.equals(
                held instanceof FluidStack fluid ? Stuff.of(fluid) : Stuff.of((ItemStack) held)));
    }

    public boolean accepts(Stuff stuff) {
        return fluid == stuff.isFluid() && fits.test(stuff.stack());
    }
}
