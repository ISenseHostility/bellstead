package com.isensehostility.bellstead.village;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.stream.LongStream;

import com.mojang.serialization.Codec;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

/**
 * Where in a village players have built or dug, seen from above. Villagers put no houses there. A house shows by itself,
 * but a lawn or a levelled plot looks just like any other piece of land.
 */
final class PlayerGround {
    /** One bit for each column of a chunk. */
    private static final int LONGS_PER_CHUNK = 4;

    /** The position of each chunk, followed by its columns. */
    static final Codec<PlayerGround> CODEC = Codec.LONG_STREAM.xmap(PlayerGround::new, PlayerGround::write);

    private final Long2ObjectMap<long[]> chunks = new Long2ObjectOpenHashMap<>();

    PlayerGround() {
    }

    private PlayerGround(LongStream saved) {
        long[] values = saved.toArray();
        for (int i = 0; i + LONGS_PER_CHUNK < values.length; i += 1 + LONGS_PER_CHUNK) {
            long[] columns = new long[LONGS_PER_CHUNK];
            System.arraycopy(values, i + 1, columns, 0, LONGS_PER_CHUNK);
            chunks.put(values[i], columns);
        }
    }

    private LongStream write() {
        List<LongStream> parts = new ArrayList<>();
        chunks.long2ObjectEntrySet().forEach(entry -> parts.add(LongStream.concat(LongStream.of(entry.getLongKey()), LongStream.of(entry.getValue()))));
        return parts.stream().flatMapToLong(part -> part);
    }

    private static long chunkOf(int x, int z) {
        return (x >> 4) & 0xFFFFFFFFL | ((z >> 4) & 0xFFFFFFFFL) << 32;
    }

    private static int bit(int x, int z) {
        return (z & 15) << 4 | x & 15;
    }

    /** Returns false if it was marked already. */
    boolean mark(BlockPos pos) {
        long[] columns = chunks.computeIfAbsent(chunkOf(pos.getX(), pos.getZ()), key -> new long[LONGS_PER_CHUNK]);
        int bit = bit(pos.getX(), pos.getZ());
        long before = columns[bit >> 6];
        columns[bit >> 6] |= 1L << bit;
        return columns[bit >> 6] != before;
    }

    boolean isMarked(int x, int z) {
        long[] columns = chunks.get(chunkOf(x, z));
        int bit = bit(x, z);
        return columns != null && (columns[bit >> 6] >>> bit & 1) != 0;
    }

    void clear() {
        chunks.clear();
    }

    boolean isEmpty() {
        return chunks.isEmpty();
    }

    void forEach(BiConsumer<Integer, Integer> action) {
        chunks.long2ObjectEntrySet().forEach(entry -> {
            int minX = ChunkPos.getX(entry.getLongKey()) << 4;
            int minZ = ChunkPos.getZ(entry.getLongKey()) << 4;
            for (int bit = 0; bit < 256; bit++) {
                if ((entry.getValue()[bit >> 6] >>> bit & 1) != 0) {
                    action.accept(minX + (bit & 15), minZ + (bit >> 4));
                }
            }
        });
    }
}
