package net.blumonium.frequencylens.multiblock;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import java.util.List;

/**
 * Why a formed multiblock isn't running, or what keeps a running one from doing more.
 *
 * @param icon     the controller
 * @param name     the multiblock's name
 * @param status   one line on what the machine is doing
 * @param problems what is wrong with the machine itself, whatever the recipe
 * @param recipes  the recipes closest to what its hatches hold, best first
 * @param hint     shown in place of the recipes when there are none
 * @param limits   for a machine that was watched while it ran, what each part of it allows; otherwise empty
 */
public record MachineReport(ItemStack icon, Component name, Component status, List<Problem> problems,
                            List<RecipeMatch> recipes, Component hint, List<Limit> limits) {

    /** A report on a machine that isn't running. */
    public MachineReport(ItemStack icon, Component name, Component status, List<Problem> problems,
                         List<RecipeMatch> recipes, Component hint) {
        this(icon, name, status, problems, recipes, hint, List.of());
    }

    public enum SlotState {
        /** Present in full, or there is room for it. */
        OK,
        /** Some of it is there. */
        SHORT,
        /** None of it is there, or there is no room for it. */
        MISSING;

        private static final SlotState[] VALUES = values();
    }

    /** An item or fluid to draw; {@code items} holds every item a slot accepts, to cycle through. */
    public record Icon(List<ItemStack> items, FluidStack fluid) {
        public static final Icon NONE = new Icon(List.of(), FluidStack.EMPTY);

        public static Icon of(ItemStack stack) {
            return new Icon(List.of(stack), FluidStack.EMPTY);
        }

        public static Icon of(FluidStack stack) {
            return new Icon(List.of(), stack);
        }

        public boolean isEmpty() {
            return items.isEmpty() && fluid.isEmpty();
        }

        public void write(FriendlyByteBuf buf) {
            buf.writeCollection(items, FriendlyByteBuf::writeItem);
            buf.writeFluidStack(fluid);
        }

        public static Icon read(FriendlyByteBuf buf) {
            return new Icon(buf.readList(FriendlyByteBuf::readItem), buf.readFluidStack());
        }
    }

    /** Something to fix, with the item or fluid it is about when there is one. */
    public record Problem(Icon icon, Component text) {
        public static Problem of(Component text) {
            return new Problem(Icon.NONE, text);
        }

        public void write(FriendlyByteBuf buf) {
            icon.write(buf);
            buf.writeComponent(text);
        }

        public static Problem read(FriendlyByteBuf buf) {
            return new Problem(Icon.read(buf), buf.readComponent());
        }
    }

    /**
     * How much one part of a running machine allows.
     *
     * @param state MISSING for the part that holds the machine back, SHORT for one that would be next
     */
    public record Limit(Icon icon, Component label, Component value, SlotState state) {
        void write(FriendlyByteBuf buf) {
            icon.write(buf);
            buf.writeComponent(label);
            buf.writeComponent(value);
            buf.writeByte(state.ordinal());
        }

        static Limit read(FriendlyByteBuf buf) {
            return new Limit(Icon.read(buf), buf.readComponent(), buf.readComponent(), readState(buf));
        }
    }

    private static SlotState readState(FriendlyByteBuf buf) {
        return SlotState.VALUES[Math.floorMod(buf.readByte(), SlotState.VALUES.length)];
    }

    /**
     * One ingredient or product of a recipe.
     *
     * @param need     how much the recipe uses or makes
     * @param have     how much of an ingredient the machine holds (0 for products)
     * @param consumed false for a mould or circuit the recipe keeps
     * @param perTick  whether {@code need} is per tick
     * @param chance   for products made only sometimes, the chance in percent; otherwise 100
     */
    public record Slot(Icon icon, long need, long have, SlotState state, boolean consumed, boolean perTick,
                       float chance) {
        void write(FriendlyByteBuf buf) {
            icon.write(buf);
            buf.writeVarLong(need);
            buf.writeVarLong(have);
            buf.writeByte(state.ordinal());
            buf.writeBoolean(consumed);
            buf.writeBoolean(perTick);
            buf.writeFloat(chance);
        }

        static Slot read(FriendlyByteBuf buf) {
            return new Slot(Icon.read(buf), buf.readVarLong(), buf.readVarLong(),
                    readState(buf), buf.readBoolean(),
                    buf.readBoolean(), buf.readFloat());
        }
    }

    /** A recipe the machine could be meant to run, and everything it lacks for it. */
    public record RecipeMatch(Component title, Component details, List<Slot> inputs, List<Slot> outputs,
                              List<Problem> problems) {
        void write(FriendlyByteBuf buf) {
            buf.writeComponent(title);
            buf.writeComponent(details);
            buf.writeCollection(inputs, (b, s) -> s.write(b));
            buf.writeCollection(outputs, (b, s) -> s.write(b));
            buf.writeCollection(problems, (b, p) -> p.write(b));
        }

        static RecipeMatch read(FriendlyByteBuf buf) {
            return new RecipeMatch(buf.readComponent(), buf.readComponent(), buf.readList(Slot::read),
                    buf.readList(Slot::read), buf.readList(Problem::read));
        }
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeItem(icon);
        buf.writeComponent(name);
        buf.writeComponent(status);
        buf.writeCollection(problems, (b, p) -> p.write(b));
        buf.writeCollection(recipes, (b, r) -> r.write(b));
        buf.writeComponent(hint);
        buf.writeCollection(limits, (b, l) -> l.write(b));
    }

    public static MachineReport read(FriendlyByteBuf buf) {
        return new MachineReport(buf.readItem(), buf.readComponent(), buf.readComponent(),
                buf.readList(Problem::read), buf.readList(RecipeMatch::read), buf.readComponent(),
                buf.readList(Limit::read));
    }
}
