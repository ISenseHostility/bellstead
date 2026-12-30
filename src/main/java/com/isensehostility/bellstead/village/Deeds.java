package com.isensehostility.bellstead.village;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.isensehostility.bellstead.Bellstead;
import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.Game;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import org.jspecify.annotations.Nullable;

/** Notices what players do in a village, and lets the village take it to heart. */
public final class Deeds {
    private static final int TRADE = 1;
    private static final int MONSTER = 1;
    private static final int RAIDER = 2;
    private static final int CURE = 20;
    private static final int RAID = 30;
    private static final int HIT = -5;
    private static final int KILL = -35;
    private static final int GOLEM = -15;
    private static final int THEFT = -3;
    private static final int WORST_THEFT = -25;
    private static final int BEST_GIFT = 6;
    private static final double SIGHT = 16;
    /** Presents are handed out during the day by people who can easily spare something. */
    private static final int MORNING = 1000;
    private static final int EVENING = 11000;
    private static final double PRESENT_RANGE = 6;
    private static final int EMERALDS_TO_SPARE = 24;
    private static final int DAYS_TO_SPARE = 4;
    private static final int PRESENT_OF_FOOD = 12;

    /** What was where when a player opened a family's chest. */
    private record Visit(AbstractContainerMenu menu, Village village, House house, Map<Item, Integer> chest, Map<Item, Integer> player) {
    }

    private static final Map<UUID, Visit> VISITS = new HashMap<>();

    private Deeds() {
    }

    static void reset() {
        VISITS.clear();
    }

    private static MutableComponent text(String key, Object... args) {
        return Component.translatable(Bellstead.MODID + ".reputation." + key, args);
    }

    /** The village a player is in at the moment. */
    private static @Nullable Village villageAt(ServerLevel level, BlockPos pos) {
        VillagesData data = Config.reputation() ? VillagesData.get(level) : null;
        Village village = data == null ? null : data.villageAt(pos, Config.villageRadius());
        return village == null || village.living().isEmpty() ? null : village;
    }

    /** The village of a villager who takes part in its life, or of anyone else who is counted among its people. */
    private static @Nullable Village villageOf(ServerLevel level, Villager villager) {
        VillagesData data = Config.reputation() ? VillagesData.get(level) : null;
        VillagesData.Entry entry = data == null ? null : data.find(villager.getUUID());
        return entry == null ? null : entry.village();
    }

    public static Reputation.Level opinionOf(ServerLevel level, Villager villager, Player player) {
        Village village = villageOf(level, villager);
        return village == null ? Reputation.Level.NEUTRAL : village.reputation.level(player.getUUID());
    }

    private static void remember(ServerLevel level, Village village, ServerPlayer player, int points) {
        tell(village, player, village.reputation.change(player.getUUID(), points));
        VillagesData.get(level).setDirty();
    }

    private static void appreciate(ServerLevel level, Village village, ServerPlayer player, int points) {
        tell(village, player, village.reputation.earn(player.getUUID(), points, Market.day(level)));
        VillagesData.get(level).setDirty();
    }

    private static void tell(Village village, ServerPlayer player, boolean hasChanged) {
        if (hasChanged) {
            Reputation.Level now = village.reputation.level(player.getUUID());
            player.sendSystemMessage(text("now." + now.name().toLowerCase(Locale.ROOT), village.name())
                    .withStyle(now.surcharge() > 0 ? ChatFormatting.RED : now.surcharge() < 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY));
        }
    }

