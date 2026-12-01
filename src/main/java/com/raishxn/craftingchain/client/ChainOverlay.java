package com.raishxn.craftingchain.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.ScreenEvent;

import org.lwjgl.glfw.GLFW;


/**
 * Draws the chain list panel at the top of inventory screens and plays the click when a chain is crafted.
 */
@OnlyIn(Dist.CLIENT)
public final class ChainOverlay {

    private static final int Y = 3, CELL = 18;

    private ChainOverlay() {}

    /**
     * EN: A finished chain only plays the click, as GTNH's NEI does when its autocraft ends. The items are already in
     * the inventory, so nothing is drawn on the crafting grid afterwards.
     * PT: Uma cadeia pronta só toca o clique, como o NEI do GTNH faz ao terminar o autocraft. Os itens já estão no
     * inventário, então nada é desenhado na grade depois.
     * ZH: 链条完成后只播放点击声，与 GTNH 的 NEI 自动合成结束时相同。物品已在背包中，之后不在合成格上绘制任何内容。
     */
    static void crafted() {
        Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance
                .forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    static void onRender(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof AbstractContainerScreen<?> screen)) return;
        GuiGraphics g = event.getGuiGraphics();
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
}
