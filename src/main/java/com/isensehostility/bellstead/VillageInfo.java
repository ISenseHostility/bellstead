package com.isensehostility.bellstead;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.isensehostility.bellstead.village.Ages;
import com.isensehostility.bellstead.village.Building;
import com.isensehostility.bellstead.village.ChildPlan;
import com.isensehostility.bellstead.village.Courtship;
import com.isensehostility.bellstead.village.Goods;
import com.isensehostility.bellstead.village.Guard;
import com.isensehostility.bellstead.village.House;
import com.isensehostility.bellstead.village.Household;
import com.isensehostility.bellstead.village.Journey;
import com.isensehostility.bellstead.village.Market;
import com.isensehostility.bellstead.village.Reputation;
import com.isensehostility.bellstead.village.Resident;
import com.isensehostility.bellstead.village.Stores;
import com.isensehostility.bellstead.village.Village;
import com.isensehostility.bellstead.village.VillagesData;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** Turns village records into chat messages. */
final class VillageInfo {
    private static final String[] DIRECTIONS = { "south", "southwest", "west", "northwest", "north", "northeast", "east", "southeast" };

    private static final int MOST_GOODS_LISTED = 6;

    private VillageInfo() {
    }

    static List<Component> describeVillager(ServerLevel level, Villager villager, BlockPos from) {
        VillagesData data = VillagesData.get(level);
        VillagesData.Entry entry = data == null ? null : data.find(villager.getUUID());
        if (entry == null) {
            return List.of(text("villager.no_village").withStyle(ChatFormatting.GRAY));
        }
        Village village = entry.village();
        Resident resident = entry.resident();
        List<Component> lines = new ArrayList<>();
        Component job = resident.isAdult() ? Jobs.name(villager) : text("villager.child");
        lines.add(text("villager.title", title(resident), job, village.name()).withStyle(ChatFormatting.GOLD));

        if (Config.lifespan() > 0) {
            lines.add(resident.isAdult() ? text(resident.isElder() ? "villager.age_elder" : "villager.age", resident.age()) : text("villager.age", Ages.ofChild(villager)));
        }

        Resident partner = village.resident(resident.partner());
        if (partner != null) {
            lines.add(text("villager.partner", partner.name().full()));
        } else if (resident.isAdult()) {
            lines.add(describeCourtship(village, resident));
        }
        List<Resident> parents = resident.parents().stream().map(village::resident).filter(p -> p != null).toList();
        if (!parents.isEmpty()) {
            lines.add(text("villager.parents", names(parents)));
        }
        List<Resident> children = village.childrenOf(resident);
        if (!children.isEmpty()) {
            lines.add(text("villager.children", names(children)));
        }
        Guard guard = village.guard(resident);
        if (guard != null && guard.beaten() > 0) {
            lines.add(text("villager.guard", guard.beaten()));
        }
        lines.add(describeHome(village, resident, from));
        Building building = village.buildings().stream().filter(b -> !b.isFinished() && b.isMeantFor(resident)).findFirst().orElse(null);
        if (building != null) {
            lines.add(text(building.isExtension() ? "villager.building_upstairs" : "villager.building", (int) Math.sqrt(from.distSqr(building.front())), text("direction." + direction(from, building.front())), building.progress()));
        } else if (village.isFull() && needsHouse(village, resident)) {
            lines.add(text("villager.no_place_to_build").withStyle(ChatFormatting.YELLOW));
        }
        Household household = village.household(resident.household());
        if (household != null && partner != null) {
            ChildPlan plan = ChildPlan.of(level, village, household);
            if (plan.state() != ChildPlan.State.NONE && plan.state() != ChildPlan.State.RAISING) {
                lines.add(text("villager.child_plan." + plan.state().name().toLowerCase(Locale.ROOT), Math.min(100, 100 * plan.food() / Math.max(1, plan.needed()))));
            }
        }
        Container goods = household == null ? null : Stores.of(level, village, household);
        if (goods != null) {
            lines.add(text("villager.savings", savings(level, village, household)));
            lines.add(describeGoods(goods));
        }
        if (resident.task() != null) {
            lines.add(text("villager.task." + resident.task().name().toLowerCase(Locale.ROOT)).withStyle(ChatFormatting.GRAY));
        }
        return lines;
    }

