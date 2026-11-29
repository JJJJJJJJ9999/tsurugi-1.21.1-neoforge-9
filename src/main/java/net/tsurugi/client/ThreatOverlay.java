package net.tsurugi.client;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.tsurugi.suit.ThreatScanner;
import net.tsurugi.suit.TsurugiSuit;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Sensor outlines as a 2D screen-space overlay. Every flagged entity's bounding box is projected onto the
 * screen and its outline is drawn on the HUD layer, so it always sits on top of walls and terrain no matter
 * the graphics mode (Fast / Fancy / Fabulous), shaders, or what the world renderer is doing that frame.
 * Each box carries the entity's name on top of it (also drawn on the HUD layer, so it overlays blocks too).
 *
 * While the briefcase is carried, every other player on screen also gets a continuous blue box, whether or not
 * the sensors have flagged them for anything.
 */
public final class ThreatOverlay {
    /** {@code label} is null for boxes that do not carry a name (the inner box of a flagged player). */
    private record Rect(int x1, int y1, int x2, int y2, int color, Component label) {}

    private static final float NEAR = 0.05F;
    /** Player box colour (blue). */
    private static final int PLAYER_COLOR = 0xFF3D9BFF;
    private static final List<Rect> RECTS = new ArrayList<>();
    /** Chest ESP colour (amber) and how far away chests are picked up. */
    private static final int CHEST_COLOR = 0xFFFFB627;
    private static final int CHEST_RANGE = 48;
    private static final int MAX_CHESTS = 300;
    /** Boxes of the chests near you, refreshed a few times a second (never per frame). */
    private static final List<AABB> CHESTS = new ArrayList<>();

    private ThreatOverlay() {}

    private static int color(byte cat) {
        return switch (cat) {
            case ThreatScanner.AGGRESSIVE -> 0xFFFF2619;
            case ThreatScanner.ACTIVITY -> 0xFFFFE619;
            case ThreatScanner.DANGER -> 0xFFFF19E6;
            case ThreatScanner.MODDED -> 0xFFA53BFF; // purple
            case ThreatScanner.PEACEFUL -> 0xFF3CDC50; // green
            default -> 0xFFFF8C19;
        };
    }

    /** Called every frame from the world render event: works out each outline's screen rectangle. */
    public static void capture(Camera camera, float pt) {
        RECTS.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        ClientThreats.Mode mode = ClientThreats.mode;
        if (mode == ClientThreats.Mode.OFF) return;
        boolean sensing = TsurugiSuit.hasBriefcase(mc.player);
        if (mode == ClientThreats.Mode.CHEST) {
            if (sensing) captureChests(camera);
            return;
        }
        if (!sensing && ClientThreats.get().isEmpty()) return;
        boolean through = mode == ClientThreats.Mode.THROUGH;

        long now = mc.level.getGameTime();
        Vec3 cam = camera.getPosition();
        Matrix4f proj = new Matrix4f(RenderSystem.getProjectionMatrix());
        Matrix4f view = new Matrix4f()
                .rotateZ(FlyCamera.rollDegrees(0.0F) * Mth.DEG_TO_RAD)
                .rotateX(camera.getXRot() * Mth.DEG_TO_RAD)
                .rotateY((camera.getYRot() + 180.0F) * Mth.DEG_TO_RAD);
        float w = mc.getWindow().getGuiScaledWidth();
        float h = mc.getWindow().getGuiScaledHeight();

        // 1) sensor flags (hostile, aggressive, activity, danger, modded)
        for (Map.Entry<Integer, ClientThreats.Entry> en : ClientThreats.get().entrySet()) {
            if (en.getValue().expires() < now) continue;
            Entity ent = mc.level.getEntity(en.getKey());
            if (ent == null || !ent.isAlive()) continue;
            if (!through && !mc.player.hasLineOfSight(ent)) continue;
            int[] r = project(ent, pt, cam, view, proj, w, h);
            if (r == null) continue;
            boolean isPlayer = ent instanceof AbstractClientPlayer;
            // a flagged player's name goes on its blue box instead (added below), so this one stays unlabelled
            RECTS.add(new Rect(r[0], r[1], r[2], r[3], color(en.getValue().cat()),
                    isPlayer ? null : ent.getName()));
        }

        // 2) every other player on screen: blue box + name, always
        if (sensing) {
            for (AbstractClientPlayer other : mc.level.players()) {
                if (other == mc.player || !other.isAlive() || other.isSpectator()) continue;
                if (!through && !mc.player.hasLineOfSight(other)) continue;
                int[] r = project(other, pt, cam, view, proj, w, h);
                if (r == null) continue;
                // outside the flag box (if any) so both stay readable
                RECTS.add(new Rect(r[0] - 3, r[1] - 3, r[2] + 3, r[3] + 3, PLAYER_COLOR, other.getName()));
            }
        }
    }

