package net.blumonium.frequencylens.scan;

import com.buuz135.functionalstorage.block.tile.EnderDrawerTile;
import net.blumonium.frequencylens.network.HighlightChannel;
import net.blumonium.frequencylens.network.HighlightDrawersPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * An incremental scan over the loaded chunks around a player. Each call to {@link #step} looks at a
 * bounded number of chunks, so a search is spread over several server ticks instead of stalling one.
 * Block entities are only ever touched on the server thread. Chunks are never loaded or generated.
 */
public final class ScanJob {
    /** Decides whether a drawer belongs in the results. */
    @FunctionalInterface
    public interface Matcher {
        boolean matches(EnderDrawerTile drawer, String frequency);
    }

    private final HighlightChannel channel;
    private final String key;
    private final ResourceKey<Level> dimension;
    private final Matcher matcher;
    private final int centerX;
    private final int centerZ;
    private final int radius;
    private final int side;
    private final int total;
    private int cursor;

    private final List<BlockPos> found = new ArrayList<>();
    private final Set<String> frequencies = new HashSet<>();

    public ScanJob(HighlightChannel channel, String key, ResourceKey<Level> dimension, BlockPos center,
                   int chunkRadius, Matcher matcher) {
        this.channel = channel;
        this.key = key;
        this.dimension = dimension;
        this.matcher = matcher;
        ChunkPos chunk = new ChunkPos(center);
        this.centerX = chunk.x;
        this.centerZ = chunk.z;
        this.radius = chunkRadius;
        this.side = chunkRadius * 2 + 1;
        this.total = side * side;
    }

    public HighlightChannel channel() {
        return channel;
    }

    public String key() {
        return key;
    }

    public ResourceKey<Level> dimension() {
        return dimension;
    }

    /** Scans up to {@code chunkBudget} more chunks. Returns true once the scan is complete. */
    public boolean step(ServerLevel level, int chunkBudget) {
        int end = Math.min(total, cursor + Math.max(1, chunkBudget));
        while (cursor < end) {
            int dx = cursor % side - radius;
            int dz = cursor / side - radius;
            cursor++;
            LevelChunk chunk = level.getChunkSource().getChunkNow(centerX + dx, centerZ + dz);
            if (chunk == null) {
                continue;
            }
            for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                if (!(blockEntity instanceof EnderDrawerTile drawer) || blockEntity.isRemoved()) {
                    continue;
                }
                String frequency = drawer.getFrequency();
                if (frequency == null || frequency.isEmpty() || !matcher.matches(drawer, frequency)) {
                    continue;
                }
                found.add(blockEntity.getBlockPos().immutable());
                frequencies.add(frequency);
                if (found.size() >= HighlightDrawersPacket.MAX_POSITIONS) {
                    cursor = total;
                    break;
                }
            }
        }
        return cursor >= total;
    }

    public HighlightDrawersPacket result() {
        return new HighlightDrawersPacket(channel, HighlightDrawersPacket.Status.RESULT, key,
                frequencies.size(), List.copyOf(found));
    }

    public int foundCount() {
        return found.size();
    }

    public int frequencyCount() {
        return frequencies.size();
    }
}
