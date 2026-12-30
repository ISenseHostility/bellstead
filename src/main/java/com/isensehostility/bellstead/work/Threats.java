package com.isensehostility.bellstead.work;

import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

import com.isensehostility.bellstead.Bellstead;
import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.village.Reputation;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/** Whom guards go after. */
final class Threats {
    /** Those that are no danger if left in peace, or that no sword can do anything about. */
    private static final TagKey<EntityType<?>> LEAVE_ALONE = TagKey.create(Registries.ENTITY_TYPE,
            Bellstead.id("guards_leave_alone"));
    private static final double SIGHT = 24;
    private static final double HEIGHT = 8;
    /** Whoever is about to attack somebody seems this much closer than they are. */
    private static final double URGENCY = 8;
    /** Guards also hear someone coming who is after a villager, even through a wall. Only as long as they could get there, since caves are full of monsters. */
    private static final double HEARING = 14;
    private static final double SAME_FLOOR = 4;

    private Threats() {
    }

    static boolean isThreat(Worker worker, LivingEntity other) {
        if (!other.isAlive() || other.isPassenger() && Game.isPutDown(other.getVehicle())) {
            return false;
        }
        if (other instanceof Player player) {
            return Config.reputation() && !player.isCreative() && !player.isSpectator() && worker.level().getDifficulty() != Difficulty.PEACEFUL
                    && worker.village().reputation().level(player.getUUID()) == Reputation.Level.HATED;
        }
        // What a player has caught or is about to cure is their business.
        return other instanceof Enemy && other instanceof Mob mob && !mob.isNoAi() && !mob.isLeashed() && !Game.is(mob, LEAVE_ALONE)
                && !(mob instanceof ZombieVillager zombie && zombie.isConverting());
    }

    /** The most urgent one that the guard knows about. */
    static @Nullable LivingEntity nearest(Worker worker, Predicate<LivingEntity> which) {
        Villager guard = worker.villager();
        List<LivingEntity> around = worker.level().getEntitiesOfClass(LivingEntity.class, guard.getBoundingBox().inflate(SIGHT, HEIGHT, SIGHT),
                other -> isThreat(worker, other) && which.test(other));
        if (around.isEmpty()) {
            return null;
        }
        around.sort(Comparator.comparingDouble(other -> guard.distanceTo(other) - (isAfterVillager(other) ? URGENCY : 0)));
        for (LivingEntity other : around) {
            if (!guard.isSleeping() && guard.hasLineOfSight(other)) {
                return other;
            }
        }
        LivingEntity heard = around.get(0);
        return isAfterVillager(heard) && guard.distanceTo(heard) <= HEARING && Math.abs(heard.getY() - guard.getY()) <= SAME_FLOOR
                && worker.hasPathTo(heard.blockPosition(), 1) ? heard : null;
    }

    private static boolean isAfterVillager(LivingEntity other) {
        return other instanceof Mob mob && mob.getTarget() instanceof AbstractVillager;
    }
}
