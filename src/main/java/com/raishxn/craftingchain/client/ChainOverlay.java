package com.raishxn.craftingchain.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.ScreenEvent;

import com.raishxn.craftingchain.server.ChainStep;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Draws the chain list panel in the corner of inventory screens, and plays a crafted chain on the open crafting grid:
 * each step's items appear in the 3x3 grid and its result in the result slot, one step after another, as the GTNH
 * station does. Only drawing: the items were already crafted on the server, so closing the screen loses nothing.
 */
@OnlyIn(Dist.CLIENT)
public final class ChainOverlay {

    private static final int Y = 3, CELL = 18;
    /** The whole animation fits in about three seconds; each step lasts 2 to 8 ticks. */
    private static final int TOTAL_TICKS = 60;

    private static List<ChainStep> steps = List.of();
    private static long startTick;
    private static int stepTicks;

    private ChainOverlay() {}

    static void play(List<ChainStep> crafted) {
        var level = Minecraft.getInstance().level;
        if (crafted.isEmpty() || level == null) return;
        steps = crafted;
        startTick = level.getGameTime();
        stepTicks = Math.max(2, Math.min(8, TOTAL_TICKS / crafted.size()));
    }

    static void onRender(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof AbstractContainerScreen<?> screen)) return;
        GuiGraphics g = event.getGuiGraphics();
        drawSteps(screen, g);
        if (ChainList.ENTRIES.isEmpty()) return;
        int n = ChainList.ENTRIES.size();
        int x0 = left(screen.width, n);
        g.fill(x0 - 2, Y - 2, x0 + n * CELL + 2, Y + CELL + 2, 0xC0101418);
        g.fill(x0 - 2, Y + CELL + 1, x0 + n * CELL + 2, Y + CELL + 2, 0xFF55C8E8);
        for (int i = 0; i < n; i++) {
            var item = ChainList.ENTRIES.get(i).item();
            if (item != null) g.renderItem(new net.minecraft.world.item.ItemStack(item), x0 + i * CELL + 1, Y + 1);
        }
        int mx = event.getMouseX(), my = event.getMouseY();
        if (mx >= x0 && mx < x0 + n * CELL && my >= Y && my < Y + CELL) {
            g.renderComponentTooltip(Minecraft.getInstance().font, ChainList.tooltip(), mx, my);
        }
    }

    /** Right click on an entry of the panel takes it out of the list. */
    static void onClick(ScreenEvent.MouseButtonPressed.Pre event) {
        if (event.getButton() != GLFW.GLFW_MOUSE_BUTTON_RIGHT || ChainList.ENTRIES.isEmpty()) return;
        if (!(event.getScreen() instanceof AbstractContainerScreen<?>)) return;
        double mx = event.getMouseX(), my = event.getMouseY();
        int x0 = left(event.getScreen().width, ChainList.ENTRIES.size());
        if (my < Y || my >= Y + CELL || mx < x0) return;
        int index = (int) ((mx - x0) / CELL);
        if (index < ChainList.ENTRIES.size()) {
            ChainList.remove(index);
            event.setCanceled(true);
        }
    }

    /** The panel sits at the top centre: EMI keeps its favorites on the left and its search at the bottom. */
    private static int left(int screenWidth, int entries) {
        return (screenWidth - entries * CELL) / 2;
    }

    private static void drawSteps(AbstractContainerScreen<?> screen, GuiGraphics g) {
        var level = Minecraft.getInstance().level;
        if (steps.isEmpty() || level == null) return;
        int index = (int) ((level.getGameTime() - startTick) / stepTicks);
        if (index >= steps.size()) {
            steps = List.of();
            return;
        }
        Slot[] grid = new Slot[9];
        Slot result = null;
        for (Slot slot : screen.getMenu().slots) {
            if (!slot.isActive()) continue;
            if (slot instanceof ResultSlot) result = slot;
            else if (slot.container instanceof CraftingContainer c && c.getContainerSize() == 9 &&
                    slot.getContainerSlot() < 9) grid[slot.getContainerSlot()] = slot;
        }
        if (result == null || grid[0] == null) return;
        ChainStep step = steps.get(index);
        int left = screen.getGuiLeft(), top = screen.getGuiTop();
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        for (int i = 0; i < 9; i++) {
            if (grid[i] == null || step.grid().get(i).isEmpty()) continue;
            g.fill(left + grid[i].x, top + grid[i].y, left + grid[i].x + 16, top + grid[i].y + 16, 0x6055C8E8);
            g.renderItem(step.grid().get(i), left + grid[i].x, top + grid[i].y);
        }
        g.fill(left + result.x - 4, top + result.y - 4, left + result.x + 20, top + result.y + 20, 0x8055C8E8);
        g.renderItem(step.result(), left + result.x, top + result.y);
        g.renderItemDecorations(Minecraft.getInstance().font, step.result(), left + result.x, top + result.y);
        g.pose().popPose();
    }
}
