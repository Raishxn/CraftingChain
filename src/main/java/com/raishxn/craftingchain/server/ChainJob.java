package com.raishxn.craftingchain.server;

import net.minecraft.ChatFormatting;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.wrapper.InvWrapper;
import net.minecraftforge.items.wrapper.RangedWrapper;

import com.raishxn.craftingchain.CraftingChain;
import com.raishxn.craftingchain.api.CraftingChainSources;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Crafts a planned chain one step at a time, like the crafting chain of GTNH's NEI: the inputs of a step go into the
 * open crafting grid, the result shows, then it is taken and the next step starts. With no grid open (or one too small
 * for the step) the same happens on a hidden grid. A fake player crafts the whole chain at once.
 * <p>
 * EN: The plan already proved the whole chain closes, so each step only re-checks what the player may have moved
 * meanwhile; when a step can no longer be made the chain stops there and everything crafted so far stays.
 * PT: O plano já provou que a cadeia fecha, então cada passo só reconfere o que o jogador pode ter mexido no meio;
 * se um passo não dá mais para fazer, a cadeia para ali e o que já foi craftado fica.
 * ZH: 计划已证明整条链可以完成，因此每一步只重新检查玩家期间可能移动的物品；若某一步无法再完成，链条在此停止，
 * 已合成的物品保留。
 */
@Mod.EventBusSubscriber(modid = CraftingChain.MOD_ID)
public final class ChainJob {

    /** Ticks the inputs sit on the grid before the result is taken: 0.5 s, slow enough to follow each step. */
    static final int SHOW_TICKS = 10;
    /** Ticks between taking a result and filling the grid for the next step. */
    static final int GAP_TICKS = 4;

    private static final Map<UUID, ChainJob> RUNNING = new HashMap<>();

    private final ServerPlayer player;
    private final List<ChainStep> steps;
    private final Runnable onDone;
    private int index;
    private int wait;
    /** The grid the current step was placed on, and the slots used; null between steps. */
    private CraftingContainer grid;
    private AbstractContainerMenu gridMenu;
    private final List<Integer> placed = new ArrayList<>();

    private ChainJob(ServerPlayer player, List<ChainStep> steps, Runnable onDone) {
        this.player = player;
        this.steps = steps;
        this.onDone = onDone;
    }

    public static boolean busy(ServerPlayer player) {
        return RUNNING.containsKey(player.getUUID());
    }

