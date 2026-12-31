package net.blumonium.frequencylens.line;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

/** A storage that is part of a line, and what it has held since the watch began. */
public final class LineBuffer {
    /** Looking through a storage with more slots than this takes long enough to do it less often. */
    private static final int LARGE = 64;
    private static final int LARGE_INTERVAL = 10;
    /** Something that is missing for less than this share of the time is always there, give or take a delivery. */
    private static final double SELDOM = 0.05;

    /** How to look into a storage. */
    public interface Contents {
        /** The number of slots. */
        int size();

        void read(BiConsumer<Stuff, Long> out);

        boolean hasRoom(Stuff stuff);

        /** What of it is in ender storage, that other places fill and empty too. */
        default void readShared(Consumer<Stuff> out) {
        }
    }

    private static final class Level {
        long first;
        long last;
        int present;
    }

    private final Contents contents;
    private final Map<Stuff, Level> levels = new HashMap<>();
    private final Set<Stuff> shared = new HashSet<>();
    private int ticks;
    private int samples;

    public LineBuffer(Contents contents) {
        this.contents = contents;
    }

    /** Called every tick. */
    void sample() {
        if (++ticks % (contents.size() > LARGE ? LARGE_INTERVAL : 1) == 0) {
            look();
        }
    }

    void look() {
        Map<Stuff, Long> now = new HashMap<>();
        contents.read((stuff, amount) -> now.merge(stuff, amount, Long::sum));
        contents.readShared(shared::add);
        levels.values().forEach(level -> level.last = 0);
        now.forEach((stuff, amount) -> {
            Level level = levels.computeIfAbsent(stuff, key -> new Level());
            if (samples == 0) {
                level.first = amount;
            }
            level.last = amount;
            level.present++;
        });
        samples++;
    }

    private long sum(Predicate<Stuff> which, ToLongFunction<Level> value) {
        long sum = 0;
        for (Map.Entry<Stuff, Level> entry : levels.entrySet()) {
            if (which.test(entry.getKey())) {
                sum += value.applyAsLong(entry.getValue());
            }
        }
        return sum;
    }

    public long amount(Predicate<Stuff> which) {
        return sum(which, level -> level.last);
    }

    /** What the amount has changed by since the watch began. */
    public long change(Predicate<Stuff> which) {
        return sum(which, level -> level.last - level.first);
    }

    /** Whether it has held any since the watch began. */
    public boolean hasHeld(Want want) {
        return levels.keySet().stream().anyMatch(want::accepts);
    }

    /** Whether there was some of it nearly all the time. */
    public boolean isStocked(Predicate<Stuff> which) {
        return samples > 0 && levels.entrySet().stream().anyMatch(entry -> which.test(entry.getKey())
                && entry.getValue().last > 0 && entry.getValue().present >= samples * (1 - SELDOM));
    }

    public boolean isEmpty() {
        return levels.values().stream().allMatch(level -> level.last == 0);
    }

    /** Whether not even more of what it holds fits in. One that is locked to something else refuses the rest without being full. */
    public boolean isFull() {
        return !isEmpty() && levels.entrySet().stream().noneMatch(entry -> entry.getValue().last > 0 && hasRoom(entry.getKey()));
    }

    public boolean hasRoom(Stuff stuff) {
        return contents.hasRoom(stuff);
    }

    /** Whether this kind of thing was seen in an ender storage. */
    public boolean isShared(Want want) {
        return shared.stream().anyMatch(want::accepts);
    }

    public Iterable<Stuff> kinds() {
        return levels.keySet();
    }
}
