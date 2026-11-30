package com.raishxn.craftingchain.server;

import net.minecraft.ChatFormatting;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.crafting.IShapedRecipe;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.wrapper.InvWrapper;
import net.minecraftforge.items.wrapper.RangedWrapper;

import com.raishxn.craftingchain.CraftingChain;
import com.raishxn.craftingchain.api.CraftingChainSources;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Simulated items: the real source slots (as counts over a snapshot of each slot, so copying is cheap) and the
 * virtual items crafted on the way.
 */
final class ChainPool {

    private final List<Entry> entries;
    private final int[] counts;
    final List<ItemStack> made;

    private ChainPool(List<Entry> entries, int[] counts, List<ItemStack> made) {
        this.entries = entries;
        this.counts = counts;
        this.made = made;
    }

    static ChainPool of(List<IItemHandler> handlers) {
        List<Entry> entries = new ArrayList<>();
        Map<IItemHandler, Boolean> seen = new IdentityHashMap<>();
        for (IItemHandler handler : handlers) {
            if (seen.put(handler, true) != null) continue;
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                ItemStack stack = handler.getStackInSlot(slot);
                if (!stack.isEmpty()) entries.add(new Entry(handler, slot, stack.copy()));
            }
        }
        int[] counts = new int[entries.size()];
        for (int i = 0; i < counts.length; i++) counts[i] = entries.get(i).original.getCount();
        return new ChainPool(entries, counts, new ArrayList<>());
    }

    ChainPool copy() {
        List<ItemStack> madeCopy = new ArrayList<>(made.size());
        for (ItemStack s : made) if (!s.isEmpty()) madeCopy.add(s.copy());
        return new ChainPool(entries, counts.clone(), madeCopy);
    }

    boolean has(Ingredient ingredient) {
        for (ItemStack stack : made) if (!stack.isEmpty() && ingredient.test(stack)) return true;
        for (int i = 0; i < counts.length; i++) {
            ItemStack original = entries.get(i).original;
            if (counts[i] > 0 && !ChainCrafter.isProtected(original) && ingredient.test(original)) return true;
        }
        return false;
    }

    ItemStack take(Ingredient ingredient, ChainPlan plan) {
        for (ItemStack stack : made) {
            if (!stack.isEmpty() && ingredient.test(stack)) return stack.split(1);
        }
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] <= 0) continue;
            ItemStack original = entries.get(i).original;
            if (!ingredient.test(original)) continue;
            if (ChainCrafter.isProtected(original)) {
                plan.skippedEnchanted = true;
                continue;
            }
            counts[i]--;
            return original.copyWithCount(1);
        }
        return ItemStack.EMPTY;
    }

    int count(ItemStack like) {
        return made.stream().filter(s -> ItemStack.isSameItem(s, like)).mapToInt(ItemStack::getCount).sum();
    }

    /** Applies the simulation to the real containers; returns what goes to the player. */
    List<ItemStack> commit() {
        for (int i = 0; i < counts.length; i++) {
            Entry e = entries.get(i);
            int used = e.original.getCount() - counts[i];
            if (used <= 0) continue;
            ItemStack taken = e.handler.extractItem(e.slot, used, false);
            if (taken.getCount() != used) {
                CraftingChain.LOGGER.warn("Expected to take {} from slot {} but got {}", used, e.slot, taken);
            }
        }
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack s : made) if (!s.isEmpty()) out.add(s);
        return out;
    }

    private record Entry(IItemHandler handler, int slot, ItemStack original) {}
}
