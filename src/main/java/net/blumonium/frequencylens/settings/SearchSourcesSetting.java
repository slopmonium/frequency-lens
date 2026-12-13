package net.blumonium.frequencylens.settings;

import net.blumonium.frequencylens.item.LensData;
import net.blumonium.frequencylens.menu.LensMenu;
import net.blumonium.frequencylens.scan.ScanManager;
import net.blumonium.frequencylens.scan.SourceType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Which storage kinds item and fluid searches look in: a {@link SourceType} bit mask. */
public final class SearchSourcesSetting implements LensSetting {
    public static final SearchSourcesSetting INSTANCE = new SearchSourcesSetting();

    private SearchSourcesSetting() {
    }

    @Override
    public String id() {
        return "search_in";
    }

    @Override
    public int read(ItemStack lens) {
        return LensData.enabledSources(lens);
    }

    @Override
    public int sanitize(int value) {
        return value & SourceType.searchableMask();
    }

    @Override
    public void write(ItemStack lens, int value) {
        for (SourceType type : SourceType.searchable()) {
            LensData.setSourceEnabled(lens, type, (value & type.bit()) != 0);
        }
    }

    @Override
    public void onChanged(ServerPlayer player, LensMenu menu) {
        ScanManager.restartSearch(player, menu.getFilter() != null);
    }

    /** {@code value} with {@code type} switched on or off. */
    public static int toggled(int value, SourceType type) {
        return value ^ type.bit();
    }

    public static boolean isSearched(int value, SourceType type) {
        return (value & type.bit()) != 0;
    }
}
