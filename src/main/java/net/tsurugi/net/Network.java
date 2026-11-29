package net.tsurugi.net;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.network.PacketDistributor;
import net.tsurugi.client.ClientThreats;
import net.tsurugi.client.LocateSuggest;
import net.tsurugi.suit.Locator;
import net.tsurugi.suit.SlashHandler;
import net.tsurugi.suit.SuitEvents;
import net.tsurugi.suit.TsurugiStorage;
import net.tsurugi.suit.TsurugiSuit;

public final class Network {
    private Network() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");

        r.playToServer(Packets.Slash.TYPE, Packets.Slash.CODEC, (m, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) SlashHandler.slash(p, m.angle());
        }));

        r.playToServer(Packets.Boost.TYPE, Packets.Boost.CODEC, (m, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p && TsurugiSuit.isPiloting(p)) SuitEvents.setBoost(p, m.on());
        }));

        r.playToServer(Packets.Cannon.TYPE, Packets.Cannon.CODEC, (m, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p && TsurugiSuit.isPiloting(p)) SuitEvents.setCannon(p, m.on());
        }));

        r.playToServer(Packets.Toggle.TYPE, Packets.Toggle.CODEC, (m, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p && TsurugiSuit.hasBriefcase(p)) TsurugiSuit.toggle(p);
        }));

        r.playToServer(Packets.OpenStorage.TYPE, Packets.OpenStorage.CODEC, (m, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) TsurugiStorage.open(p); // re-checks that the suit is worn
        }));

        r.playToServer(Packets.LocateRequest.TYPE, Packets.LocateRequest.CODEC, (m, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p && TsurugiSuit.hasBriefcase(p)
                    && m.kind() >= 0 && m.kind() < Locator.KINDS.length) {
                PacketDistributor.sendToPlayer(p, new Packets.LocateList(m.kind(), Locator.list(p, m.kind())));
            }
        }));

        r.playToServer(Packets.Glide.TYPE, Packets.Glide.CODEC, (m, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) SuitEvents.startGlide(p);
        }));

        r.playToServer(Packets.Orient.TYPE, Packets.Orient.CODEC, (m, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p && TsurugiSuit.isPiloting(p)
                    && Float.isFinite(m.pitch()) && Float.isFinite(m.roll())) {
                PacketDistributor.sendToPlayersTrackingEntity(p,
                        new Packets.OrientSync(p.getId(), m.pitch(), m.roll(), m.on()));
            }
        }));

        r.playToClient(Packets.OrientSync.TYPE, Packets.OrientSync.CODEC, (m, ctx) ->
                ctx.enqueueWork(() -> net.tsurugi.client.ClientOrient.set(m.id(), m.pitch(), m.roll(), m.on())));

        // Only ever executed on the client; the lambda body is not resolved on a dedicated server.
        r.playToClient(Packets.LocateList.TYPE, Packets.LocateList.CODEC, (m, ctx) ->
                ctx.enqueueWork(() -> LocateSuggest.set(m.kind(), m.ids())));

        r.playToClient(Packets.Threats.TYPE, Packets.Threats.CODEC, (m, ctx) ->
                ctx.enqueueWork(() -> ClientThreats.set(m.ids(), m.cats())));
    }
}
