package net.blumonium.frequencylens.line;

import net.blumonium.frequencylens.multiblock.MachineReport.Icon;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/** How a line's numbers and names are written. */
final class LineTexts {
    private LineTexts() {
    }

    static Icon icon(LineNode node) {
        return node.icon.isEmpty() ? Icon.NONE : Icon.of(node.icon);
    }

    /** "3 × Macerator" */
    static Component times(int count, Component name) {
        return count == 1 ? name : Component.translatable("frequencylens.amount.item", count, name);
    }

    /** What moving {@code amount} in so many seconds comes to. */
    static Component rate(long amount, double seconds, boolean fluid) {
        return amount == 0 ? text("rate.none") : perSecond(amount / seconds, fluid);
    }

    /** Slow ones are easier to read by the minute. */
    static Component perSecond(double amount, boolean fluid) {
        String unit = fluid ? " mB" : "";
        return amount < 1 ? text("rate.minute", decimal(amount * 60) + unit) : text("rate.second", decimal(amount) + unit);
    }

    private static String decimal(double value) {
        String text = String.format(Locale.ROOT, value < 100 ? "%,.1f" : "%,.0f", value);
        return text.endsWith(".0") ? text.substring(0, text.length() - 2) : text;
    }

    static String amount(long amount, boolean fluid) {
        return String.format(Locale.ROOT, "%,d", amount) + (fluid ? " mB" : "");
    }

    static String percent(double share) {
        return Math.round(share * 100) + "%";
    }

    static Component time(double seconds) {
        return seconds < 60 ? Component.translatable("frequencylens.machine.seconds", Math.max(1, Math.round(seconds)))
                : Component.translatable("frequencylens.machine.minutes", Math.round(seconds / 60));
    }

    static Component text(String key, Object... args) {
        return Component.translatable("frequencylens.line." + key, args);
    }
}
