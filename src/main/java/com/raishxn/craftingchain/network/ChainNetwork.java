package com.raishxn.craftingchain.network;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import com.raishxn.craftingchain.CraftingChain;
import com.raishxn.craftingchain.server.ChainCrafter;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/** The client asks the server to craft; nothing else crosses the network. */
public final class ChainNetwork {

    private static final String VERSION = "1";
    /** Favorites sent with a request; more are ignored. */
    private static final int MAX_PREFERRED = 512;
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(CraftingChain.id("main"),
            () -> VERSION, VERSION::equals, VERSION::equals);

    private ChainNetwork() {}

    public static void register() {
        CHANNEL.registerMessage(0, CraftRequest.class, CraftRequest::write, CraftRequest::read, CraftRequest::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    public static void send(CraftRequest request) {
        CHANNEL.sendToServer(request);
    }

    /**
     * @param recipe    exact recipe, or null
     * @param target    item to craft when there is no recipe
     * @param crafts    times to craft the final recipe
     * @param preferred favorited recipes, used first for intermediate items
     */
    public record CraftRequest(ResourceLocation recipe, Item target, int crafts, List<ResourceLocation> preferred) {

        void write(FriendlyByteBuf buf) {
            buf.writeNullable(recipe, FriendlyByteBuf::writeResourceLocation);
            buf.writeResourceLocation(BuiltInRegistries.ITEM.getKey(target == null ? Items.AIR : target));
            buf.writeVarInt(crafts);
            buf.writeCollection(preferred.subList(0, Math.min(preferred.size(), MAX_PREFERRED)),
                    FriendlyByteBuf::writeResourceLocation);
        }

        static CraftRequest read(FriendlyByteBuf buf) {
            ResourceLocation recipe = buf.readNullable(FriendlyByteBuf::readResourceLocation);
            Item target = BuiltInRegistries.ITEM.get(buf.readResourceLocation());
            int crafts = Math.max(1, Math.min(64, buf.readVarInt()));
            List<ResourceLocation> preferred = buf.readCollection(ArrayList::new,
                    FriendlyByteBuf::readResourceLocation);
            if (preferred.size() > MAX_PREFERRED) preferred = preferred.subList(0, MAX_PREFERRED);
            return new CraftRequest(recipe, target, crafts, preferred);
        }

        static void handle(CraftRequest message, Supplier<NetworkEvent.Context> context) {
            var player = context.get().getSender();
            context.get().enqueueWork(() -> {
                if (player != null && !player.isSpectator()) {
                    ChainCrafter.request(player, message.recipe(), message.target(), message.crafts(),
                            message.preferred());
                }
            });
            context.get().setPacketHandled(true);
        }
    }
}