    /** Screen rectangle {x1, y1, x2, y2} around the entity's box, or null if it is off screen / behind us. */
    private static int[] project(Entity ent, float pt, Vec3 cam, Matrix4f view, Matrix4f proj, float w, float h) {
        double dx = Mth.lerp(pt, ent.xOld, ent.getX()) - ent.getX();
        double dy = Mth.lerp(pt, ent.yOld, ent.getY()) - ent.getY();
        double dz = Mth.lerp(pt, ent.zOld, ent.getZ()) - ent.getZ();
        return project(ent.getBoundingBox().move(dx, dy, dz).inflate(0.05), cam, view, proj, w, h);
    }

    private static int[] project(AABB box, Vec3 cam, Matrix4f view, Matrix4f proj, float w, float h) {

        // 8 corners in view space
        Vector4f[] v = new Vector4f[8];
        for (int i = 0; i < 8; i++) {
            v[i] = new Vector4f(
                    (float) (((i & 1) == 0 ? box.minX : box.maxX) - cam.x),
                    (float) (((i & 2) == 0 ? box.minY : box.maxY) - cam.y),
                    (float) (((i & 4) == 0 ? box.minZ : box.maxZ) - cam.z), 1.0F);
            view.transform(v[i]);
        }

        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        boolean any = false;
        // walk the 12 edges, clipping each against the near plane (in view space the camera looks down -z)
        for (int a = 0; a < 8; a++) {
            for (int bit = 1; bit <= 4; bit <<= 1) {
                if ((a & bit) != 0) continue;
                Vector4f pa = v[a];
                Vector4f pb = v[a | bit];
                boolean fa = pa.z < -NEAR;
                boolean fb = pb.z < -NEAR;
                if (!fa && !fb) continue;
                Vector4f qa = pa;
                Vector4f qb = pb;
                if (!fa) {
                    qa = new Vector4f(pa).lerp(pb, (-NEAR - pa.z) / (pb.z - pa.z));
                } else if (!fb) {
                    qb = new Vector4f(pb).lerp(pa, (-NEAR - pb.z) / (pa.z - pb.z));
                }
                for (Vector4f q : new Vector4f[] {qa, qb}) {
                    Vector4f c = new Vector4f(q.x, q.y, q.z, 1.0F);
                    proj.transform(c);
                    if (c.w <= 1.0E-5F) continue;
                    float sx = (c.x / c.w * 0.5F + 0.5F) * w;
                    float sy = (1.0F - (c.y / c.w * 0.5F + 0.5F)) * h;
                    minX = Math.min(minX, sx);
                    maxX = Math.max(maxX, sx);
                    minY = Math.min(minY, sy);
                    maxY = Math.max(maxY, sy);
                    any = true;
                }
            }
        }
        if (!any) return null;
        if (maxX < -50 || maxY < -50 || minX > w + 50 || minY > h + 50) return null;
        return new int[] {Math.round(minX), Math.round(minY), Math.round(maxX), Math.round(maxY)};
    }

    // ------------------------------------------------------------------ chest ESP