    static void update(ServerLevel level, Village village) {
        long today = Market.day(level);
        if (village.lastForgivingDay != today) {
            if (village.lastForgivingDay != Long.MIN_VALUE) {
                village.reputation.forgive();
            }
            village.lastForgivingDay = today;
        }
        int time = Market.timeOfDay(level);
        if (!Config.reputation() || time < MORNING || time > EVENING) {
            return;
        }
        for (ServerPlayer player : level.players()) {
            if (village.reputation.level(player.getUUID()) == Reputation.Level.HONOURED && !player.isSpectator() && !village.reputation.hasHadPresent(player.getUUID(), today)) {
                for (Villager villager : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(PRESENT_RANGE, 2, PRESENT_RANGE),
                        v -> v.isAlive() && !v.isBaby() && !v.isSleeping() && !v.isTrading() && villageOf(level, v) == village && v.hasLineOfSight(player))) {
                    if (givePresent(level, village, villager, player)) {
                        village.reputation.givePresent(player.getUUID(), today);
                        break;
                    }
                }
            }
        }
    }

    /** Something the family really has, and will not miss. */
    private static boolean givePresent(ServerLevel level, Village village, Villager villager, ServerPlayer player) {
        Resident resident = VillagesData.get(level).find(villager.getUUID()).resident();
        Household family = village.households.get(resident.household);
        Container store = family == null || resident.isStuck() ? null : Stores.of(level, village, family);
        if (store == null) {
            return false;
        }
        ItemStack present = ItemStack.EMPTY;
        if (Goods.count(store, stack -> stack.is(Items.EMERALD)) >= EMERALDS_TO_SPARE) {
            Goods.take(store, stack -> stack.is(Items.EMERALD), 1);
            present = new ItemStack(Items.EMERALD);
        } else if (Goods.nourishment(store) >= DAYS_TO_SPARE * Goods.DAILY_FOOD * family.members.size() + PRESENT_OF_FOOD) {
            for (int slot = 0; slot < store.getContainerSize() && present.isEmpty(); slot++) {
                int each = Goods.nourishment(store.getItem(slot));
                present = each == 0 ? ItemStack.EMPTY : store.removeItem(slot, Math.max(1, PRESENT_OF_FOOD / each));
            }
        }
        if (present.isEmpty()) {
            return false;
        }
        BehaviorUtils.lookAtEntity(villager, player);
        BehaviorUtils.throwItem(villager, present, player.position());
        player.sendSystemMessage(text("present", resident.name.full()).withStyle(ChatFormatting.GRAY));
        return true;
    }

    // Things that happen

    public static void onTrade(ServerLevel level, Villager villager, Player player) {
        Village village = villageOf(level, villager);
        if (village != null && player instanceof ServerPlayer customer) {
            appreciate(level, village, customer, TRADE);
        }
    }

    public static void onCured(ServerLevel level, Villager villager, ServerPlayer player) {
        Village village = villageAt(level, villager.blockPosition());
        if (village != null) {
            remember(level, village, player, CURE);
        }
    }

    public static void onRaidWon(ServerLevel level, ServerPlayer player) {
        Village village = villageAt(level, player.blockPosition());
        if (village != null) {
            remember(level, village, player, RAID);
        }
    }

    public static void onHurt(ServerLevel level, LivingEntity victim, @Nullable LivingEntity attacker) {
        if (victim instanceof Villager villager && attacker instanceof ServerPlayer player) {
            Village village = villageOf(level, villager);
            if (village != null) {
                remember(level, village, player, HIT);
            }
        }
    }

    public static void onDeath(ServerLevel level, LivingEntity victim, @Nullable LivingEntity killer) {
        VillagesData data = VillagesData.get(level);
        if (data == null) {
            return;
        }
        VillagesData.Entry entry = data.find(victim.getUUID());
        if (victim instanceof Villager && entry != null && !Ages.isTimeToGo(entry.resident(), Config.lifespan())) {
            entry.village().lastKilling = level.getGameTime();
        }
        if (killer instanceof Villager guard && victim instanceof Enemy) {
            VillagesData.Entry own = data.find(guard.getUUID());
            if (own != null) {
                Guards.onVictory(level, own.village(), own.resident(), guard);
            }
        }
        if (victim instanceof ServerPlayer player && killer instanceof Villager guard) {
            Village village = villageOf(level, guard);
            if (village != null) {
                village.reputation.settle(player.getUUID());
            }
        }
        if (!(killer instanceof ServerPlayer player)) {
            return;
        }
        Village village = victim instanceof Villager villager ? villageOf(level, villager) : villageAt(level, victim.blockPosition());
        if (village == null) {
            return;
        }
        if (victim instanceof Villager) {
            remember(level, village, player, KILL);
        } else if (victim instanceof IronGolem golem && !golem.isPlayerCreated()) {
            remember(level, village, player, GOLEM);
        } else if (victim instanceof Enemy) {
            appreciate(level, village, player, victim instanceof Raider ? RAIDER : MONSTER);
        }
    }

    // Chests

    public static void onOpened(ServerLevel level, ServerPlayer player, AbstractContainerMenu menu) {
        VISITS.remove(player.getUUID());
        Village village = menu instanceof ChestMenu ? villageAt(level, player.blockPosition()) : null;
        if (village == null) {
            return;
        }
        Container container = ((ChestMenu) menu).getContainer();
        for (House house : village.houses.values()) {
            if (house.chest != null && isLivedIn(village, house) && level.isLoaded(house.chest) && level.getBlockEntity(house.chest) instanceof ChestBlockEntity chest
                    && (container == chest || container instanceof CompoundContainer both && both.contains(chest))) {
                VISITS.put(player.getUUID(), new Visit(menu, village, house, count(container), belongings(player, menu)));
                return;
            }
        }
    }

    private static boolean isLivedIn(Village village, House house) {
        return village.households.containsKey(house.chestOwner);
    }

    public static void onClosed(ServerLevel level, ServerPlayer player, AbstractContainerMenu menu) {
        Visit visit = VISITS.remove(player.getUUID());
        if (visit == null || visit.menu != menu || !isLivedIn(visit.village, visit.house)) {
            return;
        }
        // The family may be putting things away at the same time, so only what changed hands counts.
        Map<Item, Integer> chest = count(((ChestMenu) menu).getContainer());
        Map<Item, Integer> own = belongings(player, menu);
        double taken = 0;
        double given = 0;
        for (Item item : itemsOf(visit, chest, own)) {
            int out = visit.chest.getOrDefault(item, 0) - chest.getOrDefault(item, 0);
            int in = own.getOrDefault(item, 0) - visit.player.getOrDefault(item, 0);
            taken += value(item, Math.max(0, Math.min(out, in)));
            given += value(item, Math.max(0, Math.min(-out, -in)));
        }
        if (taken > given) {
            onStolen(level, visit.village, visit.house, player, taken - given);
        } else if (given - taken >= 1) {
            appreciate(level, visit.village, player, (int) Math.min(BEST_GIFT, given - taken));
        }
    }

    private static Set<Item> itemsOf(Visit visit, Map<Item, Integer> chest, Map<Item, Integer> own) {
        Set<Item> all = new HashSet<>(visit.chest.keySet());
        all.addAll(chest.keySet());
        all.retainAll(union(visit.player.keySet(), own.keySet()));
        return all;
    }

    private static Set<Item> union(Set<Item> a, Set<Item> b) {
        Set<Item> all = new HashSet<>(a);
        all.addAll(b);
        return all;
    }

    /** Breaking a chest is no different from emptying it. */
    public static void onBroken(ServerLevel level, BlockPos pos, @Nullable Player player) {
        Village village = player instanceof ServerPlayer && level.getBlockEntity(pos) instanceof ChestBlockEntity ? villageAt(level, pos) : null;
        if (village != null) {
            for (House house : village.houses.values()) {
                if (pos.equals(house.chest) && isLivedIn(village, house) && level.getBlockEntity(pos) instanceof ChestBlockEntity chest) {
                    double value = 1;
                    for (Map.Entry<Item, Integer> entry : count(chest).entrySet()) {
                        value += value(entry.getKey(), entry.getValue());
                    }
                    onStolen(level, village, house, (ServerPlayer) player, value);
                }
            }
        }
    }

    /** What nobody sees, nobody minds. */
    private static void onStolen(ServerLevel level, Village village, House house, ServerPlayer player, double value) {
        List<Villager> witnesses = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(SIGHT),
                v -> v.isAlive() && !v.isSleeping() && villageOf(level, v) == village && v.hasLineOfSight(player));
        if (!witnesses.isEmpty()) {
            Villager witness = witnesses.get(0);
            level.broadcastEntityEvent(witness, EntityEvent.VILLAGER_ANGRY);
            player.sendSystemMessage(text("seen", VillagesData.get(level).find(witness.getUUID()).resident().name.full(), village.households.get(house.chestOwner).name)
                    .withStyle(ChatFormatting.RED));
            remember(level, village, player, Math.max(WORST_THEFT, THEFT - (int) Math.ceil(value)));
        }
    }

    private static Map<Item, Integer> count(Container container) {
        Map<Item, Integer> amounts = new HashMap<>();
        for (ItemStack stack : Game.stacks(container)) {
            if (!stack.isEmpty()) {
                amounts.merge(stack.getItem(), stack.getCount(), Integer::sum);
            }
        }
        return amounts;
    }

    private static Map<Item, Integer> belongings(ServerPlayer player, AbstractContainerMenu menu) {
        Map<Item, Integer> amounts = count(player.getInventory());
        ItemStack held = menu.getCarried();
        if (!held.isEmpty()) {
            amounts.merge(held.getItem(), held.getCount(), Integer::sum);
        }
        return amounts;
    }

    /** Roughly what it would cost at the market, in emeralds. */
    private static double value(Item item, int amount) {
        ItemStack one = new ItemStack(item);
        return amount * (one.is(Items.EMERALD) ? 1 : Goods.isFood(one) ? Goods.nourishment(one) / 24.0 : 0.125);
    }
}
