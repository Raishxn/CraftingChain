package com.raishxn.craftingchain.server;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.wrapper.InvWrapper;
import net.minecraftforge.items.wrapper.RangedWrapper;

import com.raishxn.craftingchain.api.CraftingChainSources;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The player's chain list, as in the GTNH bookmark group "Crafting Chain": every entry crafted once, in order, sharing
 * one pool, so a later entry can use what an earlier one made. A preview only reports; a run crafts all or nothing.
 */
public final class ChainRun {

    /** An entry of the list: an exact recipe (a favorite) or an item to find a recipe for. */
    public record Target(ResourceLocation recipe, Item item) {}

    /** What the client shows: results, missing base items, remainders, and the steps when it was crafted. */
    public record Report(boolean crafted, List<ItemStack> results, List<ItemStack> missing,
                         List<ItemStack> remainders, List<ChainStep> steps) {}

    private ChainRun() {}

    public static Report run(ServerPlayer player, List<Target> targets, boolean preview,
                             List<ResourceLocation> preferred) {
        var level = player.level();
        var manager = level.getRecipeManager();
        ChainCrafter.index(manager, level.registryAccess());
        List<IItemHandler> sources = new ArrayList<>();
        sources.add(new RangedWrapper(new InvWrapper(player.getInventory()), 0, 36));
        sources.addAll(CraftingChainSources.extraSources(player));
        var favorites = new HashSet<>(preferred);

        ChainPlan plan = new ChainPlan(level, favorites, ChainPool.of(sources), false);
        List<Item> wanted = new ArrayList<>();
        boolean all = true;
        for (Target target : targets) {
            CraftingRecipe root = recipe(manager, target);
            Item item = root != null ? root.getResultItem(level.registryAccess()).getItem() : target.item();
            if (item == null || item == Items.AIR) continue;
            wanted.add(item);
            ChainPool before = plan.pool.copy();
            int stepsBefore = plan.steps;
            boolean ok = root != null ? plan.craftOnce(root, new ArrayDeque<>()) :
                    plan.craftIngredient(Ingredient.of(item), new ArrayDeque<>());
            if (!ok) {
                plan.pool = before;
                plan.steps = stepsBefore;
                plan.trim();
                all = false;
            }
        }

        List<ItemStack> missing = new ArrayList<>();
        if (!all) {
            ChainPlan report = new ChainPlan(level, favorites, ChainPool.of(sources), true);
            for (Target target : targets) {
                CraftingRecipe root = recipe(manager, target);
                if (root != null) report.craftOnce(root, new ArrayDeque<>());
                else if (target.item() != null) report.craftIngredient(Ingredient.of(target.item()), new ArrayDeque<>());
            }
            report.missing.forEach((item, count) -> missing.add(new ItemStack(item, count)));
        }

        Map<Item, Integer> results = new LinkedHashMap<>();
        Map<Item, Integer> remainders = new LinkedHashMap<>();
        for (ItemStack stack : plan.pool.made) {
            if (stack.isEmpty()) continue;
            (wanted.contains(stack.getItem()) ? results : remainders).merge(stack.getItem(), stack.getCount(),
                    Integer::sum);
        }
        if (preview || !all) {
            if (!preview) {
                ChainCrafter.send(player, Component.translatable("craftingchain.message.chain_missing",
                        ChainCrafter.describe(asMap(missing))).withStyle(ChatFormatting.RED));
            }
            return new Report(false, stacks(results), missing, stacks(remainders), List.of());
        }
        for (ItemStack stack : plan.pool.commit()) {
            if (!player.getInventory().add(stack)) player.drop(stack, false);
        }
        player.containerMenu.broadcastChanges();
        ChainCrafter.send(player, Component.translatable("craftingchain.message.chain_crafted", plan.steps)
                .withStyle(ChatFormatting.GREEN));
        return new Report(true, stacks(results), missing, stacks(remainders), List.copyOf(plan.recorded));
    }

    private static CraftingRecipe recipe(net.minecraft.world.item.crafting.RecipeManager manager, Target target) {
        if (target.recipe() == null) return null;
        return manager.byKey(target.recipe()).filter(r -> r instanceof CraftingRecipe).map(r -> (CraftingRecipe) r)
                .orElse(null);
    }

    private static List<ItemStack> stacks(Map<Item, Integer> counts) {
        List<ItemStack> out = new ArrayList<>();
        counts.forEach((item, count) -> out.add(new ItemStack(item, count)));
        return out;
    }

    private static Map<Item, Integer> asMap(List<ItemStack> stacks) {
        Map<Item, Integer> map = new LinkedHashMap<>();
        for (ItemStack s : stacks) map.merge(s.getItem(), s.getCount(), Integer::sum);
        return map;
    }
}
