package com.raishxn.craftingchain.server;

import net.minecraft.ChatFormatting;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.crafting.IShapedRecipe;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.wrapper.InvWrapper;
import net.minecraftforge.items.wrapper.RangedWrapper;

import com.raishxn.craftingchain.CraftingChain;
import com.raishxn.craftingchain.api.CraftingChainSources;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Plans and crafts a crafting-table recipe together with every intermediate crafting step it needs, from the player's
 * inventory and the extra sources other mods register ({@link CraftingChainSources}).
 * <p>
 * Everything is simulated on copies first; the real containers only change when the whole chain closes. Enchanted
 * items are never used. When something is missing, a second pass collects every missing base item for the message.
 * <p>
 * The search is limited by depth ({@value #MAX_DEPTH} levels) and by work ({@value #MAX_NODES} recipe attempts),
 * never by wall-clock time, so a long chain gives the same answer on a slow or busy server.
 */
public final class ChainCrafter {

    public static final int MAX_DEPTH = 8;
    public static final int MAX_NODES = 20_000;
    /** Attempts one missing ingredient may use, so one bad branch (crafting a tool) can't starve the others. */
    public static final int BRANCH_NODES = 2_000;

    /** With a {@code config/craftingchain_trace} file, every recipe attempt is logged (for debugging packs). */
    static final boolean TRACE = java.nio.file.Files.exists(
            net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get().resolve("craftingchain_trace"));

    /** Last result text, for tests and logs. */
    public static volatile String lastResult = "";

    private static RecipeManager indexedManager;
    static Map<Item, List<CraftingRecipe>> recipesByResult = Map.of();

    private ChainCrafter() {}

    /**
     * @param recipeId  the exact recipe to craft (a favorite with its recipe), or null to pick one for {@code target}
     * @param target    the item to craft when no recipe is given
     * @param crafts    how many times to craft the final recipe; 0 crafts one stack
     * @param preferred recipes to use first for intermediate items (the player's favorites)
     */
    public static void request(ServerPlayer player, ResourceLocation recipeId, Item target, int crafts,
                               List<ResourceLocation> preferred) {
        if (ChainJob.busy(player)) {
            send(player, Component.translatable("craftingchain.message.busy").withStyle(ChatFormatting.GOLD));
            return;
        }
        Level level = player.level();
        RecipeManager manager = level.getRecipeManager();
        index(manager, level.registryAccess());
        Set<ResourceLocation> favorites = new HashSet<>(preferred);
        CraftingRecipe root = null;
        if (recipeId != null) {
            root = manager.byKey(recipeId).filter(r -> r instanceof CraftingRecipe).map(r -> (CraftingRecipe) r)
                    .orElse(null);
        }
        if (root == null && (target == null || target == Items.AIR)) {
            send(player, Component.translatable("craftingchain.message.no_recipe").withStyle(ChatFormatting.RED));
            return;
        }

        List<IItemHandler> sources = new ArrayList<>();
        sources.add(new RangedWrapper(new InvWrapper(player.getInventory()), 0, 36));
        sources.addAll(CraftingChainSources.extraSources(player));

        ChainPlan plan = new ChainPlan(level, favorites, ChainPool.of(sources), false);
        ItemStack want = root != null ? root.getResultItem(level.registryAccess()) : new ItemStack(target);
        // crafts == 0: craft until a full stack of the result is made.
        boolean fullStack = crafts <= 0;
        int done = 0;
        for (int i = 0; i < (fullStack ? 64 : crafts); i++) {
            if (fullStack && done > 0 && plan.pool.count(want) >= want.getMaxStackSize()) break;
            ChainPool before = plan.pool.copy();
            int stepsBefore = plan.steps;
            boolean ok = root != null ? plan.craftOnce(root, new ArrayDeque<>()) :
                    plan.craftIngredient(Ingredient.of(target), new ArrayDeque<>());
            if (!ok) {
                plan.pool = before;
                plan.steps = stepsBefore;
                plan.trim();
                break;
            }
            done++;
        }

        if (done == 0) {
            ChainPlan report = new ChainPlan(level, favorites, ChainPool.of(sources), true);
            if (root != null) report.craftOnce(root, new ArrayDeque<>());
            else report.craftIngredient(Ingredient.of(target), new ArrayDeque<>());
            MutableComponent message = Component.translatable("craftingchain.message.cannot_craft",
                    want.getHoverName()).withStyle(ChatFormatting.RED);
            if (!report.missing.isEmpty()) {
                message.append(" ").append(Component.translatable("craftingchain.message.missing",
                        describe(report.missing)).withStyle(ChatFormatting.GOLD));
            } else if (report.nodes >= MAX_NODES || report.tooDeep) {
                message.append(" ").append(Component.translatable("craftingchain.message.too_long",
                        MAX_DEPTH).withStyle(ChatFormatting.GOLD));
            }
            if (report.skippedEnchanted || plan.skippedEnchanted) {
                message.append(" ").append(Component.translatable("craftingchain.message.enchanted")
                        .withStyle(ChatFormatting.GRAY));
            }
            lastResult = message.getString();
            CraftingChain.LOGGER.info("{} (attempts {}, deepest limit hit {})", lastResult, plan.nodes, plan.tooDeep);
            send(player, message);
            return;
        }

        int made = plan.pool.count(want);
        int steps = plan.steps;
        List<ChainStep> recorded = List.copyOf(plan.recorded);
        ChainJob.start(player, recorded, () -> {
            com.raishxn.craftingchain.network.ChainNetwork.reply(player, new ChainRun.Report(true, List.of(),
                    List.of(), List.of(), recorded));
            MutableComponent message = Component.translatable("craftingchain.message.crafted", made,
                    want.getHoverName(), steps).withStyle(ChatFormatting.GREEN);
            lastResult = message.getString();
            send(player, message);
        });
    }

    static void send(ServerPlayer player, Component message) {
        player.displayClientMessage(message, false);
    }

    static Component describe(Map<Item, Integer> missing) {
        MutableComponent list = Component.empty();
        boolean first = true;
        for (var entry : missing.entrySet()) {
            if (!first) list.append(", ");
            first = false;
            list.append(entry.getValue() + "× ").append(new ItemStack(entry.getKey()).getHoverName());
        }
        return list;
    }

    /** Crafting recipes by the item they make; rebuilt when the recipe manager changes (a reload or a new world). */
    static synchronized void index(RecipeManager manager, RegistryAccess access) {
        if (manager == indexedManager) return;
        Map<Item, List<CraftingRecipe>> index = new HashMap<>();
        for (CraftingRecipe recipe : manager.getAllRecipesFor(RecipeType.CRAFTING)) {
            ItemStack result;
            try {
                result = recipe.getResultItem(access);
            } catch (RuntimeException e) {
                continue;
            }
            if (result.isEmpty() || recipe.isSpecial()) continue;
            index.computeIfAbsent(result.getItem(), i -> new ArrayList<>()).add(recipe);
        }
        recipesByResult = index;
        indexedManager = manager;
        CraftingChain.LOGGER.info("Indexed {} crafted items", index.size());
    }

    /** Items the chain never spends: anything enchanted, including enchanted books. */
    public static boolean isProtected(ItemStack stack) {
        return stack.isEnchanted() || stack.is(Items.ENCHANTED_BOOK);
    }

    static final AbstractContainerMenu NO_MENU = new AbstractContainerMenu(null, -1) {

        @Override
        public ItemStack quickMoveStack(net.minecraft.world.entity.player.Player player, int index) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean stillValid(net.minecraft.world.entity.player.Player player) {
            return false;
        }

        @Override
        public void slotsChanged(net.minecraft.world.Container container) {}
    };
}
