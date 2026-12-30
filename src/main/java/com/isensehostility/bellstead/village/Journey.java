package com.isensehostility.bellstead.village;

import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.nbt.CompoundTag;

/** A family on the way from one village to another. The land in between is rarely loaded, so they are part of the saved data until they arrive. */
public final class Journey {
    /**
     * @param entity the villager as they were when they left, with all their experience and what they have on them
     */
    record Traveller(Resident resident, CompoundTag entity) {
        static final Codec<Traveller> CODEC = RecordCodecBuilder.create(i -> i.group(
                Resident.CODEC.fieldOf("resident").forGetter(Traveller::resident),
                CompoundTag.CODEC.fieldOf("entity").forGetter(Traveller::entity)).apply(i, Traveller::new));
    }

    static final Codec<Journey> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("from").forGetter(j -> j.from),
            Codec.INT.fieldOf("to").forGetter(j -> j.to),
            Codec.LONG.fieldOf("arrives_at").forGetter(j -> j.arrivesAt),
            Household.CODEC.fieldOf("household").forGetter(j -> j.household),
            Traveller.CODEC.listOf().fieldOf("people").forGetter(j -> j.people)).apply(i, Journey::new));

    /** Name of the village they left. */
    final String from;
    /** Id of the village they are going to. */
    int to;
    final long arrivesAt;
    /** Who belongs together, and what they have taken along. */
    final Household household;
    final List<Traveller> people;

    Journey(String from, int to, long arrivesAt, Household household, List<Traveller> people) {
        this.from = from;
        this.to = to;
        this.arrivesAt = arrivesAt;
        this.household = household;
        this.people = List.copyOf(people);
    }

    public String from() {
        return from;
    }

    public List<Resident> people() {
        return people.stream().map(Traveller::resident).toList();
    }
}