    /** Chest-mode outlines: unlabelled (we know what they are), always drawn over blocks. */
    private static void captureChests(Camera camera) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 cam = camera.getPosition();
        Matrix4f proj = new Matrix4f(RenderSystem.getProjectionMatrix());
        Matrix4f view = new Matrix4f()
                .rotateZ(FlyCamera.rollDegrees(0.0F) * Mth.DEG_TO_RAD)
                .rotateX(camera.getXRot() * Mth.DEG_TO_RAD)
                .rotateY((camera.getYRot() + 180.0F) * Mth.DEG_TO_RAD);
        float w = mc.getWindow().getGuiScaledWidth();
        float h = mc.getWindow().getGuiScaledHeight();
        for (AABB box : CHESTS) {
            int[] r = project(box, cam, view, proj, w, h);
            if (r != null) RECTS.add(new Rect(r[0], r[1], r[2], r[3], CHEST_COLOR, null));
        }
    }

    /**
     * Rebuilds the list of chest boxes around the player from the loaded chunks' block entities: chests, trapped
     * chests and ender chests. A double chest is one box. Cleared when chest mode is not active.
     */
    public static void scanChests(Minecraft mc) {
        CHESTS.clear();
        if (ClientThreats.mode != ClientThreats.Mode.CHEST || mc.level == null || mc.player == null
                || !TsurugiSuit.hasBriefcase(mc.player)) {
            return;
        }
        BlockPos here = mc.player.blockPosition();
        int reach = (CHEST_RANGE >> 4) + 1;
        Set<BlockPos> merged = new HashSet<>(); // the second half of a double chest, already covered
        for (int cx = -reach; cx <= reach; cx++) {
            for (int cz = -reach; cz <= reach; cz++) {
                ChunkAccess ca = mc.level.getChunk((here.getX() >> 4) + cx, (here.getZ() >> 4) + cz, ChunkStatus.FULL, false);
                if (!(ca instanceof LevelChunk chunk)) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!(be instanceof ChestBlockEntity) && !(be instanceof EnderChestBlockEntity)) continue;
                    BlockPos pos = be.getBlockPos();
                    if (merged.contains(pos) || pos.distSqr(here) > (double) CHEST_RANGE * CHEST_RANGE) continue;
                    AABB box = new AABB(pos);
                    BlockState state = be.getBlockState();
                    if (state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
                        BlockPos other = pos.relative(ChestBlock.getConnectedDirection(state));
                        merged.add(other);
                        box = box.minmax(new AABB(other));
                    }
                    CHESTS.add(box.inflate(0.02));
                    if (CHESTS.size() >= MAX_CHESTS) return;
                }
            }
        }
    }

    /** Called from the HUD render event. */
    public static void draw(GuiGraphics g) {
        if (RECTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        for (Rect r : RECTS) {
            hline(g, r.x1, r.x2, r.y1, w, h, r.color);
            hline(g, r.x1, r.x2, r.y2, w, h, r.color);
            vline(g, r.x1, r.y1, r.y2, w, h, r.color);
            vline(g, r.x2, r.y1, r.y2, w, h, r.color);
        }
        // names last, so no outline is ever drawn over a label
        Font font = mc.font;
        for (Rect r : RECTS) {
            if (r.label == null) continue;
            int tw = font.width(r.label);
            int x = Mth.clamp((r.x1 + r.x2) / 2 - tw / 2, 2, Math.max(2, w - tw - 2));
            int y = Mth.clamp(r.y1 - 12, 1, Math.max(1, h - 10));
            g.fill(x - 2, y - 1, x + tw + 2, y + 9, 0xA0000000);
            g.drawString(font, r.label, x, y, r.color, false);
        }
    }

    private static void hline(GuiGraphics g, int x1, int x2, int y, int w, int h, int color) {
        if (y < 0 || y >= h) return;
        int a = Math.max(0, x1);
        int b = Math.min(w, x2 + 1);
        if (a < b) g.fill(a, y, b, y + 1, color);
    }

    private static void vline(GuiGraphics g, int x, int y1, int y2, int w, int h, int color) {
        if (x < 0 || x >= w) return;
        int a = Math.max(0, y1);
        int b = Math.min(h, y2 + 1);
        if (a < b) g.fill(x, a, x + 1, b, color);
    }
}
