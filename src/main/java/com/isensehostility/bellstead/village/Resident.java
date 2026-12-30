package com.isensehostility.bellstead.village;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.util.StringRepresentable;
import org.jspecify.annotations.Nullable;

/**
 * Everything the village remembers about one villager. Lives in the save file, not on the entity, so it is available
 * while the villager is unloaded and survives them turning into a zombie and back.
 *
 * <p>Residents refer to each other by {@link #id}, never by entity UUID, because the UUID changes on conversion.
 */
public final class Resident {
    public static final int NONE = -1;

    public enum Status implements StringRepresentable {
        ALIVE("alive"),
        /** Currently a zombie villager. Still part of the family, and comes home if cured. */
        INFECTED("infected"),
        DEAD("dead"),
        /** Moved away, changed dimension, or removed by something other than death. */
        GONE("gone");

        static final Codec<Status> CODEC = StringRepresentable.fromEnum(Status::values);
        private final String key;

        Status(String key) {
            this.key = key;
        }

        @Override
        public String getSerializedName() {
            return key;
        }
    }

    /** Something a villager is busy with. */
    public enum Task {
        FARMING, FISHING, AT_THE_WORKSTATION, PUTTING_THINGS_AWAY, GETTING_READY_FOR_MARKET, GOING_TO_MARKET, SELLING, SHOPPING,
        SEEING_SWEETHEART, BUILDING, MOVING_IN, MOVING_AWAY, ON_GUARD, FIGHTING
    }

