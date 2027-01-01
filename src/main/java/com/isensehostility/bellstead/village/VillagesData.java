package com.isensehostility.bellstead.village;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import com.isensehostility.bellstead.Bellstead;
import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.saveddata.SavedData;
import org.jspecify.annotations.Nullable;

//? if >=26.1 {
import net.minecraft.world.level.saveddata.SavedDataType;
//?} else {
/*import com.isensehostility.bellstead.Game;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
*///?}

/** All villages in one dimension. */
public final class VillagesData extends SavedData {
    public static final Codec<VillagesData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("next_id").forGetter(d -> d.nextId),
            Village.CODEC.listOf().fieldOf("villages").forGetter(d -> d.villages),
            Journey.CODEC.listOf().optionalFieldOf("journeys", List.of()).forGetter(d -> d.journeys)).apply(i, VillagesData::new));
    //? if >=26.1 {
    private static final SavedDataType<VillagesData> TYPE = new SavedDataType<>(
            Bellstead.id("villages"), VillagesData::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    //?} else {
    /*private static final String NAME = Bellstead.MODID + "_villages";
    private static final String CONTENTS = "villages";
    *///?}

    /** Dimensions whose villages have been carried over from older versions of the game, if there were any. */
    private static final Set<ServerLevel> UP_TO_DATE = ConcurrentHashMap.newKeySet();

    /** A villager together with the village they belong to. */
    public record Entry(Village village, Resident resident) {
    }

    private int nextId;
    private final List<Village> villages;
    /** People who are on their way from one village to another, and nowhere to be seen until they get there. */
    final List<Journey> journeys;
    /** Residents who are alive or infected, by the UUID of their current entity. Rebuilt on load. */
    private final Map<UUID, Entry> byEntity = new HashMap<>();

    public VillagesData() {
        this(0, List.of(), List.of());
    }

    private VillagesData(int nextId, List<Village> villages, List<Journey> journeys) {
        this.nextId = nextId;
        this.journeys = new ArrayList<>(journeys);
        this.villages = new ArrayList<>(villages);
        for (Village village : villages) {
            for (Resident resident : village.residents.values()) {
                if (resident.isPresent()) {
                    byEntity.put(resident.entityId, new Entry(village, resident));
                }
            }
        }
    }

    /** The villages of this dimension, or null if none has ever been found here. */
    public static @Nullable VillagesData get(ServerLevel level) {
        bringUpToDate(level);
        //? if >=26.1 {
        return level.getDataStorage().get(TYPE);
        //?} elif >=1.20.5 {
        /*return level.getDataStorage().get(factory(), NAME);
        *///?} else {
        /*return level.getDataStorage().get(tag -> load(tag, NbtOps.INSTANCE), NAME);
        *///?}
    }

    static VillagesData getOrCreate(ServerLevel level) {
        bringUpToDate(level);
        //? if >=26.1 {
        return level.getDataStorage().computeIfAbsent(TYPE);
        //?} elif >=1.20.5 {
        /*return level.getDataStorage().computeIfAbsent(factory(), NAME);
        *///?} else {
        /*return level.getDataStorage().computeIfAbsent(tag -> load(tag, NbtOps.INSTANCE), VillagesData::new, NAME);
        *///?}
    }

    /** Has to happen before the game looks for the villages itself, because it only does that once. */
    private static void bringUpToDate(ServerLevel level) {
        if (UP_TO_DATE.contains(level) || !UP_TO_DATE.add(level)) {
            return;
        }
        Dynamic<Tag> old = OldSaves.read(level);
        if (old != null) {
            //? if >=1.20.5 {
            DynamicOps<Tag> ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
            //?} else {
            /*DynamicOps<Tag> ops = NbtOps.INSTANCE;
            *///?}
            CODEC.parse(ops, old.getValue()).resultOrPartial(problem -> Bellstead.LOGGER.error("Could not read all that was saved: {}", problem)).ifPresent(data -> {
                //? if >=26.1 {
                level.getDataStorage().set(TYPE, data);
                //?} else {
                /*level.getDataStorage().set(NAME, data);
                *///?}
                data.setDirty();
            });
        }
    }

    static void reset() {
        UP_TO_DATE.clear();
    }

    //? if <26.1 {
    /*private static VillagesData load(CompoundTag tag, DynamicOps<Tag> ops) {
        return Game.orPartly(CODEC.parse(ops, tag.get(CONTENTS)));
    }

    private CompoundTag save(CompoundTag tag, DynamicOps<Tag> ops) {
        tag.put(CONTENTS, Game.orThrow(CODEC.encodeStart(ops, this)));
        return tag;
    }
    *///?}
    //? if >=1.20.5 && <26.1 {
    /*private static Factory<VillagesData> factory() {
        return new Factory<>(VillagesData::new, (tag, registries) -> load(tag, registries.createSerializationContext(NbtOps.INSTANCE)),
                DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return save(tag, registries.createSerializationContext(NbtOps.INSTANCE));
    }
    *///?}
    //? if <1.20.5 {
    /*@Override
    public CompoundTag save(CompoundTag tag) {
        return save(tag, NbtOps.INSTANCE);
    }
    *///?}

    public List<Village> villages() {
        return Collections.unmodifiableList(villages);
    }

    @Nullable Village village(int villageId) {
        return villages.stream().filter(v -> v.id == villageId).findFirst().orElse(null);
    }

    /** Families who are on their way to this village. */
    public List<Journey> journeysTo(Village village) {
        return journeys.stream().filter(journey -> journey.to == village.id).toList();
    }

    public @Nullable Entry find(UUID entityId) {
        return byEntity.get(entityId);
    }

    /** The entry of a villager who takes part in village life: a resident who is not kept somewhere by a player. */
    public static @Nullable Entry participant(ServerLevel level, Entity entity) {
        VillagesData data = get(level);
        Entry entry = data == null ? null : data.find(entity.getUUID());
        return entry == null || entry.resident.isStuck() ? null : entry;
    }

    /** The nearest village within {@code radius} blocks, ignoring height. */
    public @Nullable Village villageAt(BlockPos pos, int radius) {
        Village nearest = null;
        double best = (double) radius * radius;
        for (Village village : villages) {
            double dx = village.center.getX() - pos.getX();
            double dz = village.center.getZ() - pos.getZ();
            double distance = dx * dx + dz * dz;
            if (distance <= best) {
                best = distance;
                nearest = village;
            }
        }
        return nearest;
    }

    Village found(BlockPos center, long now, RandomSource random) {
        String name = Names.village(villages.stream().map(Village::name).collect(Collectors.toSet()), random);
        Village village = new Village(nextId++, name, center, now);
        villages.add(village);
        setDirty();
        return village;
    }

    void track(Village village, Resident resident) {
        byEntity.put(resident.entityId, new Entry(village, resident));
        setDirty();
    }

    void lose(Entry entry, Resident.Status status, long now) {
        byEntity.remove(entry.resident.entityId);
        entry.village.lose(entry.resident, status, now);
        setDirty();
    }

    /** The villager was replaced by a different entity, as happens when one is zombified or cured. */
    void changeEntity(Entry entry, UUID newEntityId, Resident.Status status) {
        byEntity.remove(entry.resident.entityId);
        entry.resident.entityId = newEntityId;
        entry.resident.status = status;
        entry.resident.bed = null;
        entry.resident.stuckAt = null;
        entry.village.needsPlan = true;
        track(entry.village, entry.resident);
    }

    void disband(Village village) {
        villages.remove(village);
        byEntity.values().removeIf(entry -> entry.village == village);
        setDirty();
    }
}
