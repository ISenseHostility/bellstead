package com.isensehostility.bellstead.village;

import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.mixin.VillagerAccessor;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * What a family is up to when it comes to children.
 *
 * @param food   what they have, including what the parents have eaten already
 * @param needed how much they want to have before they have another child
 */
public record ChildPlan(State state, int food, int needed) {
    /** What the parents eat before a child is born, as in the base game. */
    private static final int FOOD_FOR_BIRTH = 24;
    /** How long the family should be able to feed everyone after that, including the newcomer. */
    private static final int DAYS_OF_FOOD = 3;

    public enum State {
        /** Not a couple. */
        NONE,
        /** They have a small child to look after. */
        RAISING,
        /** Their house is full, or they have none. */
        NO_ROOM,
        /** They are putting food aside. */
        SAVING,
        READY
    }

    private static final ChildPlan NONE = new ChildPlan(State.NONE, 0, 0);

    /** Whether the family needs to have more food at home than usual. */
    public boolean isWanted() {
        return state == State.SAVING || state == State.READY;
    }

    public static ChildPlan of(ServerLevel level, Village village, Household household) {
        Resident parent = village.members(household).stream().filter(r -> canHaveChild(r) && canHaveChild(village.residents.get(r.partner))).findFirst().orElse(null);
        if (parent == null) {
            return NONE;
        }
        if (village.members(household).stream().anyMatch(r -> !r.adult)) {
            return new ChildPlan(State.RAISING, 0, 0);
        }
        House house = village.houses.get(household.house);
        if (house == null || HousingPlanner.bedForChild(village, parent) == null && !(Config.villagersAddBeds() && house.ownedByVillage && house.spareRoom > 0)) {
            return new ChildPlan(State.NO_ROOM, 0, 0);
        }
        int food = foodLevel(level, parent) + foodLevel(level, village.residents.get(parent.partner));
        for (Container place : Stores.everywhere(level, village, household)) {
            food += Goods.nourishment(place);
        }
        int needed = FOOD_FOR_BIRTH + (Config.childrenNeedFood() ? DAYS_OF_FOOD * Goods.DAILY_FOOD * (household.members.size() + 1) : 0);
        return new ChildPlan(food >= needed ? State.READY : State.SAVING, food, needed);
    }

    private static boolean canHaveChild(@Nullable Resident resident) {
        return resident != null && resident.partner != Resident.NONE && resident.needsBed() && !resident.elder;
    }

    private static int foodLevel(ServerLevel level, Resident resident) {
        return level.getEntity(resident.entityId) instanceof Villager villager ? Math.min(FOOD_FOR_BIRTH / 2, ((VillagerAccessor) villager).bellstead$getFoodLevel()) : 0;
    }
}