    /**
     * @param shown    the name last written onto the entity, used to notice when a player renames it
     * @param byPlayer whether a player named this villager; such names are never overwritten
     */
    public record Name(String given, String family, String shown, boolean byPlayer) {
        static final Codec<Name> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("given").forGetter(Name::given),
                Codec.STRING.fieldOf("family").forGetter(Name::family),
                Codec.STRING.optionalFieldOf("shown", "").forGetter(Name::shown),
                Codec.BOOL.optionalFieldOf("by_player", false).forGetter(Name::byPlayer)).apply(i, Name::new));

        public Name(String given, String family) {
            this(given, family, "", false);
        }

        public String full() {
            return byPlayer ? given : given + " " + family;
        }

        Name withFamily(String newFamily) {
            return new Name(given, newFamily, shown, byPlayer);
        }

        Name withShown(String newShown) {
            return new Name(given, family, newShown, byPlayer);
        }
    }

    /**
     * @param age     in years, each of which lasts a day. Below {@link Ages#GROWN_UP} for children and for people nobody has asked yet
     * @param vigour  how much longer than usual this villager lives, in percent
     */
    private record Life(int age, int vigour) {
        static final Codec<Life> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("age").forGetter(Life::age),
                Codec.INT.optionalFieldOf("vigour", 0).forGetter(Life::vigour)).apply(i, Life::new));
        static final Life NOT_KNOWN = new Life(0, 0);
    }

    static final Codec<Resident> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("id").forGetter(r -> r.id),
            UUIDUtil.CODEC.fieldOf("entity").forGetter(r -> r.entityId),
            Name.CODEC.fieldOf("name").forGetter(r -> r.name),
            Status.CODEC.fieldOf("status").forGetter(r -> r.status),
            Codec.BOOL.fieldOf("adult").forGetter(r -> r.adult),
            Codec.LONG.optionalFieldOf("born_at", -1L).forGetter(r -> r.bornAt),
            Codec.LONG.optionalFieldOf("widowed_at", -1L).forGetter(r -> r.widowedAt),
            Codec.LONG.optionalFieldOf("lost_at", -1L).forGetter(r -> r.lostAt),
            Codec.INT.optionalFieldOf("partner", NONE).forGetter(r -> r.partner),
            Codec.INT.listOf().optionalFieldOf("parents", List.of()).forGetter(r -> r.parents),
            Codec.INT.optionalFieldOf("household", NONE).forGetter(r -> r.household),
            BlockPos.CODEC.fieldOf("anchor").forGetter(r -> r.anchor),
            BlockPos.CODEC.optionalFieldOf("bed").forGetter(r -> Optional.ofNullable(r.bed)),
            BlockPos.CODEC.optionalFieldOf("stuck_at").forGetter(r -> Optional.ofNullable(r.stuckAt)),
            Codec.BOOL.optionalFieldOf("brought_savings", false).forGetter(r -> r.broughtSavings),
            Life.CODEC.optionalFieldOf("life", Life.NOT_KNOWN).forGetter(r -> new Life(r.age, r.vigour)))
            .apply(i, Resident::new));

    public final int id;
    UUID entityId;
    Name name;
    Status status = Status.ALIVE;
    boolean adult = true;
    /** Game time of birth, or -1 for villagers who were already grown when the village was first seen. */
    long bornAt = -1;
    long widowedAt = -1;
    long lostAt = -1;
    int partner = NONE;
    List<Integer> parents = new ArrayList<>();
    int household = NONE;
    /** Where this villager spends their day: their workplace if they have one. Used to pick a house nearby. */
    BlockPos anchor;
    @Nullable BlockPos bed;
    /**
     * Set when the villager repeatedly failed to reach their bed, for example because a player keeps them in a pen.
     * Until they get away from this spot they follow vanilla rules and the planner leaves them alone.
     */
    @Nullable BlockPos stuckAt;
    /** Whether this villager has brought their savings into the family. Everyone who was not born here has some. */
    boolean broughtSavings;
    int age;
    int vigour;
    /** Whether this villager has grown old. Not saved, because it depends on how long people live according to the settings. */
    boolean elder;
    /** Has only just come to live here, and is on the way to their new home. Not saved. */
    boolean isMovingIn;
    /** Nights in a row the villager gave up walking to bed. Not saved. */
    int failedNights;
    private @Nullable Task task;

    public Resident(int id, UUID entityId, Name name, BlockPos anchor) {
        this.id = id;
        this.entityId = entityId;
        this.name = name;
        this.anchor = anchor.immutable();
    }

    private Resident(int id, UUID entityId, Name name, Status status, boolean adult, long bornAt, long widowedAt, long lostAt,
            int partner, List<Integer> parents, int household, BlockPos anchor, Optional<BlockPos> bed, Optional<BlockPos> stuckAt, boolean broughtSavings, Life life) {
        this(id, entityId, name, anchor);
        this.status = status;
        this.adult = adult;
        this.bornAt = bornAt;
        this.widowedAt = widowedAt;
        this.lostAt = lostAt;
        this.partner = partner;
        this.parents = new ArrayList<>(parents);
        this.household = household;
        this.bed = bed.orElse(null);
        this.stuckAt = stuckAt.orElse(null);
        this.broughtSavings = broughtSavings;
        this.age = life.age;
        this.vigour = life.vigour;
    }

    public UUID entityId() {
        return entityId;
    }

    public Name name() {
        return name;
    }

    public Status status() {
        return status;
    }

    public boolean isAdult() {
        return adult;
    }

    /** In years. Only grown-ups keep count. */
    public int age() {
        return age;
    }

    /** Too old to have children, and to do heavy work. */
    public boolean isElder() {
        return elder;
    }

    public long bornAt() {
        return bornAt;
    }

    public int partner() {
        return partner;
    }

    public List<Integer> parents() {
        return List.copyOf(parents);
    }

    public int household() {
        return household;
    }

    public @Nullable BlockPos bed() {
        return bed;
    }

    public boolean isMovingIn() {
        return isMovingIn;
    }

    public void hasMovedIn() {
        isMovingIn = false;
    }

    /** The same person in another village. Relatives who are not coming along are strangers there. */
    Resident settle(Map<Integer, Integer> ids, BlockPos newAnchor) {
        Resident settler = new Resident(ids.get(id), entityId, name, newAnchor);
        settler.adult = adult;
        settler.bornAt = adult ? -1 : bornAt;
        settler.widowedAt = widowedAt;
        settler.partner = ids.getOrDefault(partner, NONE);
        parents.stream().filter(ids::containsKey).map(ids::get).forEach(settler.parents::add);
        settler.broughtSavings = broughtSavings;
        settler.age = age;
        settler.vigour = vigour;
        settler.elder = elder;
        return settler;
    }

    /** What this villager is doing at the moment, or null for the usual walking about. */
    public @Nullable Task task() {
        return task;
    }

    public void setTask(@Nullable Task task) {
        this.task = task;
    }

    /** Kept somewhere by a player, and so left to follow vanilla rules. */
    public boolean isStuck() {
        return stuckAt != null;
    }

    /** Alive, or infected and so possibly coming back. */
    public boolean isPresent() {
        return status == Status.ALIVE || status == Status.INFECTED;
    }

    /** Whether the planner should find this villager a bed. */
    public boolean needsBed() {
        return status == Status.ALIVE && stuckAt == null;
    }
}