    private static boolean needsHouse(Village village, Resident resident) {
        Household household = village.household(resident.household());
        Courtship courtship = village.courtshipOf(resident);
        return household != null && household.house() == Resident.NONE || courtship != null && courtship.isEngaged();
    }

    private static Component describeCourtship(Village village, Resident resident) {
        Courtship courtship = village.courtshipOf(resident);
        Resident sweetheart = courtship == null ? null : village.resident(courtship.other(resident));
        if (sweetheart == null) {
            return text("villager.single");
        }
        if (courtship.isEngaged()) {
            return text("villager.engaged", sweetheart.name().full());
        }
        return text(courtship.meetings() == 0 ? "villager.interested" : "villager.seeing", sweetheart.name().full(), courtship.meetings());
    }

    /** All the money a family has, whether at home or in someone's pocket. */
    private static int savings(ServerLevel level, Village village, Household household) {
        return Stores.everywhere(level, village, household).stream().mapToInt(place -> Goods.count(place, stack -> stack.is(Items.EMERALD))).sum();
    }

    private static Component describeGoods(Container goods) {
        Map<Item, Integer> amounts = new LinkedHashMap<>();
        for (ItemStack stack : Game.stacks(goods)) {
            if (!stack.isEmpty() && !stack.is(Items.EMERALD)) {
                amounts.merge(stack.getItem(), stack.getCount(), Integer::sum);
            }
        }
        if (amounts.isEmpty()) {
            return text("villager.no_goods");
        }
        MutableComponent list = Component.empty();
        amounts.entrySet().stream().sorted(Map.Entry.<Item, Integer>comparingByValue().reversed()).limit(MOST_GOODS_LISTED)
                .forEach(entry -> list.append(list.getSiblings().isEmpty() ? "" : ", ")
                        .append(text("villager.goods_entry", entry.getValue(), new ItemStack(entry.getKey()).getHoverName())));
        int more = amounts.size() - MOST_GOODS_LISTED;
        return more > 0 ? text("villager.goods_and_more", list, more) : text("villager.goods", list);
    }

    private static Component describeHome(Village village, Resident resident, BlockPos from) {
        BlockPos bed = resident.bed();
        House house = bed == null ? null : village.houseWithBed(bed);
        if (house == null) {
            return text("villager.homeless").withStyle(ChatFormatting.RED);
        }
        Household household = village.household(resident.household());
        int distance = (int) Math.sqrt(from.distSqr(bed));
        Component direction = text("direction." + direction(from, bed));
        if (household != null && household.house() == house.id) {
            return text("villager.home", house.beds().size(), distance, direction);
        }
        return text("villager.lodging", distance, direction).withStyle(ChatFormatting.YELLOW);
    }

    static List<Component> describeVillageAt(ServerLevel level, BlockPos pos, @Nullable Player player) {
        VillagesData data = VillagesData.get(level);
        Village village = data == null ? null : data.villageAt(pos, Config.villageRadius());
        return village == null ? List.of(text("village.none").withStyle(ChatFormatting.GRAY)) : describeVillage(level, village, player);
    }

