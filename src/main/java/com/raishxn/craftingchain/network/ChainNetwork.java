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
import com.raishxn.craftingchain.server.ChainRun;
import com.raishxn.craftingchain.server.ChainStep;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/** The client asks the server to craft; nothing else crosses the network. */
public final class ChainNetwork {

    private static final String VERSION = "2";
    /** Favorites sent with a request; more are ignored. */
    private static final int MAX_PREFERRED = 512;
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(CraftingChain.id("main"),
            () -> VERSION, VERSION::equals, VERSION::equals);

    private ChainNetwork() {}

    public static void register() {
        CHANNEL.registerMessage(0, CraftRequest.class, CraftRequest::write, CraftRequest::read, CraftRequest::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1, ChainRequest.class, ChainRequest::write, ChainRequest::read, ChainRequest::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(2, ChainReply.class, ChainReply::write, ChainReply::read, ChainReply::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void send(Object request) {
        CHANNEL.sendToServer(request);
    }

    public static void reply(net.minecraft.server.level.ServerPlayer player, ChainRun.Report report) {
        if (player instanceof net.minecraftforge.common.util.FakePlayer || player.connection == null) return;
        CHANNEL.send(net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> player), new ChainReply(report));
    }

    /** Entries of the chain list are capped so a packet stays small. */
    private static final int MAX_TARGETS = 64;

    /** The chain list: preview it (report only) or craft it. */
    public record ChainRequest(List<ChainRun.Target> targets, boolean preview, List<ResourceLocation> preferred) {

        void write(FriendlyByteBuf buf) {
            buf.writeCollection(targets.subList(0, Math.min(targets.size(), MAX_TARGETS)), (b, t) -> {
                b.writeNullable(t.recipe(), FriendlyByteBuf::writeResourceLocation);
                b.writeResourceLocation(BuiltInRegistries.ITEM.getKey(t.item() == null ? Items.AIR : t.item()));
            });
            buf.writeBoolean(preview);
            buf.writeCollection(preferred.subList(0, Math.min(preferred.size(), MAX_PREFERRED)),
                    FriendlyByteBuf::writeResourceLocation);
        }

        static ChainRequest read(FriendlyByteBuf buf) {
            List<ChainRun.Target> targets = buf.readCollection(ArrayList::new, b -> new ChainRun.Target(
                    b.readNullable(FriendlyByteBuf::readResourceLocation),
                    BuiltInRegistries.ITEM.get(b.readResourceLocation())));
            if (targets.size() > MAX_TARGETS) targets = targets.subList(0, MAX_TARGETS);
            boolean preview = buf.readBoolean();
            List<ResourceLocation> preferred = buf.readCollection(ArrayList::new,
                    FriendlyByteBuf::readResourceLocation);
            if (preferred.size() > MAX_PREFERRED) preferred = preferred.subList(0, MAX_PREFERRED);
            return new ChainRequest(targets, preview, preferred);
        }

        static void handle(ChainRequest message, Supplier<NetworkEvent.Context> context) {
            var player = context.get().getSender();
            context.get().enqueueWork(() -> {
                if (player != null && !player.isSpectator()) {
                    var report = ChainRun.run(player, message.targets(), message.preview(), message.preferred());
                    if (report != null) reply(player, report);
                }
            });
            context.get().setPacketHandled(true);
        }
    }

    /** The server's answer: what the list makes, lacks and leaves, and the steps to show when it was crafted. */
    public record ChainReply(ChainRun.Report report) {

        void write(FriendlyByteBuf buf) {
            buf.writeBoolean(report.crafted());
            buf.writeCollection(report.results(), FriendlyByteBuf::writeItem);
            buf.writeCollection(report.missing(), FriendlyByteBuf::writeItem);
            buf.writeCollection(report.remainders(), FriendlyByteBuf::writeItem);
            buf.writeCollection(report.steps(), (b, step) -> step.write(b));
        }

        static ChainReply read(FriendlyByteBuf buf) {
            boolean crafted = buf.readBoolean();
            var results = buf.readCollection(ArrayList::new, FriendlyByteBuf::readItem);
            var missing = buf.readCollection(ArrayList::new, FriendlyByteBuf::readItem);
            var remainders = buf.readCollection(ArrayList::new, FriendlyByteBuf::readItem);
            var steps = buf.readCollection(ArrayList::new, ChainStep::read);
            return new ChainReply(new ChainRun.Report(crafted, results, missing, remainders, steps));
        }

        static void handle(ChainReply message, Supplier<NetworkEvent.Context> context) {
            context.get().enqueueWork(() -> net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(
                    net.minecraftforge.api.distmarker.Dist.CLIENT,
                    () -> () -> com.raishxn.craftingchain.client.ChainList.onReply(message.report())));
            context.get().setPacketHandled(true);
        }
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
