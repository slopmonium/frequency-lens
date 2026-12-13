package net.blumonium.frequencylens.settings;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Every lens setting, in the order the settings screen lists them. */
public final class LensSettings {
    /** Draw a line from the player's feet to every highlighted storage. */
    public static final BooleanSetting TRACERS = new BooleanSetting("tracers", false);

    public static final List<LensSetting> ALL = List.of(
            SearchSourcesSetting.INSTANCE,
            TRACERS);

    private LensSettings() {
    }

    @Nullable
    public static LensSetting byId(String id) {
        for (LensSetting setting : ALL) {
            if (setting.id().equals(id)) {
                return setting;
            }
        }
        return null;
    }

    public static int indexOf(LensSetting setting) {
        return ALL.indexOf(setting);
    }
}
