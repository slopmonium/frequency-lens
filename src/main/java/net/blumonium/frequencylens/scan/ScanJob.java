package net.blumonium.frequencylens.scan;

import net.blumonium.frequencylens.network.HighlightChannel;
import net.blumonium.frequencylens.network.HighlightPacket;
import net.blumonium.frequencylens.network.HighlightTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * An incremental scan over the loaded chunks around a player. Each call to {@link #step} looks at a
 * bounded number of chunks, so a search is spread over several server ticks instead of stalling one.
 * Block entities are only ever touched on the server thread. Chunks are never loaded or generated.
 */
public final class ScanJob {
    private final HighlightChannel channel;
    private final String key;
    private final ResourceKey<Level> dimension;
    private final Predicate<Candidate> matcher;
    private final int centerX;
    private final int centerZ;
    private final int radius;
    private final int side;
    private final int total;
    private int cursor;

    private final List<HighlightTarget> found = new ArrayList<>();
    /** Frequency key to its group index, in the order they were first found. */
    private final Map<String, Integer> groups = new LinkedHashMap<>();

    public ScanJob(HighlightChannel channel, String key, ResourceKey<Level> dimension, BlockPos center,
                   int chunkRadius, Predicate<Candidate> matcher) {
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
                if (blockEntity.isRemoved()) {
                    continue;
                }
                Sources.collect(blockEntity, this::offer);
                if (found.size() >= HighlightPacket.MAX_TARGETS) {
                    cursor = total;
                    break;
                }
            }
        }
        return cursor >= total;
    }

    private void offer(Candidate candidate) {
        if (found.size() < HighlightPacket.MAX_TARGETS && matcher.test(candidate)) {
            int group = groups.computeIfAbsent(candidate.frequency(), f -> groups.size());
            found.add(new HighlightTarget(candidate.pos(), candidate.face(), group));
        }
    }

    public HighlightPacket result() {
        return new HighlightPacket(channel, HighlightPacket.Status.RESULT, key, List.copyOf(groups.keySet()),
                List.copyOf(found));
    }

    public int foundCount() {
        return found.size();
    }

    /** Real frequencies among the results (normal drawers, grouped together, don't count). */
    public int frequencyCount() {
        return Frequencies.countFrequencies(groups.keySet());
    }
}
