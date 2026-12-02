package com.raishxn.craftingchain.server;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** One crafting step of a chain, in crafting order: the recipe, the 3x3 grid and what comes out. */
public record ChainStep(ResourceLocation recipe, List<ItemStack> grid, ItemStack result) {

    public void write(FriendlyByteBuf buf) {
        buf.writeResourceLocation(recipe);
        for (int i = 0; i < 9; i++) buf.writeItem(i < grid.size() ? grid.get(i) : ItemStack.EMPTY);
        buf.writeItem(result);
    }

    public static ChainStep read(FriendlyByteBuf buf) {
        ResourceLocation recipe = buf.readResourceLocation();
        List<ItemStack> grid = new ArrayList<>(9);
        for (int i = 0; i < 9; i++) grid.add(buf.readItem());
        return new ChainStep(recipe, grid, buf.readItem());
    }
}
