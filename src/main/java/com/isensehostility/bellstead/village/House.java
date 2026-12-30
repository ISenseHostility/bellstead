package com.isensehostility.bellstead.village;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

/** A building with beds in it. */
public final class House {
    static final long NEVER = Long.MIN_VALUE / 2;
    private static final Comparator<BlockPos> ORDER = Comparator.<BlockPos>comparingInt(BlockPos::getY)
            .thenComparingInt(BlockPos::getX).thenComparingInt(BlockPos::getZ);

    static final Codec<House> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("id").forGetter(h -> h.id),
            BlockPos.CODEC.listOf().fieldOf("beds").forGetter(h -> h.beds),
            Codec.BOOL.optionalFieldOf("sheltered", true).forGetter(h -> h.sheltered),
            Codec.LONG.optionalFieldOf("avoid_until", 0L).forGetter(h -> h.avoidUntil),
            time("bed_added_at", h -> h.bedAddedAt),
            BlockPos.CODEC.optionalFieldOf("chest").forGetter(h -> Optional.ofNullable(h.chest)),
            Codec.INT.optionalFieldOf("chest_owner", Resident.NONE).forGetter(h -> h.chestOwner),
            time("chest_lost_at", h -> h.chestLostAt)).apply(i, House::new));

    public final int id;
    private final List<BlockPos> beds;
    private final boolean sheltered;
    /** Nobody is assigned here before this game time, because someone could not get in. */
    long avoidUntil;
    /** When the family here last added a bed. */
    long bedAddedAt = NEVER;
    /** Where the family living here keeps its belongings. Always a chest that villagers put there themselves. */
    @Nullable BlockPos chest;
    /** Id of the household whose belongings are in the chest, which for a while after a move is not who lives here. */
    int chestOwner = Resident.NONE;
    /** When the chest was last found to be gone, or there turned out to be no place for one. */
    long chestLostAt = NEVER;
    /** Whether villagers may add furniture. Not saved. */
    boolean ownedByVillage;
    /** How many beds the villagers could add. Always 0 for buildings that are not the village's own. Not saved. */
    int spareRoom;

    House(int id, List<BlockPos> beds, boolean sheltered) {
        this.id = id;
        this.beds = beds.stream().map(BlockPos::immutable).sorted(ORDER).toList();
        this.sheltered = sheltered;
    }

    private House(int id, List<BlockPos> beds, boolean sheltered, long avoidUntil, long bedAddedAt, Optional<BlockPos> chest, int chestOwner, long chestLostAt) {
        this(id, beds, sheltered);
        this.avoidUntil = avoidUntil;
        this.bedAddedAt = bedAddedAt;
        this.chest = chest.orElse(null);
        this.chestOwner = chestOwner;
        this.chestLostAt = chestLostAt;
    }

    private static RecordCodecBuilder<House, Long> time(String name, Function<House, Long> getter) {
        return Codec.LONG.optionalFieldOf(name, NEVER).forGetter(getter);
    }

    /** The same house after beds were added or removed. */
    House withBeds(List<BlockPos> newBeds, boolean nowSheltered) {
        return new House(id, newBeds, nowSheltered, avoidUntil, bedAddedAt, Optional.ofNullable(chest), chestOwner, chestLostAt);
    }

    public List<BlockPos> beds() {
        return beds;
    }

    /** False for beds standing in the open, which are only used when nothing else is left. */
    public boolean sheltered() {
        return sheltered;
    }

    public @Nullable BlockPos chest() {
        return chest;
    }

    public BlockPos position() {
        return beds.get(0);
    }
}
