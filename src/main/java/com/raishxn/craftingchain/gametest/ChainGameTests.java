package com.raishxn.craftingchain.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.wrapper.InvWrapper;

import com.raishxn.craftingchain.CraftingChain;
import com.raishxn.craftingchain.api.CraftingChainSources;
import com.raishxn.craftingchain.server.ChainCrafter;

import java.util.List;

/** Crafting chains on vanilla recipes: Hopper ← Chest ← Planks ← Logs, with a chest as an extra source. */
@GameTestHolder(CraftingChain.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ChainGameTests {

    /** The chest the next request may use, standing in for a crafting station's side container. */
    private static volatile IItemHandler testSource;

    static {
        CraftingChainSources.register(player -> testSource == null ? List.of() : List.of(testSource));
    }

    private ChainGameTests() {}

    @GameTest(template = "qa_empty", batch = "chain", timeoutTicks = 20)
    public static void threeLevelChainFromASideChest(GameTestHelper helper) {
        ChestBlockEntity chest = chest(helper);
        chest.setItem(0, new ItemStack(Items.OAK_LOG, 2));
        chest.setItem(1, new ItemStack(Items.IRON_INGOT, 5));
        var player = FakePlayerFactory.getMinecraft(helper.getLevel());
        Inventory inventory = player.getInventory();
        inventory.clearContent();
        ItemStack enchanted = new ItemStack(Items.OAK_LOG);
        enchanted.enchant(Enchantments.UNBREAKING, 1);
        inventory.setItem(0, enchanted);
        testSource = new InvWrapper(chest);
        try {
            ChainCrafter.request(player, null, Items.HOPPER, 1, List.of());
        } finally {
            testSource = null;
        }
        helper.assertTrue(inventory.countItem(Items.HOPPER) == 1, "a hopper was crafted: " + ChainCrafter.lastResult);
        helper.assertTrue(chest.getItem(0).isEmpty() && chest.getItem(1).isEmpty(), "logs and iron came from the chest");
        helper.assertTrue(inventory.getItem(0).isEnchanted(), "the enchanted log was not used");
        helper.succeed();
    }

    @GameTest(template = "qa_empty", batch = "chain", timeoutTicks = 20)
    public static void missingItemsAreListedAndEnchantedOnesKept(GameTestHelper helper) {
        var player = FakePlayerFactory.getMinecraft(helper.getLevel());
        Inventory inventory = player.getInventory();
        inventory.clearContent();
        ItemStack enchanted = new ItemStack(Items.OAK_LOG, 2);
        enchanted.enchant(Enchantments.UNBREAKING, 1);
        inventory.setItem(0, enchanted);
        ChainCrafter.request(player, null, Items.HOPPER, 1, List.of());
        String result = ChainCrafter.lastResult;
        helper.assertTrue(inventory.countItem(Items.HOPPER) == 0, "nothing crafted");
        helper.assertTrue(result.contains("5× Iron Ingot"), "5 iron are listed as missing: " + result);
        helper.assertTrue(result.contains("2× Oak Log"), "2 logs are listed as missing: " + result);
        helper.assertTrue(result.toLowerCase(java.util.Locale.ROOT).contains("enchanted"), "the player is told enchanted items are kept: " + result);
        helper.assertTrue(inventory.getItem(0).getCount() == 2, "the enchanted logs are untouched");
        helper.succeed();
    }

    @GameTest(template = "qa_empty", batch = "chain", timeoutTicks = 20)
    public static void fullStackCraftsUntilAStack(GameTestHelper helper) {
        var player = FakePlayerFactory.getMinecraft(helper.getLevel());
        Inventory inventory = player.getInventory();
        inventory.clearContent();
        inventory.setItem(0, new ItemStack(Items.OAK_LOG, 32));
        ChainCrafter.request(player, null, Items.STICK, 0, List.of());
        helper.assertTrue(inventory.countItem(Items.STICK) >= 64, "a stack of sticks: " + ChainCrafter.lastResult);
        helper.succeed();
    }

    private static ChestBlockEntity chest(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, Blocks.CHEST);
        return (ChestBlockEntity) helper.getBlockEntity(pos);
    }
}
