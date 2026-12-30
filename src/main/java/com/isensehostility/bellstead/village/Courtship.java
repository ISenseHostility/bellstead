package com.isensehostility.bellstead.village;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** Two people who are getting to know each other. Once engaged, they marry as soon as there is a house for them. */
public final class Courtship {
    public static final int MEETINGS_UNTIL_ENGAGED = 3;

    static final Codec<Courtship> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("a").forGetter(c -> c.a),
            Codec.INT.fieldOf("b").forGetter(c -> c.b),
            Codec.INT.optionalFieldOf("meetings", 0).forGetter(c -> c.meetings),
            Codec.LONG.optionalFieldOf("last_day", -1L).forGetter(c -> c.lastDay),
            Codec.INT.optionalFieldOf("missed_days", 0).forGetter(c -> c.missedDays)).apply(i, Courtship::new));

    public final int a;
    public final int b;
    /** How often they have spent time together. */
    int meetings;
    /** The last day on which they did. */
    long lastDay;
    /** Days in a row on which they did not get to see each other. */
    int missedDays;
    /** The time they are spending together right now, if any. Not saved. */
    public @Nullable Meeting meeting;

    /** Two sweethearts spending time together. One of them starts it, and the other goes along. */
    public static final class Meeting {
        /** Id of the one who came up with it. */
        public final int host;
        public final ItemStack flower;
        public final long since;
        public boolean accepted;
        /** When the flower was handed over, or 0. */
        public long metAt;
        /** Where they are going together. */
        public @Nullable BlockPos spot;
        /** Since when they have been there, or 0. */
        public long thereSince;

        public Meeting(Resident host, ItemStack flower, long since) {
            this.host = host.id;
            this.flower = flower;
            this.since = since;
        }
    }

    Courtship(int a, int b) {
        this(a, b, 0, -1, 0);
    }

    private Courtship(int a, int b, int meetings, long lastDay, int missedDays) {
        this.a = a;
        this.b = b;
        this.meetings = meetings;
        this.lastDay = lastDay;
        this.missedDays = missedDays;
    }

    public boolean involves(Resident resident) {
        return a == resident.id || b == resident.id;
    }

    /** Id of the other one of the two. */
    public int other(Resident resident) {
        return a == resident.id ? b : a;
    }

    public int meetings() {
        return meetings;
    }

    public boolean haveMetOn(long day) {
        return lastDay == day;
    }

    public boolean isEngaged() {
        return meetings >= MEETINGS_UNTIL_ENGAGED;
    }
}
