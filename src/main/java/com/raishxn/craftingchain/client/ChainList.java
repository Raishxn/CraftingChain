package com.raishxn.craftingchain.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.client.settings.KeyModifier;
import net.minecraftforge.fml.ModList;

import com.mojang.blaze3d.platform.InputConstants;
import com.raishxn.craftingchain.network.ChainNetwork;
import com.raishxn.craftingchain.server.ChainRun;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * The chain list, after the "Crafting Chain" bookmark group of GTNH's NEI: Shift+A over an item or recipe adds it,
 * the panel in the corner of inventory screens shows it with what it makes, lacks and leaves, Shift+C crafts it all,
 * and a right click on an entry takes it out. The list lives on the client for the session.
 */
@OnlyIn(Dist.CLIENT)
public final class ChainList {

    public static final KeyMapping ADD = new KeyMapping("key.craftingchain.add", KeyConflictContext.GUI,
            KeyModifier.SHIFT, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_A, "key.categories.craftingchain");
    public static final KeyMapping RUN = new KeyMapping("key.craftingchain.run", KeyConflictContext.GUI,
            KeyModifier.SHIFT, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_C, "key.categories.craftingchain");

    static final List<ChainClient.Target> ENTRIES = new ArrayList<>();
    /** The last preview the server sent, or null until it answers. */
    static ChainRun.Report preview;

    private ChainList() {}

    static void onKey(ScreenEvent.KeyPressed.Pre event) {
        var key = InputConstants.getKey(event.getKeyCode(), event.getScanCode());
        if (event.getScreen().getFocused() instanceof EditBox) return;
        if (ADD.isActiveAndMatches(key)) {
            ChainClient.Target target = null;
            if (ModList.get().isLoaded("emi")) target = EmiBridge.hovered();
            if (target == null && ModList.get().isLoaded("jei")) target = JeiBridge.hovered();
            if (target != null) {
                ENTRIES.add(target);
                requestPreview();
                event.setCanceled(true);
            }
        } else if (RUN.isActiveAndMatches(key) && !ENTRIES.isEmpty()) {
            ChainNetwork.send(new ChainNetwork.ChainRequest(targets(), false, ChainClient.preferred()));
            event.setCanceled(true);
        }
    }

    static void remove(int index) {
        if (index < 0 || index >= ENTRIES.size()) return;
        ENTRIES.remove(index);
        preview = null;
        if (!ENTRIES.isEmpty()) requestPreview();
    }

    static void requestPreview() {
        if (Minecraft.getInstance().getConnection() == null || ENTRIES.isEmpty()) return;
        ChainNetwork.send(new ChainNetwork.ChainRequest(targets(), true, ChainClient.preferred()));
    }

    private static List<ChainRun.Target> targets() {
        return ENTRIES.stream().map(t -> new ChainRun.Target(t.recipe(), t.item())).toList();
    }

    /** The server's answer: a preview updates the tooltip, a crafted chain is shown on the grid. */
    public static void onReply(ChainRun.Report report) {
        if (report.crafted()) {
            ChainOverlay.play(report.steps());
            if (!ENTRIES.isEmpty()) requestPreview();
        } else {
            preview = report;
        }
    }

    /** Lines of the panel's tooltip, in the order of the GTNH bookmark group. */
    static List<Component> tooltip() {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("craftingchain.chain.title").withStyle(ChatFormatting.AQUA));
        if (preview == null) return lines;
        section(lines, "craftingchain.chain.results", preview.results(), ChatFormatting.WHITE);
        if (preview.missing().isEmpty()) {
            lines.add(Component.translatable("craftingchain.chain.available").withStyle(ChatFormatting.GREEN));
        } else {
            section(lines, "craftingchain.chain.missing", preview.missing(), ChatFormatting.RED);
        }
        section(lines, "craftingchain.chain.remainders", preview.remainders(), ChatFormatting.GRAY);
        lines.add(Component.translatable("craftingchain.chain.hint").withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    private static void section(List<Component> lines, String key, List<ItemStack> stacks, ChatFormatting color) {
        if (stacks.isEmpty()) return;
        lines.add(Component.translatable(key).withStyle(color));
        for (ItemStack stack : stacks) {
            lines.add(Component.literal("  " + stack.getCount() + "× ").append(stack.getHoverName())
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    static boolean isInventory(Object screen) {
        return screen instanceof AbstractContainerScreen<?>;
    }
}
