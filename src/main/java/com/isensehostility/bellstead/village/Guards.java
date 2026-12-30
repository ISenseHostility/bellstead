package com.isensehostility.bellstead.village;

import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.Jobs;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Decides who keeps watch over the village, and what they get to do it with. */
public final class Guards {
    private static final int PEOPLE_PER_GUARD = 10;
    /** What guards can take beyond other people, and how much more with every rank. */
    private static final double EXTRA_HEALTH = 10;
    private static final double EXTRA_HEALTH_PER_RANK = 4;
    private static final double ARMOUR = 7;
    private static final double ARMOUR_FROM_ARMOURER = 13;

    private Guards() {
    }

    static boolean isGuard(ServerLevel level, Resident resident) {
        return level.getEntity(resident.entityId) instanceof Villager villager && Jobs.isGuard(villager);
    }

    /** One for every ten grown-ups or so, but none in a hamlet. */
    static int wanted(int grownUps, int most) {
        return Math.min(most, (grownUps + PEOPLE_PER_GUARD / 2) / PEOPLE_PER_GUARD);
    }

    static void update(ServerLevel level, Village village) {
        // The records follow the villagers, who may have been cured or come from another village.
        village.guards.removeIf(g -> {
            Resident resident = village.residents.get(g.resident);
            return resident == null || !resident.isPresent();
        });
        List<Resident> grownUps = village.residents.values().stream().filter(r -> r.adult && r.status == Resident.Status.ALIVE).toList();
        int wanted = wanted(grownUps.size(), Config.maxGuards());
        int onDuty = 0;
        for (Resident resident : grownUps) {
            if (!(level.getEntity(resident.entityId) instanceof Villager villager) || !villager.isAlive()) {
                onDuty += village.guard(resident) == null ? 0 : 1;
                continue;
            }
            if (Jobs.isGuard(villager) != (village.guard(resident) != null)) {
                if (village.guard(resident) == null) {
                    village.guards.add(new Guard(resident.id, 0, false));
                } else {
                    village.guards.remove(village.guard(resident));
                }
            }
            if (Jobs.isGuard(villager)) {
                if (resident.elder || onDuty >= wanted) {
                    dismiss(level, village, resident, villager);
                } else {
                    onDuty++;
                    equip(level, village, village.guard(resident), villager);
                }
            }
        }
        for (; onDuty < wanted; onDuty++) {
            if (!appoint(level, village, grownUps)) {
                break;
            }
        }
    }

    /** Nitwits first, who finally have something to do. Then the jobless, as long as there is someone left for the next workplace. */
    private static boolean appoint(ServerLevel level, Village village, List<Resident> grownUps) {
        List<Resident> suitable = grownUps.stream().filter(r -> !r.elder && r.needsBed() && !r.name.byPlayer()).toList();
        Resident chosen = youngest(level, suitable, Jobs.NITWIT);
        boolean isNitwit = chosen != null;
        if (chosen == null && suitable.stream().filter(r -> has(level, r, Jobs.NONE)).count() >= 2) {
            chosen = youngest(level, suitable, Jobs.NONE);
        }
        if (chosen == null || !(level.getEntity(chosen.entityId) instanceof Villager villager)) {
            return false;
        }
        Guard guard = new Guard(chosen.id, 0, isNitwit);
        village.guards.add(guard);
        villager.releasePoi(MemoryModuleType.POTENTIAL_JOB_SITE);
        villager.getBrain().eraseMemory(MemoryModuleType.POTENTIAL_JOB_SITE);
        equip(level, village, guard, villager);
        villager.refreshBrain(level);
        level.broadcastEntityEvent(villager, EntityEvent.VILLAGER_HAPPY);
        return true;
    }

    private static @org.jspecify.annotations.Nullable Resident youngest(ServerLevel level, List<Resident> people, ResourceKey<VillagerProfession> profession) {
        return people.stream().filter(r -> has(level, r, profession)).min(Comparator.comparingInt((Resident r) -> r.age).thenComparingInt(r -> r.id)).orElse(null);
    }

    private static boolean has(ServerLevel level, Resident resident, ResourceKey<VillagerProfession> profession) {
        return level.getEntity(resident.entityId) instanceof Villager villager && villager.isAlive() && !villager.isTrading()
                && Jobs.is(villager, profession) && !villager.getBrain().hasMemoryValue(MemoryModuleType.JOB_SITE);
    }

    private static void dismiss(ServerLevel level, Village village, Resident resident, Villager villager) {
        Guard guard = village.guard(resident);
        village.guards.remove(guard);
        Jobs.set(villager, guard != null && guard.wasNitwit ? Jobs.NITWIT : Jobs.NONE, 1);
        Game.strengthen(villager, false, 0);
        Game.strengthen(villager, true, 0);
        villager.setHealth(Math.min(villager.getHealth(), villager.getMaxHealth()));
        villager.refreshBrain(level);
    }

    private static void equip(ServerLevel level, Village village, Guard guard, Villager villager) {
        if (!Jobs.isGuard(villager) || Jobs.level(villager) != guard.rank()) {
            Jobs.set(villager, Jobs.GUARD, guard.rank());
        }
        boolean isNew = Game.strengthen(villager, false, EXTRA_HEALTH + EXTRA_HEALTH_PER_RANK * (guard.rank() - Guard.LOWEST_RANK));
        Game.strengthen(villager, true, has(level, village, Jobs.ARMORER) ? ARMOUR_FROM_ARMOURER : ARMOUR);
        if (isNew) {
            villager.setHealth(villager.getMaxHealth());
        }
    }

    private static boolean has(ServerLevel level, Village village, ResourceKey<VillagerProfession> profession) {
        Predicate<Resident> works = r -> r.status == Resident.Status.ALIVE && level.getEntity(r.entityId) instanceof Villager villager
                && Jobs.is(villager, profession);
        return village.residents.values().stream().anyMatch(works);
    }

    /** What the smith of the village can come up with. */
    public static ItemStack weapon(ServerLevel level, Village village) {
        return new ItemStack(has(level, village, Jobs.WEAPONSMITH) ? Items.IRON_SWORD : Items.STONE_SWORD);
    }

    /** A guard has beaten a monster. */
    static void onVictory(ServerLevel level, Village village, Resident resident, Villager villager) {
        Guard guard = village.guard(resident);
        if (guard != null) {
            guard.beaten++;
            if (Jobs.level(villager) != guard.rank()) {
                equip(level, village, guard, villager);
                level.broadcastEntityEvent(villager, EntityEvent.VILLAGER_HAPPY);
            }
        }
    }
}
