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
    private static final boolean TRACE = java.nio.file.Files.exists(
            net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get().resolve("craftingchain_trace"));

    /** Last result text, for tests and logs. */
    public static volatile String lastResult = "";

    private static RecipeManager indexedManager;
    private static Map<Item, List<CraftingRecipe>> recipesByResult = Map.of();

    private ChainCrafter() {}

    /**
     * @param recipeId  the exact recipe to craft (a favorite with its recipe), or null to pick one for {@code target}
     * @param target    the item to craft when no recipe is given
     * @param crafts    how many times to craft the final recipe; 0 crafts one stack
     * @param preferred recipes to use first for intermediate items (the player's favorites)
     */
    public static void request(ServerPlayer player, ResourceLocation recipeId, Item target, int crafts,
                               List<ResourceLocation> preferred) {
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

        Plan plan = new Plan(level, favorites, Pool.of(sources), false);
        ItemStack want = root != null ? root.getResultItem(level.registryAccess()) : new ItemStack(target);
        // crafts == 0: craft until a full stack of the result is made.
        boolean fullStack = crafts <= 0;
        int done = 0;
        for (int i = 0; i < (fullStack ? 64 : crafts); i++) {
            if (fullStack && done > 0 && plan.pool.count(want) >= want.getMaxStackSize()) break;
            Pool before = plan.pool.copy();
            boolean ok = root != null ? plan.craftOnce(root, new ArrayDeque<>()) :
                    plan.craftIngredient(Ingredient.of(target), new ArrayDeque<>());
            if (!ok) {
                plan.pool = before;
                break;
            }
            done++;
        }

        if (done == 0) {
            Plan report = new Plan(level, favorites, Pool.of(sources), true);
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

        List<ItemStack> outputs = plan.pool.commit();
        int made = outputs.stream().filter(s -> ItemStack.isSameItem(s, want)).mapToInt(ItemStack::getCount).sum();
        for (ItemStack stack : outputs) {
            if (!player.getInventory().add(stack)) player.drop(stack, false);
        }
        player.containerMenu.broadcastChanges();
        MutableComponent message = Component.translatable("craftingchain.message.crafted", made,
                want.getHoverName(), plan.steps).withStyle(ChatFormatting.GREEN);
        lastResult = message.getString();
        send(player, message);
    }

    private static void send(ServerPlayer player, Component message) {
        player.displayClientMessage(message, false);
    }

    private static Component describe(Map<Item, Integer> missing) {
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
    private static synchronized void index(RecipeManager manager, RegistryAccess access) {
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

    /** One planning run over a simulated pool. */
    private static final class Plan {

        private final Level level;
        private final Set<ResourceLocation> favorites;
        private final boolean report;
        private Pool pool;
        private int nodes;
        private int steps;
        private boolean tooDeep;
        private boolean skippedEnchanted;
        private final Map<Item, Integer> missing = new LinkedHashMap<>();

        Plan(Level level, Set<ResourceLocation> favorites, Pool pool, boolean report) {
            this.level = level;
            this.favorites = favorites;
            this.pool = pool;
            this.report = report;
        }

        /** Crafts {@code recipe} once into the pool, crafting what it lacks first. */
        boolean craftOnce(CraftingRecipe recipe, Deque<Item> path) {
            TransientCraftingContainer grid = new TransientCraftingContainer(NO_MENU, 3, 3);
            List<Ingredient> ingredients = recipe.getIngredients();
            int width = recipe instanceof IShapedRecipe<?> shaped ? shaped.getRecipeWidth() : 3;
            int next = 0;
            for (int i = 0; i < ingredients.size(); i++) {
                Ingredient ingredient = ingredients.get(i);
                int slot = recipe instanceof IShapedRecipe<?> ? (i / width) * 3 + i % width : next++;
                if (ingredient.isEmpty()) continue;
                if (slot >= 9) return false;
                ItemStack got = take(ingredient);
                if (got.isEmpty()) {
                    if (!craftIngredient(ingredient, path)) return false;
                    got = take(ingredient);
                    if (got.isEmpty()) return false;
                }
                grid.setItem(slot, got);
            }
            if (!recipe.matches(grid, level)) return false;
            ItemStack out = recipe.assemble(grid, level.registryAccess());
            if (out.isEmpty()) return false;
            NonNullList<ItemStack> remaining = recipe.getRemainingItems(grid);
            pool.made.add(out);
            for (ItemStack stack : remaining) if (!stack.isEmpty()) pool.made.add(stack);
            steps++;
            return true;
        }

        /** Takes one item matching the ingredient: crafted intermediates first, then the sources. */
        private ItemStack take(Ingredient ingredient) {
            return pool.take(ingredient, this);
        }

        /**
         * Crafts something matching {@code ingredient} into the pool, trying each recipe that makes it. In the report
         * pass a missing base item is counted and assumed present, so the message lists everything that is missing;
         * that pass follows one recipe and skips those that loop back (ingot from block, ingot from nuggets), whose
         * inputs are the ingredient itself in another form.
         */
        boolean craftIngredient(Ingredient ingredient, Deque<Item> path) {
            List<CraftingRecipe> candidates = candidates(ingredient, path);
            if (path.size() >= MAX_DEPTH) {
                tooDeep = true;
                candidates = List.of();
            }
            if (report) {
                // An option nobody crafts (a log, an ore) is what the player is missing: don't craft another option.
                ItemStack[] all = ingredient.getItems();
                boolean baseOption = all.length > 0 && !recipesByResult.containsKey(all[0].getItem());
                candidates = baseOption ? List.of() :
                        candidates.stream().filter(r -> !circular(r)).limit(1).toList();
            }
            int branchStart = nodes;
            for (CraftingRecipe recipe : candidates) {
                if (++nodes > MAX_NODES || nodes - branchStart > BRANCH_NODES) break;
                Pool snapshot = pool.copy();
                int stepsBefore = steps;
                Map<Item, Integer> missingBefore = new LinkedHashMap<>(missing);
                path.push(recipe.getResultItem(level.registryAccess()).getItem());
                boolean ok = craftOnce(recipe, path);
                if (TRACE) {
                    CraftingChain.LOGGER.info("{}{} {} (nodes {})", "  ".repeat(path.size()),
                            ok ? "ok" : "no", recipe.getId(), nodes);
                }
                path.pop();
                if (ok) return true;
                pool = snapshot;
                steps = stepsBefore;
                // The report pass follows a single recipe and keeps what it found missing even if the recipe
                // still fails at the end (a virtual tool may not match), so the player learns what to bring.
                if (!report) {
                    missing.clear();
                    missing.putAll(missingBefore);
                }
            }
            if (!report) return false;
            ItemStack[] options = ingredient.getItems();
            Item base = options.length > 0 ? options[0].getItem() : Items.BARRIER;
            missing.merge(base, 1, Integer::sum);
            pool.made.add(new ItemStack(base));
            return true;
        }

        /** True when an input of {@code recipe} is itself crafted from what {@code recipe} makes. */
        private boolean circular(CraftingRecipe recipe) {
            ItemStack made = recipe.getResultItem(level.registryAccess());
            for (Ingredient ingredient : recipe.getIngredients()) {
                for (ItemStack option : ingredient.getItems()) {
                    for (CraftingRecipe back : recipesByResult.getOrDefault(option.getItem(), List.of())) {
                        for (Ingredient input : back.getIngredients()) {
                            if (input.test(made)) return true;
                        }
                    }
                }
            }
            return false;
        }

        private List<CraftingRecipe> candidates(Ingredient ingredient, Deque<Item> path) {
            List<CraftingRecipe> found = new ArrayList<>();
            Set<Item> seen = new HashSet<>();
            for (ItemStack option : ingredient.getItems()) {
                if (!seen.add(option.getItem()) || path.contains(option.getItem())) continue;
                found.addAll(recipesByResult.getOrDefault(option.getItem(), List.of()));
            }
            // The player's favorited recipes come first, like the recipes of a GTNH bookmark group; then the ones
            // whose inputs are already at hand (a log before a saw that would have to be crafted).
            Map<CraftingRecipe, Integer> lacking = new IdentityHashMap<>();
            for (CraftingRecipe recipe : found) lacking.put(recipe, lacking(recipe));
            found.sort(java.util.Comparator
                    .comparing((CraftingRecipe r) -> !favorites.contains(r.getId()))
                    .thenComparingInt(lacking::get));
            return found;
        }

        /** How many inputs of {@code recipe} nothing in the pool matches (quantities ignored). */
        private int lacking(CraftingRecipe recipe) {
            int count = 0;
            for (Ingredient ingredient : recipe.getIngredients()) {
                if (!ingredient.isEmpty() && !pool.has(ingredient)) count++;
            }
            return count;
        }
    }

    /**
     * Simulated items: the real source slots (as counts over a snapshot of each slot, so copying is cheap) and the
     * virtual items crafted on the way.
     */
    private static final class Pool {

        private final List<Entry> entries;
        private final int[] counts;
        private final List<ItemStack> made;

        private Pool(List<Entry> entries, int[] counts, List<ItemStack> made) {
            this.entries = entries;
            this.counts = counts;
            this.made = made;
        }

        static Pool of(List<IItemHandler> handlers) {
            List<Entry> entries = new ArrayList<>();
            Map<IItemHandler, Boolean> seen = new IdentityHashMap<>();
            for (IItemHandler handler : handlers) {
                if (seen.put(handler, true) != null) continue;
                for (int slot = 0; slot < handler.getSlots(); slot++) {
                    ItemStack stack = handler.getStackInSlot(slot);
                    if (!stack.isEmpty()) entries.add(new Entry(handler, slot, stack.copy()));
                }
            }
            int[] counts = new int[entries.size()];
            for (int i = 0; i < counts.length; i++) counts[i] = entries.get(i).original.getCount();
            return new Pool(entries, counts, new ArrayList<>());
        }

        Pool copy() {
            List<ItemStack> madeCopy = new ArrayList<>(made.size());
            for (ItemStack s : made) if (!s.isEmpty()) madeCopy.add(s.copy());
            return new Pool(entries, counts.clone(), madeCopy);
        }

        boolean has(Ingredient ingredient) {
            for (ItemStack stack : made) if (!stack.isEmpty() && ingredient.test(stack)) return true;
            for (int i = 0; i < counts.length; i++) {
                ItemStack original = entries.get(i).original;
                if (counts[i] > 0 && !isProtected(original) && ingredient.test(original)) return true;
            }
            return false;
        }

        ItemStack take(Ingredient ingredient, Plan plan) {
            for (ItemStack stack : made) {
                if (!stack.isEmpty() && ingredient.test(stack)) return stack.split(1);
            }
            for (int i = 0; i < counts.length; i++) {
                if (counts[i] <= 0) continue;
                ItemStack original = entries.get(i).original;
                if (!ingredient.test(original)) continue;
                if (isProtected(original)) {
                    plan.skippedEnchanted = true;
                    continue;
                }
                counts[i]--;
                return original.copyWithCount(1);
            }
            return ItemStack.EMPTY;
        }

        int count(ItemStack like) {
            return made.stream().filter(s -> ItemStack.isSameItem(s, like)).mapToInt(ItemStack::getCount).sum();
        }

        /** Applies the simulation to the real containers; returns what goes to the player. */
        List<ItemStack> commit() {
            for (int i = 0; i < counts.length; i++) {
                Entry e = entries.get(i);
                int used = e.original.getCount() - counts[i];
                if (used <= 0) continue;
                ItemStack taken = e.handler.extractItem(e.slot, used, false);
                if (taken.getCount() != used) {
                    CraftingChain.LOGGER.warn("Expected to take {} from slot {} but got {}", used, e.slot, taken);
                }
            }
            List<ItemStack> out = new ArrayList<>();
            for (ItemStack s : made) if (!s.isEmpty()) out.add(s);
            return out;
        }

        private record Entry(IItemHandler handler, int slot, ItemStack original) {}
    }

    /** Items the chain never spends: anything enchanted, including enchanted books. */
    public static boolean isProtected(ItemStack stack) {
        return stack.isEnchanted() || stack.is(Items.ENCHANTED_BOOK);
    }

    private static final AbstractContainerMenu NO_MENU = new AbstractContainerMenu(null, -1) {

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
