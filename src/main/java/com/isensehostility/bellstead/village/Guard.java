package com.isensehostility.bellstead.village;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** Someone who keeps watch over the village at night. */
public final class Guard {
    /** How many monsters it takes to get to the next rank. */
    private static final int[] RANKS = { 5, 15, 40 };
    static final int LOWEST_RANK = 2;

    static final Codec<Guard> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("resident").forGetter(g -> g.resident),
            Codec.INT.optionalFieldOf("beaten", 0).forGetter(g -> g.beaten),
            Codec.BOOL.optionalFieldOf("was_nitwit", false).forGetter(g -> g.wasNitwit)).apply(i, Guard::new));

    final int resident;
    /** How many monsters they have beaten so far. */
    int beaten;
    /** Whether they go back to being a nitwit afterwards, rather than looking for work. */
    final boolean wasNitwit;

    Guard(int resident, int beaten, boolean wasNitwit) {
        this.resident = resident;
        this.beaten = beaten;
        this.wasNitwit = wasNitwit;
    }

    public int beaten() {
        return beaten;
    }

    /** Shown by the badge on their belt, like the experience of someone with a trade. Never the first, since the game lets go of people like that. */
    int rank() {
        int rank = LOWEST_RANK;
        for (int needed : RANKS) {
            rank += beaten >= needed ? 1 : 0;
        }
        return rank;
    }
}
