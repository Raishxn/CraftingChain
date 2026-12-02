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

/** One planning run over a simulated pool. */
final class ChainPlan {

    private final Level level;
    private final Set<ResourceLocation> favorites;
    private final boolean report;
    ChainPool pool;
    int nodes;
    int steps;
    boolean tooDeep;
    boolean skippedEnchanted;
    /** Steps in crafting order; trimmed back with {@link #steps} when a branch is undone. */
    final List<ChainStep> recorded = new ArrayList<>();
    final Map<Item, Integer> missing = new LinkedHashMap<>();

    ChainPlan(Level level, Set<ResourceLocation> favorites, ChainPool pool, boolean report) {
        this.level = level;
        this.favorites = favorites;
        this.pool = pool;
        this.report = report;
    }

    /** Crafts {@code recipe} once into the pool, crafting what it lacks first. */
    boolean craftOnce(CraftingRecipe recipe, Deque<Item> path) {
        TransientCraftingContainer grid = new TransientCraftingContainer(ChainCrafter.NO_MENU, 3, 3);
        List<Ingredient> ingredients = recipe.getIngredients();
        int width = recipe instanceof IShapedRecipe<?> shaped ? shaped.getRecipeWidth() : 3;
        int next = 0;
        for (int i = 0; i < ingredients.size(); i++) {
            Ingredient ingredient = ingredients.get(i);
            int slot = recipe instanceof IShapedRecipe<?> ? (i / width) * 3 + i % width : next++;
            if (ingredient.isEmpty()) continue;
            if (slot >= 9) return false;
            ItemStack got = take(ingredient);
            if (got.isEmpty()) {
                if (!craftIngredient(ingredient, path)) return false;
                got = take(ingredient);
                if (got.isEmpty()) return false;
            }
            grid.setItem(slot, got);
        }
        if (!recipe.matches(grid, level)) return false;
        ItemStack out = recipe.assemble(grid, level.registryAccess());
        if (out.isEmpty()) return false;
        NonNullList<ItemStack> remaining = recipe.getRemainingItems(grid);
        List<ItemStack> shown = new ArrayList<>(9);
        for (int i = 0; i < 9; i++) shown.add(grid.getItem(i).copy());
        recorded.add(new ChainStep(recipe.getId(), shown, out.copy()));
        pool.made.add(out);
        for (ItemStack stack : remaining) if (!stack.isEmpty()) pool.made.add(stack);
        steps++;
        return true;
    }

    /** Takes one item matching the ingredient: crafted intermediates first, then the sources. */
    private ItemStack take(Ingredient ingredient) {
        return pool.take(ingredient, this);
    }

    /**
     * Crafts something matching {@code ingredient} into the pool, trying each recipe that makes it. In the report
     * pass a missing base item is counted and assumed present, so the message lists everything that is missing;
     * that pass follows one recipe and skips those that loop back (ingot from block, ingot from nuggets), whose
     * inputs are the ingredient itself in another form.
     */
    boolean craftIngredient(Ingredient ingredient, Deque<Item> path) {
        List<CraftingRecipe> candidates = candidates(ingredient, path);
        if (path.size() >= ChainCrafter.MAX_DEPTH) {
            tooDeep = true;
            candidates = List.of();
        }
        if (report) {
            // An option nobody crafts (a log, an ore) is what the player is missing: don't craft another option.
            ItemStack[] all = ingredient.getItems();
            boolean baseOption = all.length > 0 && !ChainCrafter.recipesByResult.containsKey(all[0].getItem());
            candidates = baseOption ? List.of() :
                    candidates.stream().filter(r -> !circular(r)).limit(1).toList();
        }
        int branchStart = nodes;
        for (CraftingRecipe recipe : candidates) {
            if (++nodes > ChainCrafter.MAX_NODES || nodes - branchStart > ChainCrafter.BRANCH_NODES) break;
            ChainPool snapshot = pool.copy();
            int stepsBefore = steps;
            Map<Item, Integer> missingBefore = new LinkedHashMap<>(missing);
            path.push(recipe.getResultItem(level.registryAccess()).getItem());
            boolean ok = craftOnce(recipe, path);
            if (ChainCrafter.TRACE) {
                CraftingChain.LOGGER.info("{}{} {} (nodes {})", "  ".repeat(path.size()),
                        ok ? "ok" : "no", recipe.getId(), nodes);
            }
            path.pop();
            if (ok) return true;
            pool = snapshot;
            steps = stepsBefore;
            trim();
            // The report pass follows a single recipe and keeps what it found missing even if the recipe
            // still fails at the end (a virtual tool may not match), so the player learns what to bring.
            if (!report) {
                missing.clear();
                missing.putAll(missingBefore);
            }
        }
        if (!report) return false;
        ItemStack[] options = ingredient.getItems();
        Item base = options.length > 0 ? options[0].getItem() : Items.BARRIER;
        missing.merge(base, 1, Integer::sum);
        pool.made.add(new ItemStack(base));
        return true;
    }

    /** True when an input of {@code recipe} is itself crafted from what {@code recipe} makes. */
    private boolean circular(CraftingRecipe recipe) {
        ItemStack made = recipe.getResultItem(level.registryAccess());
        for (Ingredient ingredient : recipe.getIngredients()) {
            for (ItemStack option : ingredient.getItems()) {
                for (CraftingRecipe back : ChainCrafter.recipesByResult.getOrDefault(option.getItem(), List.of())) {
                    for (Ingredient input : back.getIngredients()) {
                        if (input.test(made)) return true;
                    }
                }
            }
        }
        return false;
    }

    private List<CraftingRecipe> candidates(Ingredient ingredient, Deque<Item> path) {
        List<CraftingRecipe> found = new ArrayList<>();
        Set<Item> seen = new HashSet<>();
        for (ItemStack option : ingredient.getItems()) {
            if (!seen.add(option.getItem()) || path.contains(option.getItem())) continue;
            found.addAll(ChainCrafter.recipesByResult.getOrDefault(option.getItem(), List.of()));
        }
        // The player's favorited recipes come first, like the recipes of a GTNH bookmark group; then the ones
        // whose inputs are already at hand (a log before a saw that would have to be crafted).
        Map<CraftingRecipe, Integer> lacking = new IdentityHashMap<>();
        for (CraftingRecipe recipe : found) lacking.put(recipe, lacking(recipe));
        found.sort(java.util.Comparator
                .comparing((CraftingRecipe r) -> !favorites.contains(r.getId()))
                .thenComparingInt(lacking::get));
        return found;
    }

    /** How many inputs of {@code recipe} nothing in the pool matches (quantities ignored). */
    private int lacking(CraftingRecipe recipe) {
        int count = 0;
        for (Ingredient ingredient : recipe.getIngredients()) {
            if (!ingredient.isEmpty() && !pool.has(ingredient)) count++;
        }
        return count;
    }

    /** Drops the recorded steps of an undone branch, so {@link #recorded} keeps exactly {@link #steps} steps. */
    void trim() {
        while (recorded.size() > steps) recorded.remove(recorded.size() - 1);
    }
}
