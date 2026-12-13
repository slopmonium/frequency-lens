package net.blumonium.frequencylens.client.settings;

import net.blumonium.frequencylens.FrequencyLens;
import net.blumonium.frequencylens.settings.LensSetting;
import net.blumonium.frequencylens.settings.LensSettings;
import net.blumonium.frequencylens.settings.SearchSourcesSetting;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** The row that edits each {@link LensSetting}. A new setting needs an entry here. */
final class SettingRows {
    private static final Map<LensSetting, Supplier<SettingRow>> ROWS = Map.of(
            SearchSourcesSetting.INSTANCE, SourceTogglesRow::new);

    private SettingRows() {
    }

    /** One row per available setting, in {@link LensSettings#ALL} order. */
    static List<SettingRow> create() {
        List<SettingRow> rows = new ArrayList<>();
        for (LensSetting setting : LensSettings.ALL) {
            if (!setting.isAvailable()) {
                continue;
            }
            Supplier<SettingRow> row = ROWS.get(setting);
            if (row == null) {
                FrequencyLens.LOGGER.warn("No settings row for lens setting '{}'", setting.id());
            } else {
                rows.add(row.get());
            }
        }
        return rows;
    }
}
