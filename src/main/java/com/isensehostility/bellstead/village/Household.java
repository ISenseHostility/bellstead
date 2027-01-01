package com.isensehostility.bellstead.village;

import com.isensehostility.bellstead.Bellstead;
import com.isensehostility.bellstead.Game;

import java.util.ArrayList;
import java.util.List;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Decoder;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** People who live together: a couple and their children, or one villager on their own. */
public final class Household {
    /** Enough for the contents of two chests, for when two villagers with a home each move in together. */
    private static final int CARRIED_SLOTS = 54;

    /** Something bought from a craftsperson, which the family uses until it is worn out. */
    record Ware(Item item, int count, long lastDay) {
        static final Codec<Ware> CODEC = RecordCodecBuilder.create(i -> i.group(
                BuiltInRegistries.ITEM.byNameCodec().fieldOf("item").forGetter(Ware::item),
                Codec.INT.fieldOf("count").forGetter(Ware::count),
                Codec.LONG.fieldOf("last_day").forGetter(Ware::lastDay)).apply(i, Ware::new));
    }

    static final Codec<Household> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("id").forGetter(h -> h.id),
            Codec.STRING.fieldOf("name").forGetter(h -> h.name),
            Codec.INT.listOf().fieldOf("members").forGetter(h -> h.members),
            Codec.INT.optionalFieldOf("house", Resident.NONE).forGetter(h -> h.house),
            whatIsKnown(ItemStack.CODEC).optionalFieldOf("carried", List.of()).forGetter(h -> Game.stacks(h.carried).stream().filter(s -> !s.isEmpty()).toList()),
            whatIsKnown(Ware.CODEC).optionalFieldOf("wares", List.of()).forGetter(h -> h.wares),
            Codec.LONG.optionalFieldOf("last_day", -1L).forGetter(h -> h.lastDay),
            Codec.INT.optionalFieldOf("days_without_house", 0).forGetter(h -> h.daysWithoutHouse))
            .apply(i, Household::new));

    /** Leaves out what cannot be read, such as items of a mod that is no longer there. Otherwise that would take everything else with it. */
    static <T> Codec<List<T>> whatIsKnown(Codec<T> one) {
        return Codec.of(one.listOf(), new Decoder<>() {
            @Override
            public <S> DataResult<Pair<List<T>, S>> decode(DynamicOps<S> ops, S input) {
                return ops.getStream(input).map(all -> Pair.of(all.flatMap(value -> one.parse(ops, value)
                        .resultOrPartial(problem -> Bellstead.LOGGER.warn("Left out something that a family had: {}", problem)).stream()).toList(), ops.empty()));
            }
        });
    }

    public final int id;
    String name;
    final List<Integer> members;
    int house;
    /** Belongings that are not in a chest: everything for a family without one, or what they took along when moving. */
    final SimpleContainer carried = new SimpleContainer(CARRIED_SLOTS);
    final List<Ware> wares;
    /** The last day on which this family had its evening meal. */
    long lastDay;
    /** How many days they have been without a house of their own. */
    int daysWithoutHouse;
    /** The village they have set out for, or {@link Resident#NONE}. Not saved. */
    int leavingFor = Resident.NONE;
    long leavingSince;
    /** Where they leave the village, once they know. Not saved. */
    @Nullable BlockPos wayOut;
    /** Whether they have got there. Not saved. */
    boolean isAtWayOut;

    Household(int id, String name, List<Integer> members, int house, List<ItemStack> carried, List<Ware> wares, long lastDay, int daysWithoutHouse) {
        this.id = id;
        this.name = name;
        this.members = new ArrayList<>(members);
        this.house = house;
        // That is what older versions of the game make of an item they do not know.
        this.wares = new ArrayList<>(wares.stream().filter(ware -> ware.item != Items.AIR).toList());
        this.lastDay = lastDay;
        this.daysWithoutHouse = daysWithoutHouse;
        carried.forEach(stack -> Goods.put(this.carried, stack.copy()));
    }

    public String name() {
        return name;
    }

    public List<Integer> members() {
        return List.copyOf(members);
    }

    /** Belongings that have no place at home. */
    public SimpleContainer carried() {
        return carried;
    }

    /** Where they are going if they have decided to move to another village. */
    public @Nullable BlockPos wayOut() {
        return leavingFor == Resident.NONE ? null : wayOut;
    }

    public void reachedWayOut() {
        isAtWayOut = true;
    }

    public boolean usesWare(Item item) {
        return wares.stream().anyMatch(ware -> ware.item == item);
    }

    public int wares() {
        return wares.size();
    }

    public void addWare(ItemStack bought, long lastDay) {
        wares.add(new Ware(bought.getItem(), bought.getCount(), lastDay));
    }

    /** Id of the house this family lives in, or {@link Resident#NONE}. */
    public int house() {
        return house;
    }
}
