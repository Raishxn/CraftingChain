package com.raishxn.craftingchain.server;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** One crafting step of a chain, in the order it was crafted: the 3x3 grid and what came out. Shown on the client. */
public record ChainStep(List<ItemStack> grid, ItemStack result) {

    public void write(FriendlyByteBuf buf) {
        for (int i = 0; i < 9; i++) buf.writeItem(i < grid.size() ? grid.get(i) : ItemStack.EMPTY);
        buf.writeItem(result);
    }

    public static ChainStep read(FriendlyByteBuf buf) {
        List<ItemStack> grid = new ArrayList<>(9);
        for (int i = 0; i < 9; i++) grid.add(buf.readItem());
        return new ChainStep(grid, buf.readItem());
    }
}
