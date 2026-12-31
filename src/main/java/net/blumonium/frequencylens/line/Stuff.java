package net.blumonium.frequencylens.line;

import net.blumonium.frequencylens.multiblock.MachineReport.Icon;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import java.util.Objects;

/** A kind of item or fluid, whatever the amount. */
public final class Stuff {
    /** An {@link ItemStack} or a {@link FluidStack}, of 1. */
    private final Object stack;
    private final int hash;

    private Stuff(Object stack, int hash) {
        this.stack = stack;
        this.hash = hash;
    }

    public static Stuff of(ItemStack stack) {
        ItemStack one = stack.copyWithCount(1);
        return new Stuff(one, Objects.hash(one.getItem(), one.getTag()));
    }

    public static Stuff of(FluidStack stack) {
        FluidStack one = new FluidStack(stack, 1);
        return new Stuff(one, Objects.hash(one.getFluid(), one.getTag()));
    }

    /** An {@link ItemStack} or a {@link FluidStack}. Not to be changed. */
    public Object stack() {
        return stack;
    }

    public boolean isFluid() {
        return stack instanceof FluidStack;
    }

    public Icon icon() {
        return stack instanceof FluidStack fluid ? Icon.of(new FluidStack(fluid, 1000)) : Icon.of((ItemStack) stack);
    }

    public Component name() {
        return stack instanceof FluidStack fluid ? fluid.getDisplayName() : ((ItemStack) stack).getHoverName();
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof Stuff stuff) || hash != stuff.hash) {
            return false;
        }
        if (stack instanceof FluidStack fluid) {
            return stuff.stack instanceof FluidStack its && fluid.isFluidEqual(its);
        }
        return stuff.stack instanceof ItemStack its && ItemStack.isSameItemSameTags((ItemStack) stack, its);
    }

    @Override
    public int hashCode() {
        return hash;
    }

    @Override
    public String toString() {
        return name().getString();
    }
}
