package net.blumonium.frequencylens.line;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

/** How much of each kind of thing went through a place since the watch began: items, or millibuckets. */
public final class Tally {
    private final Map<Stuff, Long> amounts = new HashMap<>();

    void add(Stuff stuff, long amount) {
        amounts.merge(stuff, amount, Long::sum);
    }

    public long of(Predicate<Stuff> which) {
        long sum = 0;
        for (Map.Entry<Stuff, Long> entry : amounts.entrySet()) {
            if (which.test(entry.getKey())) {
                sum += entry.getValue();
            }
        }
        return sum;
    }

    public Map<Stuff, Long> amounts() {
        return Collections.unmodifiableMap(amounts);
    }
}