    static List<Component> describeVillage(ServerLevel level, Village village, @Nullable Player player) {
        List<Component> lines = new ArrayList<>();
        lines.add(text("village.title", village.name(), village.living().size()).withStyle(ChatFormatting.GOLD));
        List<Household> families = village.households().stream().filter(h -> h.members().size() > 1).toList();
        for (Household family : families) {
            House house = village.house(family.house());
            Component names = names(village.members(family));
            lines.add(house == null
                    ? text("village.family_homeless", family.name(), names).withStyle(ChatFormatting.RED)
                    : text("village.family", family.name(), names, house.beds().size()));
        }
        List<Resident> alone = village.households().stream().filter(h -> h.members().size() == 1)
                .flatMap(h -> village.members(h).stream()).toList();
        if (!alone.isEmpty()) {
            lines.add(text("village.alone", names(alone)));
        }
        for (Courtship courtship : village.courtships()) {
            Resident a = village.resident(courtship.a);
            Resident b = village.resident(courtship.b);
            if (a != null && b != null && courtship.meetings() > 0) {
                lines.add(text(courtship.isEngaged() ? "village.engaged" : "village.seeing", a.name().given(), b.name().given()));
            }
        }
        List<Resident> guards = village.guards().stream().map(village::guardedBy).filter(r -> r != null).toList();
        if (!guards.isEmpty()) {
            lines.add(text("village.guards", names(guards)));
        }
        long lived = village.households().stream().filter(h -> h.house() != Resident.NONE).count();
        lines.add(text("village.houses", village.houses().size(), village.houses().size() - lived));
        for (Building building : village.buildings()) {
            List<Resident> owners = building.meantFor().stream().map(village::resident).filter(r -> r != null).toList();
            if (!building.isFinished()) {
                String key = building.isExtension() ? "village.upstairs" : "village.building";
                lines.add(owners.isEmpty() ? text(key, building.progress()) : text(key + "_for", names(owners), building.progress()));
            }
        }
        if (village.isFull()) {
            lines.add(text("village.full").withStyle(ChatFormatting.YELLOW));
        }
        for (Journey journey : VillagesData.get(level).journeysTo(village)) {
            lines.add(text("village.journey", names(journey.people()), journey.from()));
        }
        int emeralds = 0;
        for (Household household : village.households()) {
            emeralds += savings(level, village, household);
        }
        int perDay = Math.max(1, village.living().size() * Goods.DAILY_FOOD);
        lines.add(text("village.stores", emeralds, Stores.food(level, village) / perDay));
        Market market = Market.today(level, village);
        if (market.sales() > 0) {
            lines.add(text("village.market", market.sales(), market.turnover()));
        }
        if (player != null && Config.reputation()) {
            Reputation.Level opinion = village.reputation().level(player.getUUID());
            lines.add(text("reputation.opinion", text("reputation." + opinion.name().toLowerCase(Locale.ROOT)), village.reputation().points(player.getUUID())));
        }
        long lodging = village.living().stream().filter(r -> r.bed() != null && !livesIn(village, r)).count();
        long homeless = village.living().stream().filter(r -> r.bed() == null).count();
        if (lodging > 0) {
            lines.add(text("village.lodging", lodging).withStyle(ChatFormatting.YELLOW));
        }
        if (homeless > 0) {
            lines.add(text("village.homeless", homeless).withStyle(ChatFormatting.RED));
        }
        return lines;
    }

    private static boolean livesIn(Village village, Resident resident) {
        Household household = village.household(resident.household());
        House house = household == null ? null : village.house(household.house());
        return house != null && house.beds().contains(resident.bed());
    }

    private static String title(Resident resident) {
        return resident.name().byPlayer() ? resident.name().given() + " " + resident.name().family() : resident.name().full();
    }

    private static Component names(List<Resident> people) {
        MutableComponent list = Component.empty();
        for (int i = 0; i < people.size(); i++) {
            Resident person = people.get(i);
            Component name = Component.literal(person.name().given());
            list.append(i == 0 ? "" : ", ").append(switch (person.status()) {
                case ALIVE -> name;
                case INFECTED -> text("status.infected", name);
                case DEAD -> text("status.dead", name);
                case GONE -> text("status.gone", name);
            });
        }
        return list;
    }

    private static String direction(BlockPos from, BlockPos to) {
        // Minecraft yaw: 0 is south, 90 is west.
        double yaw = Math.toDegrees(Math.atan2(from.getX() - to.getX(), to.getZ() - from.getZ()));
        return DIRECTIONS[Math.floorMod(Math.round((float) yaw / 45), 8)];
    }

    static MutableComponent text(String key, Object... args) {
        return Component.translatable(Bellstead.MODID + "." + key, args);
    }
}
