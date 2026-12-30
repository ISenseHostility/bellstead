package com.isensehostility.bellstead.village;

import java.util.function.Predicate;

import com.isensehostility.bellstead.Bellstead;
import com.isensehostility.bellstead.Game;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Counting and moving items between villagers and their stores. Items are only ever moved, never copied. */
public final class Goods {
    /** Food that villagers eat besides what the base game lets them, such as fish. */
    private static final TagKey<Item> MEALS = TagKey.create(Registries.ITEM, Bellstead.id("villager_meals"));
    /** What the village really produces, so a trade only goes through if the family has it. */
    private static final TagKey<Item> FROM_STOCK = TagKey.create(Registries.ITEM, Bellstead.id("traded_from_stock"));
    /** How much everyone eats in a day. A loaf of bread is worth 4. */
    public static final int DAILY_FOOD = 3;

    private Goods() {
    }

    /** Puts as much of the stack away as fits. The stack is left holding the rest. */
    public static void put(Container store, ItemStack stack) {
        for (boolean ontoOthers : new boolean[] { true, false }) {
            for (int slot = 0; slot < store.getContainerSize() && !stack.isEmpty(); slot++) {
                ItemStack there = store.getItem(slot);
                if (ontoOthers && Game.isSame(there, stack)) {
                    int moved = Math.min(stack.getCount(), Game.mostPerSlot(store, there) - there.getCount());
                    if (moved > 0) {
                        there.grow(moved);
                        stack.shrink(moved);
                    }
                } else if (!ontoOthers && there.isEmpty() && store.canPlaceItem(slot, stack)) {
                    store.setItem(slot, stack.split(Game.mostPerSlot(store, stack)));
                }
            }
        }
        store.setChanged();
    }

    /** Moves everything that matches and fits from one store to another. */
    public static void move(Container from, Container to, Predicate<ItemStack> which) {
        for (int slot = 0; slot < from.getContainerSize(); slot++) {
            ItemStack stack = from.getItem(slot);
            if (!stack.isEmpty() && which.test(stack)) {
                put(to, stack);
                if (stack.isEmpty()) {
                    from.setItem(slot, ItemStack.EMPTY);
                }
            }
        }
        from.setChanged();
    }

    /** Moves up to {@code amount} matching items. */
    public static void move(Container from, Container to, Predicate<ItemStack> which, int amount) {
        int left = amount;
        for (int slot = 0; slot < from.getContainerSize() && left > 0; slot++) {
            ItemStack stack = from.getItem(slot);
            if (!stack.isEmpty() && which.test(stack)) {
                ItemStack taken = from.removeItem(slot, left);
                left -= taken.getCount();
                put(to, taken);
                if (!taken.isEmpty()) {
                    left += taken.getCount();
                    put(from, taken);
                    break;
                }
            }
        }
        from.setChanged();
    }

    /** Uses up to {@code amount} matching items, and returns how many there were. */
    public static int take(Container store, Predicate<ItemStack> which, int amount) {
        int left = amount;
        for (int slot = 0; slot < store.getContainerSize() && left > 0; slot++) {
            if (!store.getItem(slot).isEmpty() && which.test(store.getItem(slot))) {
                left -= store.removeItem(slot, left).getCount();
            }
        }
        return amount - left;
    }

    /** Eats food worth at least the given amount, or whatever there is. Returns how much it was worth. */
    public static int eat(Container store, int nourishment) {
        int eaten = 0;
        for (int slot = 0; slot < store.getContainerSize(); slot++) {
            while (eaten < nourishment && isFood(store.getItem(slot))) {
                eaten += nourishment(store.removeItem(slot, 1));
            }
        }
        return eaten;
    }

    /** Whether the whole stack would fit. */
    public static boolean hasRoom(Container store, ItemStack stack) {
        int left = stack.getCount();
        for (int slot = 0; slot < store.getContainerSize() && left > 0; slot++) {
            ItemStack there = store.getItem(slot);
            if (there.isEmpty() && store.canPlaceItem(slot, stack)) {
                left -= Game.mostPerSlot(store, stack);
            } else if (Game.isSame(there, stack)) {
                left -= Game.mostPerSlot(store, there) - there.getCount();
            }
        }
        return left <= 0;
    }

    public static boolean isFromStock(ItemStack stack) {
        return stack.is(Items.EMERALD) || stack.is(FROM_STOCK);
    }

    public static int count(Container store, Predicate<ItemStack> which) {
        int count = 0;
        for (ItemStack stack : Game.stacks(store)) {
            if (!stack.isEmpty() && which.test(stack)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    public static boolean isEmpty(Container store, Predicate<ItemStack> which) {
        return count(store, which) == 0;
    }

    public static int emptySlots(Container store) {
        int empty = 0;
        for (ItemStack stack : Game.stacks(store)) {
            empty += stack.isEmpty() ? 1 : 0;
        }
        return empty;
    }

    /** How filling one of these is, on the scale where a villager needs 12 to have a child. 0 for anything else. */
    public static int nourishment(ItemStack stack) {
        int vanilla = Game.villagerFood(stack);
        return vanilla > 0 ? vanilla : stack.is(MEALS) ? Game.playerFood(stack) : 0;
    }

    public static boolean isFood(ItemStack stack) {
        return nourishment(stack) > 0;
    }

    public static int nourishment(Container store) {
        int total = 0;
        for (ItemStack stack : Game.stacks(store)) {
            total += nourishment(stack) * stack.getCount();
        }
        return total;
    }
}
