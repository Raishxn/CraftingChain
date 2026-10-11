package com.raishxn.craftingchain;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.InterModComms;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.InterModProcessEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

import com.raishxn.craftingchain.api.CraftingChainSources;
import com.raishxn.craftingchain.network.ChainNetwork;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Crafting Chain: craft a recipe and every intermediate crafting step with one key, the way the crafting chain of
 * GTNH's NotEnoughItems does. The viewer (EMI or JEI) only says what to craft; the server plans and crafts.
 */
@Mod(CraftingChain.MOD_ID)
public final class CraftingChain {

    public static final String MOD_ID = "craftingchain";
    public static final Logger LOGGER = LogManager.getLogger(MOD_ID);

    @SuppressWarnings("removal")
    public CraftingChain() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        modBus.addListener(this::processIMC);
        ChainNetwork.register();
        if (FMLEnvironment.dist.isClient()) {
            com.raishxn.craftingchain.client.ChainClient.init(modBus, MinecraftForge.EVENT_BUS);
        }
    }

    /** {@link CraftingChainSources#IMC_SOURCES}: other mods add containers a player can craft from. */
    private void processIMC(InterModProcessEvent event) {
        InterModComms.getMessages(MOD_ID, CraftingChainSources.IMC_SOURCES::equals).forEach(message -> {
            Object provider = message.messageSupplier().get();
            if (provider instanceof java.util.function.Function<?, ?> function) {
                CraftingChainSources.register(CraftingChainSources.cast(function));
                LOGGER.info("Crafting sources from {}", message.senderModId());
            } else {
                LOGGER.warn("{} sent an IMC '{}' that is not a source provider", message.senderModId(),
                        message.method());
            }
        });
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(MOD_ID, path);
    }
}
