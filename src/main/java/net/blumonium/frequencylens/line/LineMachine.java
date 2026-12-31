package net.blumonium.frequencylens.line;

import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.List;

/** A machine that is part of a line, and what is known about it since the watch began. */
public interface LineMachine {
    /** Called at the end of every tick. False when the machine is gone. */
    boolean sample();

    Times times();

    /** What it waited for, the longest first. */
    List<Lack> lacks();

    /** The product it most often has no room for. */
    @Nullable
    Stuff stuck();

    /** Why it stands still for a reason that isn't one of those in {@link Times}, if known. */
    @Nullable
    Component otherReason();

    /** What the recipes it was seen with use up. */
    Collection<Want> needs();

    /** Whether it uses something up, or would if it got to it: any of its recipes counts, also those it wasn't seen with. */
    boolean couldUse(Stuff stuff);

    /** What those recipes make. */
    Collection<Stuff> products();

    /** What each of those recipes is for: the first thing it makes. The rest are by-products. */
    Collection<Stuff> mainProducts();

    /** Whether there was some of a product in it nearly all the time, so it isn't taken out fast enough. */
    boolean backsUp(Want product);

    /** How it could be made to do more, if known. */
    @Nullable
    Component advice();

    /** How many ticks it spent on what; each tick counts once. */
    record Times(int worked, int starved, int blocked, int powerless, int off, int unformed, int other) {
        public int total() {
            return worked + starved + blocked + powerless + off + unformed + other;
        }

        Times plus(Times more) {
            return new Times(worked + more.worked, starved + more.starved, blocked + more.blocked, powerless + more.powerless,
                    off + more.off, unformed + more.unformed, other + more.other);
        }

        /** The share of the time it didn't work. */
        public double lost() {
            return share(total() - worked);
        }

        public double share(int ticks) {
            return total() == 0 ? 0 : (double) ticks / total();
        }
    }

    record Lack(Want want, int ticks) {
    }
}
