package com.raishxn.craftingchain.client;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import com.raishxn.craftingchain.CraftingChain;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.runtime.IJeiRuntime;

/** JEI: the item under the mouse in the ingredient list or the bookmarks. JEI 15 bookmarks carry no recipe. */
@JeiPlugin
public final class JeiBridge implements IModPlugin {

    private static IJeiRuntime runtime;

    @Override
    public ResourceLocation getPluginUid() {
        return CraftingChain.id("jei");
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        runtime = jeiRuntime;
    }

    @Override
    public void onRuntimeUnavailable() {
        runtime = null;
    }

    static ChainClient.Target hovered() {
        if (runtime == null) return null;
        // JEI 15 returns the ingredient or null.
        ItemStack stack = runtime.getIngredientListOverlay().getIngredientUnderMouse(VanillaTypes.ITEM_STACK);
        if (stack == null) stack = runtime.getBookmarkOverlay().getIngredientUnderMouse(VanillaTypes.ITEM_STACK);
        return stack == null || stack.isEmpty() ? null : new ChainClient.Target(null, stack.getItem());
    }
}
