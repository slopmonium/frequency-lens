package net.blumonium.frequencylens.line;

import net.blumonium.frequencylens.multiblock.MachineReport.Icon;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import java.util.List;
import java.util.function.Predicate;

import static net.blumonium.frequencylens.line.LineTexts.text;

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

    /** When any one of several would do; items and fluids don't mix, so the first decides which of the two it is. */
    public static Want anyOf(List<Want> wants) {
        Want first = wants.get(0);
        List<Want> alike = wants.stream().filter(want -> want.fluid == first.fluid).toList();
        boolean same = alike.stream().map(want -> want.name.getString()).distinct().count() == 1;
        return new Want(first.icon, same ? first.name : text("any_of", first.name), first.fluid,
                held -> alike.stream().anyMatch(want -> want.fits.test(held)));
    }

    public boolean accepts(Stuff stuff) {
        return fluid == stuff.isFluid() && fits.test(stuff.stack());
    }
}
