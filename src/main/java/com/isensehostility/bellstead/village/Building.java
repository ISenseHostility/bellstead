package com.isensehostility.bellstead.village;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import com.isensehostility.bellstead.Game;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jspecify.annotations.Nullable;

/** A house that villagers are building, or have built. */
public final class Building {
    static final Codec<Building> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("id").forGetter(b -> b.id),
            Identifier.CODEC.fieldOf("design").forGetter(b -> b.design),
            Rotation.CODEC.fieldOf("rotation").forGetter(b -> b.rotation),
            BlockPos.CODEC.fieldOf("corner").forGetter(b -> b.corner),
            Vec3i.CODEC.fieldOf("size").forGetter(b -> b.size),
            BlockPos.CODEC.fieldOf("front").forGetter(b -> b.front),
            BlockPos.CODEC.listOf().optionalFieldOf("path", List.of()).forGetter(b -> b.path),
            Codec.INT.listOf().optionalFieldOf("meant_for", List.of()).forGetter(b -> b.meantFor),
            Codec.INT.optionalFieldOf("steps", 1).forGetter(b -> b.steps),
            Codec.INT.optionalFieldOf("steps_to_clear", 0).forGetter(b -> b.stepsToClear),
            Codec.INT.optionalFieldOf("steps_done", 0).forGetter(b -> b.stepsDone),
            Codec.LONG.optionalFieldOf("last_work", 0L).forGetter(b -> b.lastWork),
            Codec.BOOL.optionalFieldOf("finished", false).forGetter(b -> b.finished),
            Upstairs.CODEC.optionalFieldOf("upstairs").forGetter(b -> Optional.ofNullable(b.upstairs))).apply(i, Building::new));

    /**
     * Another floor on a house that was there already.
     *
     * @param floors how many the house has with this one
     * @param from   how high above the lowest corner the new floor is
     * @param doors  the front doors of all homes upstairs, both halves
     */
    record Upstairs(int floors, Storeys.Flight flight, int from, List<BlockPos> doors) {
        static final Codec<Upstairs> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("floors").forGetter(Upstairs::floors),
                Storeys.Flight.CODEC.fieldOf("flight").forGetter(Upstairs::flight),
                Codec.INT.fieldOf("from").forGetter(Upstairs::from),
                BlockPos.CODEC.listOf().fieldOf("doors").forGetter(Upstairs::doors)).apply(i, Upstairs::new));
    }

    public final int id;
    final Identifier design;
    final Rotation rotation;
    /** The lowest corner of the box the house fits in. */
    final BlockPos corner;
    final Vec3i size;
    /** Where someone stands who is about to go in. */
    final BlockPos front;
    /** Ground to turn into a path afterwards, from the door to the village. */
    final List<BlockPos> path;
    /** Ids of the residents who are going to live here. They do most of the work. */
    final List<Integer> meantFor;
    final int steps;
    /** How many of these come first and only make room. There is nothing to see of them, and often nothing to do either. */
    final int stepsToClear;
    int stepsDone;
    /** When someone last worked here, or when the house was finished. */
    long lastWork;
    boolean finished;
    /** Null for a house that was built from the ground up. */
    final @Nullable Upstairs upstairs;
    /** Ids of those at work here right now. Not saved. */
    private final Set<Integer> builders = new HashSet<>();
    /** Since when something has been standing in the way of the next block, or 0. Not saved. */
    long blockedSince;

    Building(int id, Identifier design, Rotation rotation, BlockPos corner, Vec3i size, BlockPos front, List<BlockPos> path,
            List<Integer> meantFor, int steps, int stepsToClear, int stepsDone, long lastWork, boolean finished, Optional<Upstairs> upstairs) {
        this.id = id;
        this.design = design;
        this.rotation = rotation;
        this.corner = corner;
        this.size = size;
        this.front = front;
        this.path = List.copyOf(path);
        this.meantFor = new ArrayList<>(meantFor);
        this.steps = steps;
        this.stepsToClear = stepsToClear;
        this.stepsDone = stepsDone;
        this.lastWork = lastWork;
        this.finished = finished;
        this.upstairs = upstairs.orElse(null);
    }

    public BlockPos front() {
        return front;
    }

    /** Whether this is about another floor on a house that was there already. */
    public boolean isExtension() {
        return upstairs != null;
    }

    /** Where the stairs begin that lead to this place, or null if none do. */
    private @Nullable BlockPos stairsTo(BlockPos pos) {
        return upstairs != null && contains(pos) && doors().stream().anyMatch(door -> door.getY() <= pos.getY()) ? front : null;
    }

    /** Where to go first to get to a home upstairs, or null if this is not in one. */
    public static @Nullable BlockPos stairsTo(Village village, BlockPos pos) {
        return village.buildings.stream().map(building -> building.stairsTo(pos)).filter(Objects::nonNull).findFirst().orElse(null);
    }

    int floors() {
        return upstairs == null ? 1 : upstairs.floors;
    }

    Storeys.@Nullable Flight flight() {
        return upstairs == null ? null : upstairs.flight;
    }

    List<BlockPos> doors() {
        return upstairs == null ? List.of() : upstairs.doors;
    }

    public boolean isFinished() {
        return finished;
    }

    /** How much of the house is standing, as a percentage. */
    public int progress() {
        return finished ? 100 : Game.clamp((int) (100L * (stepsDone - stepsToClear) / Math.max(1, steps - stepsToClear)), 0, 99);
    }

    public List<Integer> meantFor() {
        return Collections.unmodifiableList(meantFor);
    }

    public Set<Integer> builders() {
        return builders;
    }

    public boolean isMeantFor(Resident resident) {
        return meantFor.contains(resident.id);
    }

    public BoundingBox box() {
        return new BoundingBox(corner.getX(), corner.getY(), corner.getZ(),
                corner.getX() + size.getX() - 1, corner.getY() + size.getY() - 1, corner.getZ() + size.getZ() - 1);
    }

    boolean contains(BlockPos pos) {
        return box().isInside(pos);
    }

    /** Whether this place is in what was added, and not in a home that was there before. */
    boolean isInNewHome(BlockPos pos) {
        return contains(pos) && (upstairs == null || pos.getY() >= corner.getY() + upstairs.from);
    }
}
