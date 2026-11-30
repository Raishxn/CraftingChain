package com.raishxn.craftingchain.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.client.settings.KeyModifier;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;

import com.raishxn.craftingchain.network.ChainNetwork;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Client side: Ctrl+D (rebindable) or Ctrl+click on an item or favorite in EMI or JEI asks the server to craft it with
 * every intermediate step. Shift crafts a stack. EMI favorites that carry a recipe are crafted with that recipe and are
 * also used first for the intermediate items, like the recipes of a GTNH bookmark group.
 */
public final class ChainClient {

    public static final KeyMapping CRAFT = new KeyMapping("key.craftingchain.craft", KeyConflictContext.GUI,
            KeyModifier.CONTROL, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_D, "key.categories.craftingchain");

    /** What the player pointed at: an exact recipe, or an item to find a recipe for on the server. */
    public record Target(ResourceLocation recipe, Item item) {}

    private ChainClient() {}

    public static void init(IEventBus modBus, IEventBus forgeBus) {
        modBus.addListener((RegisterKeyMappingsEvent e) -> {
            e.register(CRAFT);
            e.register(ChainList.ADD);
            e.register(ChainList.RUN);
        });
        forgeBus.addListener(EventPriority.HIGHEST, ChainList::onKey);
        forgeBus.addListener(ChainOverlay::onRender);
        forgeBus.addListener(EventPriority.HIGHEST, ChainOverlay::onClick);
        forgeBus.addListener(EventPriority.HIGHEST, ChainClient::onKey);
        forgeBus.addListener(EventPriority.HIGHEST, ChainClient::onClick);
    }

    private static void onKey(ScreenEvent.KeyPressed.Pre event) {
        if (CRAFT.isActiveAndMatches(InputConstants.getKey(event.getKeyCode(), event.getScanCode())) &&
                craftHovered()) {
            event.setCanceled(true);
        }
    }

    private static void onClick(ScreenEvent.MouseButtonPressed.Pre event) {
        if (event.getButton() == GLFW.GLFW_MOUSE_BUTTON_LEFT && Screen.hasControlDown() && craftHovered()) {
            event.setCanceled(true);
        }
    }

    /** Crafts what the mouse is over in EMI or JEI; false when it is over nothing a viewer shows. */
    private static boolean craftHovered() {
        Target target = null;
        if (ModList.get().isLoaded("emi")) target = EmiBridge.hovered();
        if (target == null && ModList.get().isLoaded("jei")) target = JeiBridge.hovered();
        if (target == null) return false;
        request(target, Screen.hasShiftDown());
        return true;
    }

    /** Sends a craft request; {@code fullStack} crafts until a stack of the result is made. */
    public static void request(Target target, boolean fullStack) {
        if (Minecraft.getInstance().getConnection() == null) return;
        ChainNetwork.send(new ChainNetwork.CraftRequest(target.recipe(), target.item(), fullStack ? 0 : 1,
                preferredRecipes()));
    }

    /** Request used by automated tests: craft {@code item} once (no exact recipe). */
    public static void requestItem(Item item) {
        request(new Target(null, item), false);
    }

    static List<ResourceLocation> preferred() {
        return preferredRecipes();
    }

    private static List<ResourceLocation> preferredRecipes() {
        if (ModList.get().isLoaded("emi")) return EmiBridge.favoriteRecipes();
        return new ArrayList<>();
    }
}
