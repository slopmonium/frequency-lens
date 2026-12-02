package net.blumonium.frequencylens;

import net.minecraftforge.common.ForgeConfigSpec;

public final class LensConfig {
    public static final ForgeConfigSpec CLIENT_SPEC;
    public static final ForgeConfigSpec.BooleanValue FILL_BOXES;

    public static final ForgeConfigSpec COMMON_SPEC;
    public static final ForgeConfigSpec.IntValue SCAN_CHUNKS_PER_TICK;
    public static final ForgeConfigSpec.IntValue FREQUENCY_REFRESH_TICKS;

    static {
        ForgeConfigSpec.Builder client = new ForgeConfigSpec.Builder();
        client.push("highlight");
        FILL_BOXES = client
                .comment("Draw a translucent fill inside each outline in addition to the edges.")
                .define("fillBoxes", true);
        client.pop();
        CLIENT_SPEC = client.build();

        ForgeConfigSpec.Builder common = new ForgeConfigSpec.Builder();
        common.push("scanning");
        SCAN_CHUNKS_PER_TICK = common
                .comment("How many loaded chunks a single lens scan examines per server tick.",
                        "Scans are spread over several ticks so they never stall the server.")
                .defineInRange("chunksPerTick", 32, 1, 1024);
        FREQUENCY_REFRESH_TICKS = common
                .comment("While a linked lens is held, how often (in ticks) its frequency highlight is refreshed.")
                .defineInRange("frequencyRefreshTicks", 40, 5, 1200);
        common.pop();
        COMMON_SPEC = common.build();
    }

    private LensConfig() {
    }
}
