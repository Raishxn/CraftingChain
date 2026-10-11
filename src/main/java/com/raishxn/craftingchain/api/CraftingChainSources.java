package com.raishxn.craftingchain.api;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.items.IItemHandler;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * Containers a player can craft from besides their own inventory. A mod adds one with an IMC message, which needs no
 * compile dependency on Crafting Chain:
 *
 * <pre>{@code
 * InterModComms.sendTo("craftingchain", "sources",
 *         () -> (Function<ServerPlayer, List<IItemHandler>>) player -> ...);
 * }</pre>
 *
 * The function runs on the server for every craft request and usually looks at {@code player.containerMenu}.
 */
public final class CraftingChainSources {

    public static final String IMC_SOURCES = "sources";

    private static final List<Function<ServerPlayer, List<IItemHandler>>> PROVIDERS = new CopyOnWriteArrayList<>();

    private CraftingChainSources() {}

    public static void register(Function<ServerPlayer, List<IItemHandler>> provider) {
        PROVIDERS.add(provider);
    }

    @SuppressWarnings("unchecked")
    public static Function<ServerPlayer, List<IItemHandler>> cast(Function<?, ?> function) {
        return (Function<ServerPlayer, List<IItemHandler>>) function;
    }

    public static List<IItemHandler> extraSources(ServerPlayer player) {
        return PROVIDERS.stream().flatMap(p -> {
            List<IItemHandler> found = p.apply(player);
            return found == null ? java.util.stream.Stream.empty() : found.stream();
        }).toList();
    }
}
