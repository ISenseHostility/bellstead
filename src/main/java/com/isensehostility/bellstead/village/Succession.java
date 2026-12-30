package com.isensehostility.bellstead.village;

import java.util.Comparator;

import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.Jobs;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import org.jspecify.annotations.Nullable;

/** Makes sure that what someone has learned in a long life is not lost: a villager without work takes over their job and trades. */
final class Succession {
    private Succession() {
    }

    /** Hands over to one of their own children if possible, then to someone they live with, and then to whoever is youngest. */
    static @Nullable Resident passOn(ServerLevel level, Village village, Resident old, Villager villager) {
        Holder<VillagerProfession> trade = Jobs.of(villager);
        // Without any experience there is nothing to pass on, and the workplace finds someone new by itself.
        if (!Jobs.hasTrade(villager) || villager.getOffers().isEmpty()
                || villager.getVillagerXp() == 0 && Jobs.level(villager) <= 1) {
            return null;
        }
        Resident heir = village.residents.values().stream().filter(r -> r != old && r.adult && !r.elder && r.needsBed() && isJobless(level, r))
                .min(Comparator.comparing((Resident r) -> !r.parents.contains(old.id)).thenComparing(r -> r.household != old.household)
                        .thenComparingInt(r -> r.age)).orElse(null);
        if (heir != null && level.getEntity(heir.entityId) instanceof Villager successor) {
            handOver(level, trade, villager, successor);
        }
        return heir;
    }

    private static boolean isJobless(ServerLevel level, Resident resident) {
        return level.getEntity(resident.entityId) instanceof Villager villager && villager.isAlive()
                && Jobs.is(villager, Jobs.NONE)
                && !villager.getBrain().hasMemoryValue(MemoryModuleType.JOB_SITE);
    }

    private static void handOver(ServerLevel level, Holder<VillagerProfession> trade, Villager old, Villager heir) {
        Jobs.set(heir, trade, Jobs.level(old));
        heir.setOffers(Game.copy(old.getOffers()));
        heir.setVillagerXp(old.getVillagerXp());
        heir.releasePoi(MemoryModuleType.POTENTIAL_JOB_SITE);
        heir.getBrain().eraseMemory(MemoryModuleType.POTENTIAL_JOB_SITE);
        GlobalPos workplace = old.getBrain().getMemory(MemoryModuleType.JOB_SITE).orElse(null);
        old.releasePoi(MemoryModuleType.JOB_SITE);
        old.getBrain().eraseMemory(MemoryModuleType.JOB_SITE);
        if (workplace != null && workplace.dimension() == level.dimension()
                && level.getPoiManager().take(trade.value().heldJobSite(), (type, pos) -> pos.equals(workplace.pos()), workplace.pos(), 1).isPresent()) {
            heir.getBrain().setMemory(MemoryModuleType.JOB_SITE, workplace);
        }
        // What they do all day depends on their profession.
        heir.refreshBrain(level);
    }
}
