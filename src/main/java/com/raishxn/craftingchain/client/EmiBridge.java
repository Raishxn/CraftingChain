package com.raishxn.craftingchain.client;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.VanillaEmiRecipeCategories;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.runtime.EmiFavorite;
import dev.emi.emi.runtime.EmiFavorites;

import java.util.List;
import java.util.Objects;

/** EMI: the hovered stack or favorite, and the crafting recipes the player favorited. */
final class EmiBridge {

    private EmiBridge() {}

    static ChainClient.Target hovered() {
        var interaction = EmiApi.getHoveredStack(false);
        if (interaction.isEmpty()) return null;
        var ingredient = interaction.getStack();
        EmiRecipe recipe = interaction.getRecipeContext();
        if (recipe == null) recipe = EmiApi.getRecipeContext(ingredient);
        ItemStack stack = ingredient.getEmiStacks().stream().map(EmiStack::getItemStack)
                .filter(s -> !s.isEmpty()).findFirst().orElse(ItemStack.EMPTY);
        ResourceLocation id = isCrafting(recipe) ? recipe.getId() : null;
        if (id == null && stack.isEmpty()) return null;
        return new ChainClient.Target(id, stack.getItem());
    }

    static List<ResourceLocation> favoriteRecipes() {
        return EmiFavorites.favorites.stream().map(EmiFavorite::getRecipe).filter(EmiBridge::isCrafting)
                .map(EmiRecipe::getId).filter(Objects::nonNull).distinct().toList();
    }

    private static boolean isCrafting(EmiRecipe recipe) {
        return recipe != null && recipe.getId() != null &&
                recipe.getCategory() == VanillaEmiRecipeCategories.CRAFTING;
    }
}
