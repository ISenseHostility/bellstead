package com.isensehostility.bellstead.village;

import java.util.List;

import com.isensehostility.bellstead.Bellstead;
import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.Elder;
import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.Jobs;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.npc.villager.Villager;

/**
 * How people grow old. Every day that the village is awake is a year to them, whether it was slept through or not. Days on
 * which nobody was around do not count, so coming back after a long time does not mean finding everyone dead.
 */
public final class Ages {
    /** Children grow up within a day, as in the base game, and are this old by then. */
    public static final int GROWN_UP = 18;
    /** How old people may be when the village is first seen. */
    private static final int OLDEST_SETTLER = 45;
    /** Nobody is older than this when their age is worked out from that of their children. */
    private static final int OLDEST_PARENT = 55;
    private static final int COUPLE_AGE_DIFFERENCE = 8;
    private static final int SHORTEST_LIFESPAN = 40;
    private static final long DAY = 24000;
    /** Some live longer than others, by up to this many percent. */
    private static final int MOST_VIGOUR = 12;
    /** People like to go in their sleep, but if they never get to bed it happens after this many more years. */
    private static final int WITHOUT_SLEEP = 2;
    private static final ResourceKey<DamageType> OLD_AGE = ResourceKey.create(Registries.DAMAGE_TYPE,
            Bellstead.id("old_age"));

    private Ages() {
    }

    static void update(ServerLevel level, Village village) {
        long today = Market.day(level);
        advance(village, today, level.getGameTime(), Config.lifespan(), level.getRandom());
        for (Resident resident : List.copyOf(village.residents.values())) {
            if (resident.status != Resident.Status.ALIVE || !(level.getEntity(resident.entityId) instanceof Villager villager) || !villager.isAlive()) {
                continue;
            }
            Elder.set(villager, resident.elder);
            if (village.lastFuneral != today && isTimeToGo(resident, Config.lifespan()) && !villager.isTrading()
                    && (villager.isSleeping() || isTimeToGo(resident, Config.lifespan(), WITHOUT_SLEEP))) {
                village.lastFuneral = today;
                die(level, village, resident, villager);
            }
        }
    }

    /** Works out how old everyone is, and makes them a year older if a day has passed. */
    static void advance(Village village, long today, long now, int lifespan, RandomSource random) {
        if (village.lastBirthday != today) {
            if (village.lastBirthday != Long.MIN_VALUE) {
                village.residents.values().stream().filter(Ages::isGettingOlder).forEach(r -> r.age++);
            }
            village.lastBirthday = today;
        }
        for (Resident resident : village.residents.values()) {
            if (resident.adult && resident.age < GROWN_UP) {
                resident.age = initialAge(village, resident, now, random);
                resident.vigour = random.nextInt(2 * MOST_VIGOUR + 1) - MOST_VIGOUR;
            }
        }
        for (Resident resident : village.residents.values()) {
            resident.elder = resident.adult && lifespan > 0 && resident.age >= lifespanOf(resident, lifespan) * 3 / 4;
        }
    }

    /** Whoever a player has named or locked up stays as they are, so that nobody loses a villager they care about. */
    private static boolean isGettingOlder(Resident resident) {
        return resident.adult && resident.status == Resident.Status.ALIVE && !resident.name.byPlayer() && !resident.isStuck();
    }

    private static int initialAge(Village village, Resident resident, long now, RandomSource random) {
        if (resident.bornAt >= 0) {
            return Game.clamp((int) (GROWN_UP + (now - resident.bornAt) / DAY - 1), GROWN_UP, OLDEST_SETTLER);
        }
        int oldestChild = village.childrenOf(resident).stream().mapToInt(r -> r.age).max().orElse(0);
        int age = GROWN_UP + random.nextInt(OLDEST_SETTLER - GROWN_UP + 1);
        Resident partner = village.residents.get(resident.partner);
        if (partner != null && partner.age >= GROWN_UP) {
            age = Game.clamp(age, Math.max(GROWN_UP, partner.age - COUPLE_AGE_DIFFERENCE), partner.age + COUPLE_AGE_DIFFERENCE);
        }
        return Math.min(OLDEST_PARENT, Math.max(age, oldestChild + GROWN_UP));
    }

    /** Nobody knows yet how old these two are, so one of them turns out to be older than thought. */
    static void bringTogether(Resident a, Resident b) {
        a.age = Math.max(a.age, b.age - COUPLE_AGE_DIFFERENCE);
        b.age = Math.max(b.age, a.age - COUPLE_AGE_DIFFERENCE);
    }

    private static int lifespanOf(Resident resident, int lifespan) {
        return Math.max(SHORTEST_LIFESPAN, lifespan) * (100 + resident.vigour) / 100;
    }

    static boolean isTimeToGo(Resident resident, int lifespan) {
        return isTimeToGo(resident, lifespan, 0);
    }

    private static boolean isTimeToGo(Resident resident, int lifespan, int extra) {
        return lifespan > 0 && isGettingOlder(resident) && resident.age >= lifespanOf(resident, lifespan) + extra;
    }

    private static void die(ServerLevel level, Village village, Resident resident, Villager villager) {
        Component name = Component.literal(resident.name.full());
        Component job = Jobs.name(villager);
        Resident heir = Succession.passOn(level, village, resident, villager);
        Holder<DamageType> cause = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(OLD_AGE);
        Game.hurt(level, villager, new DamageSource(cause), Float.MAX_VALUE);
        if (!villager.isAlive()) {
            News.tell(level, village, heir == null ? News.text("old_age", name, resident.age) : News.text("old_age_heir", name, resident.age, heir.name.full(), job));
        }
    }

    /** How old a child is, going by how much it has grown. */
    public static int ofChild(Villager child) {
        return Game.clamp((int) (GROWN_UP + GROWN_UP * (long) child.getAge() / -AgeableMob.BABY_START_AGE), 0, GROWN_UP - 1);
    }
}