    /**
     * Starts crafting {@code steps}; {@code onDone} runs when the last step is made.
     *
     * @return true when the chain was already crafted (fake player), false when it runs over the next ticks
     */
    static boolean start(ServerPlayer player, List<ChainStep> steps, Runnable onDone) {
        ChainJob job = new ChainJob(player, List.copyOf(steps), onDone);
        if (player instanceof FakePlayer) {
            while (job.index < job.steps.size()) {
                if (!job.place(false) || !job.take()) return false;
            }
            onDone.run();
            return true;
        }
        RUNNING.put(player.getUUID(), job);
        return false;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || RUNNING.isEmpty()) return;
        for (ChainJob job : List.copyOf(RUNNING.values())) {
            if (!job.tick()) RUNNING.remove(job.player.getUUID());
        }
    }

    /** One tick; false when the job is over. */
    private boolean tick() {
        if (player.isRemoved() || player.hasDisconnected()) {
            giveBackHidden();
            return false;
        }
        if (wait-- > 0) return true;
        if (grid == null) {
            if (!place(true)) return stop();
            wait = SHOW_TICKS;
            player.displayClientMessage(Component.translatable("craftingchain.message.progress", index + 1,
                    steps.size(), steps.get(index).result().getHoverName()), true);
            return true;
        }
        if (!take()) return stop();
        if (index >= steps.size()) {
            onDone.run();
            return false;
        }
        wait = GAP_TICKS;
        return true;
    }

    private boolean stop() {
        giveBackHidden();
        ChainCrafter.send(player, Component.translatable("craftingchain.message.interrupted", index,
                steps.size()).withStyle(ChatFormatting.RED));
        return false;
    }

    /** Moves the inputs of the current step from the sources onto a grid. */
    private boolean place(boolean visible) {
        ChainStep step = steps.get(index);
        CraftingContainer target = visible ? openGrid(step) : null;
        gridMenu = target != null ? player.containerMenu : null;
        if (target == null) target = new TransientCraftingContainer(ChainCrafter.NO_MENU, 3, 3);
        grid = target;
        placed.clear();
        List<IItemHandler> sources = sources();
        for (int i = 0; i < 9; i++) {
            ItemStack want = step.grid().get(i);
            if (want.isEmpty()) continue;
            ItemStack got = extract(sources, want);
            int at = (i / 3) * grid.getWidth() + i % 3;
            if (got.isEmpty()) {
                for (int slot : placed) give(grid.removeItemNoUpdate(slot));
                if (gridMenu != null) gridMenu.slotsChanged(grid);
                grid = null;
                gridMenu = null;
                placed.clear();
                return false;
            }
            grid.setItem(at, got);
            placed.add(at);
        }
        if (gridMenu != null) {
            gridMenu.slotsChanged(grid);
            gridMenu.broadcastChanges();
        }
        return true;
    }

    /** Takes the result of the current step and the remainders into the inventory. */
    private boolean take() {
        ChainStep step = steps.get(index);
        CraftingContainer at = grid;
        boolean stillOpen = gridMenu == null || player.containerMenu == gridMenu;
        CraftingRecipe recipe = player.level().getRecipeManager().byKey(step.recipe())
                .filter(r -> r instanceof CraftingRecipe).map(r -> (CraftingRecipe) r).orElse(null);
        if (!stillOpen || recipe == null || !onlyPlaced(at) || !recipe.matches(at, player.level())) {
            grid = null;
            return false;
        }
        ItemStack out = recipe.assemble(at, player.level().registryAccess());
        NonNullList<ItemStack> remaining = recipe.getRemainingItems(at);
        for (int slot : placed) at.setItem(slot, ItemStack.EMPTY);
        give(out);
        for (ItemStack stack : remaining) if (!stack.isEmpty()) give(stack);
        if (gridMenu != null) gridMenu.slotsChanged(at);
        player.containerMenu.broadcastChanges();
        grid = null;
        gridMenu = null;
        placed.clear();
        index++;
        return true;
    }

    /** True when the grid holds exactly the single items this job placed (the player moved nothing in). */
    private boolean onlyPlaced(CraftingContainer at) {
        for (int slot = 0; slot < at.getContainerSize(); slot++) {
            ItemStack stack = at.getItem(slot);
            if (placed.contains(slot) ? stack.getCount() != 1 : !stack.isEmpty()) return false;
        }
        return true;
    }

    /** The 3x3 (or 2x2, when the step fits) grid of the open screen, if it is empty. */
    private CraftingContainer openGrid(ChainStep step) {
        AbstractContainerMenu menu = player.containerMenu;
        if (menu == null) return null;
        for (Slot slot : menu.slots) {
            if (!(slot.container instanceof CraftingContainer craft)) continue;
            if (!craft.isEmpty() || !fits(step, craft)) return null;
            return craft;
        }
        return null;
    }

    private static boolean fits(ChainStep step, CraftingContainer craft) {
        for (int i = 0; i < 9; i++) {
            if (!step.grid().get(i).isEmpty() && (i / 3 >= craft.getHeight() || i % 3 >= craft.getWidth())) {
                return false;
            }
        }
        return true;
    }

    private List<IItemHandler> sources() {
        List<IItemHandler> sources = new ArrayList<>();
        sources.add(new RangedWrapper(new InvWrapper(player.getInventory()), 0, 36));
        sources.addAll(CraftingChainSources.extraSources(player));
        return sources;
    }

    private static ItemStack extract(List<IItemHandler> sources, ItemStack want) {
        for (IItemHandler handler : sources) {
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                ItemStack in = handler.getStackInSlot(slot);
                if (in.isEmpty() || ChainCrafter.isProtected(in) || !ItemStack.isSameItemSameTags(in, want)) continue;
                ItemStack got = handler.extractItem(slot, 1, false);
                if (!got.isEmpty()) return got;
            }
        }
        return ItemStack.EMPTY;
    }

    /** A step placed on the hidden grid returns its inputs when the job stops; an open grid returns them on close. */
    private void giveBackHidden() {
        if (grid != null && gridMenu == null) {
            for (int slot : placed) give(grid.removeItemNoUpdate(slot));
        }
        grid = null;
        placed.clear();
    }

    private void give(ItemStack stack) {
        if (!stack.isEmpty() && !player.getInventory().add(stack)) player.drop(stack, false);
    }
}
