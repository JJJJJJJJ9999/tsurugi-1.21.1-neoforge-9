package net.tsurugi.net;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.tsurugi.TsurugiMod;

public final class Packets {
    private Packets() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> payloadType(String path) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(TsurugiMod.MOD_ID, path));
    }

    /** C2S: player clicked with the blade; angle = measured swing direction in degrees. */
    public record Slash(int angle) implements CustomPacketPayload {
        public static final Type<Slash> TYPE = payloadType("slash");
        public static final StreamCodec<FriendlyByteBuf, Slash> CODEC =
                StreamCodec.of((b, m) -> b.writeInt(m.angle), b -> new Slash(b.readInt()));

        @Override
        public Type<Slash> type() {
            return TYPE;
        }
    }

    /** C2S: thruster key state (re-sent every few ticks while held). */
    public record Boost(boolean on) implements CustomPacketPayload {
        public static final Type<Boost> TYPE = payloadType("boost");
        public static final StreamCodec<FriendlyByteBuf, Boost> CODEC =
                StreamCodec.of((b, m) -> b.writeBoolean(m.on), b -> new Boost(b.readBoolean()));

        @Override
        public Type<Boost> type() {
            return TYPE;
        }
    }

    /** C2S: arm cannon trigger state (re-sent every few ticks while held). */
    public record Cannon(boolean on) implements CustomPacketPayload {
        public static final Type<Cannon> TYPE = payloadType("cannon");
        public static final StreamCodec<FriendlyByteBuf, Cannon> CODEC =
                StreamCodec.of((b, m) -> b.writeBoolean(m.on), b -> new Cannon(b.readBoolean()));

        @Override
        public Type<Cannon> type() {
            return TYPE;
        }
    }

    /** C2S: board / disengage keybind. */
    public record Toggle() implements CustomPacketPayload {
        public static final Type<Toggle> TYPE = payloadType("toggle");
        public static final StreamCodec<FriendlyByteBuf, Toggle> CODEC = StreamCodec.unit(new Toggle());

        @Override
        public Type<Toggle> type() {
            return TYPE;
        }
    }

    /** C2S: open the Tsurugi storage (button / key). */
    public record OpenStorage() implements CustomPacketPayload {
        public static final Type<OpenStorage> TYPE = payloadType("open_storage");
        public static final StreamCodec<FriendlyByteBuf, OpenStorage> CODEC = StreamCodec.unit(new OpenStorage());

        @Override
        public Type<OpenStorage> type() {
            return TYPE;
        }
    }

    /** C2S: the chat autocomplete wants the id list for one kind (0 feature, 1 jigsaw, 2 template, 3 structure). */
    public record LocateRequest(byte kind) implements CustomPacketPayload {
        public static final Type<LocateRequest> TYPE = payloadType("locate_request");
        public static final StreamCodec<FriendlyByteBuf, LocateRequest> CODEC =
                StreamCodec.of((b, m) -> b.writeByte(m.kind), b -> new LocateRequest(b.readByte()));

        @Override
        public Type<LocateRequest> type() {
            return TYPE;
        }
    }

    /** S2C: the ids for one kind, sorted, for the chat autocomplete. */
    public record LocateList(byte kind, List<String> ids) implements CustomPacketPayload {
        public static final Type<LocateList> TYPE = payloadType("locate_list");
        public static final StreamCodec<FriendlyByteBuf, LocateList> CODEC = StreamCodec.of(
                (b, m) -> {
                    b.writeByte(m.kind);
                    b.writeVarInt(m.ids.size());
                    for (String s : m.ids) b.writeUtf(s);
                },
                b -> {
                    byte kind = b.readByte();
                    int n = b.readVarInt();
                    List<String> ids = new ArrayList<>(n);
                    for (int i = 0; i < n; i++) ids.add(b.readUtf());
                    return new LocateList(kind, ids);
                });

        @Override
        public Type<LocateList> type() {
            return TYPE;
        }
    }

    /** C2S: start gliding (jump again in the air, or thruster key while airborne). The server checks everything. */
    public record Glide() implements CustomPacketPayload {
        public static final Type<Glide> TYPE = payloadType("glide");
        public static final StreamCodec<FriendlyByteBuf, Glide> CODEC = StreamCodec.unit(new Glide());

        @Override
        public Type<Glide> type() {
            return TYPE;
        }
    }

    /** S2C: entity ids + category (see ThreatScanner) the sensors currently flag. */
    public record Threats(int[] ids, byte[] cats) implements CustomPacketPayload {
        public static final Type<Threats> TYPE = payloadType("threats");
        public static final StreamCodec<FriendlyByteBuf, Threats> CODEC = StreamCodec.of(
                (b, m) -> {
                    b.writeVarInt(m.ids.length);
                    for (int i = 0; i < m.ids.length; i++) {
                        b.writeVarInt(m.ids[i]);
                        b.writeByte(m.cats[i]);
                    }
                },
                b -> {
                    int n = b.readVarInt();
                    int[] ids = new int[n];
                    byte[] cats = new byte[n];
                    for (int i = 0; i < n; i++) {
                        ids[i] = b.readVarInt();
                        cats[i] = b.readByte();
                    }
                    return new Threats(ids, cats);
                });

        @Override
        public Type<Threats> type() {
            return TYPE;
        }
    }

    /** C2S: my flight camera state (true pitch, roll); relayed to everyone who can see me. */
    public record Orient(float pitch, float roll, boolean on) implements CustomPacketPayload {
        public static final Type<Orient> TYPE = payloadType("orient");
        public static final StreamCodec<FriendlyByteBuf, Orient> CODEC = StreamCodec.of(
                (b, m) -> { b.writeFloat(m.pitch); b.writeFloat(m.roll); b.writeBoolean(m.on); },
                b -> new Orient(b.readFloat(), b.readFloat(), b.readBoolean()));

        @Override
        public Type<Orient> type() {
            return TYPE;
        }
    }

    /** S2C: another player's flight orientation. */
    public record OrientSync(int id, float pitch, float roll, boolean on) implements CustomPacketPayload {
        public static final Type<OrientSync> TYPE = payloadType("orient_sync");
        public static final StreamCodec<FriendlyByteBuf, OrientSync> CODEC = StreamCodec.of(
                (b, m) -> { b.writeInt(m.id); b.writeFloat(m.pitch); b.writeFloat(m.roll); b.writeBoolean(m.on); },
                b -> new OrientSync(b.readInt(), b.readFloat(), b.readFloat(), b.readBoolean()));

        @Override
        public Type<OrientSync> type() {
            return TYPE;
        }
    }
}
