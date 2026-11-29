package net.tsurugi.suit;

import com.mojang.datafixers.util.Pair;
import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * Chat command "locate X Y" (no slash). X is one of feature / jigsaw / template / structure, like /place, and
 * Y is a resource id of that kind, vanilla or modded (e.g. "locate structure minecraft:stronghold").
 * Free: no hunger cost. Needs the suit worn.
 *
 * What "nearest" means for each kind:
 * - structure: the real nearest one, using the same search as /locate structure.
 * - jigsaw (template pool): the nearest structure that uses the pool (directly, or through jigsaw connections).
 * - template: the nearest structure that can contain that template (via the pools it is in, or its folder name).
 * - feature: the nearest biome that can generate it (features have no stored positions in the world).
 * - poi: the nearest point of interest of that type (villager workstations, beds, bells, nether portals...),
 *   same as /locate poi, within 256 blocks.
 */
public final class Locator {
    public static final byte FEATURE = 0;
    public static final byte JIGSAW = 1;
    public static final byte TEMPLATE = 2;
    public static final byte STRUCTURE = 3;
    public static final byte POI = 4;
    public static final String[] KINDS = {"feature", "jigsaw", "template", "structure", "poi"};

    private static final Pattern TRIGGER = Pattern.compile(
            "^\\s*locate\\s+(feature|jigsaw|template|structure|poi)(?:\\s+(\\S+))?\\s*$", Pattern.CASE_INSENSITIVE);
    /** Same radius as /locate structure (in chunks) and /locate biome (in blocks). */
    private static final int STRUCTURE_RADIUS_CHUNKS = 100;
    private static final int BIOME_RADIUS = 6400;
    /** Same radius as /locate poi (blocks). */
    private static final int POI_RADIUS = 256;
    /** Keep a suggestion list under the 1 MB packet limit. */
    private static final int MAX_LIST_CHARS = 800_000;

    private record Request(byte kind, String id) {}

    private static final Map<UUID, Request> PENDING = new ConcurrentHashMap<>();
    private static PoolIndex index;
    private static Object indexOwner;

    private Locator() {}

    public static byte kindOf(String x) {
        for (byte i = 0; i < KINDS.length; i++) {
            if (KINDS[i].equalsIgnoreCase(x)) return i;
        }
        return -1;
    }

    /** Chat event: queue the request (answered next tick, after the player's own chat line). */
    public static void request(ServerPlayer p, String chat) {
        Matcher m = TRIGGER.matcher(chat == null ? "" : chat);
        if (!m.matches() || !TsurugiSuit.hasBriefcase(p)) return;
        PENDING.put(p.getUUID(), new Request(kindOf(m.group(1)), m.group(2)));
    }

    public static void tick(ServerPlayer p) {
        Request r = PENDING.remove(p.getUUID());
        if (r == null) return;
        try {
            run(p, r);
        } catch (Exception ex) {
            p.sendSystemMessage(Diagnosis.prefix().append(Component.translatable("msg.tsurugi.locate.error")
                    .withStyle(ChatFormatting.RED)));
        }
    }

    public static void forget(UUID id) {
        PENDING.remove(id);
    }

    public static void clearCache() {
        index = null;
        indexOwner = null;
    }

    // ------------------------------------------------------------------ suggestion lists (sent to the client)

    /** Sorted resource ids of one kind, for the chat autocomplete. */
    public static List<String> list(ServerPlayer p, byte kind) {
        ServerLevel level = p.serverLevel();
        RegistryAccess ra = level.registryAccess();
        Set<ResourceLocation> ids = new HashSet<>();
        switch (kind) {
            case STRUCTURE -> ids.addAll(ra.registryOrThrow(Registries.STRUCTURE).keySet());
            case JIGSAW -> ids.addAll(ra.registryOrThrow(Registries.TEMPLATE_POOL).keySet());
            case POI -> ids.addAll(ra.registryOrThrow(Registries.POINT_OF_INTEREST_TYPE).keySet());
            case FEATURE -> {
                ids.addAll(ra.registryOrThrow(Registries.CONFIGURED_FEATURE).keySet());
                ids.addAll(ra.registryOrThrow(Registries.PLACED_FEATURE).keySet());
            }
            case TEMPLATE -> level.getStructureManager().listTemplates().forEach(ids::add);
            default -> {
            }
        }
        List<String> out = new ArrayList<>(ids.size());
        for (ResourceLocation id : ids) out.add(id.toString());
        out.sort(null);
        int chars = 0;
        for (int i = 0; i < out.size(); i++) {
            chars += out.get(i).length() + 3;
            if (chars > MAX_LIST_CHARS) return new ArrayList<>(out.subList(0, i));
        }
        return out;
    }

    // ------------------------------------------------------------------ the command

    private static void run(ServerPlayer p, Request r) {
        if (!TsurugiSuit.isPiloting(p)) {
            reply(p, Component.translatable("msg.tsurugi.locate.offline").withStyle(ChatFormatting.GRAY));
            return;
        }
        String kind = KINDS[r.kind];
        if (r.id == null) {
            reply(p, Component.translatable("msg.tsurugi.locate.usage").withStyle(ChatFormatting.GRAY));
            return;
        }
        ResourceLocation id = ResourceLocation.tryParse(r.id.toLowerCase());
        if (id == null) {
            reply(p, Component.translatable("msg.tsurugi.locate.unknown", kind, r.id).withStyle(ChatFormatting.RED));
            return;
        }
        ServerLevel level = p.serverLevel();
        RegistryAccess ra = level.registryAccess();
        BlockPos origin = p.blockPosition();

        switch (r.kind) {
            case STRUCTURE -> {
                Registry<Structure> reg = ra.registryOrThrow(Registries.STRUCTURE);
                var holder = reg.getHolder(ResourceKey.create(Registries.STRUCTURE, id));
                if (holder.isEmpty()) {
                    unknown(p, kind, id);
                    return;
                }
                List<Holder<Structure>> one = new ArrayList<>();
                one.add(holder.get());
                reportStructure(p, kind, id, null, nearest(level, origin, one));
            }
            case JIGSAW -> {
                if (!ra.registryOrThrow(Registries.TEMPLATE_POOL).containsKey(id)) {
                    unknown(p, kind, id);
                    return;
                }
                Set<ResourceLocation> users = index(level).poolToStructures.getOrDefault(id, Set.of());
                reportStructure(p, kind, id, users, users.isEmpty() ? null : nearest(level, origin, holders(ra, users)));
            }
            case TEMPLATE -> {
                if (level.getStructureManager().get(id).isEmpty()) {
                    unknown(p, kind, id);
                    return;
                }
                Set<ResourceLocation> users = new LinkedHashSet<>(index(level).templateToStructures.getOrDefault(id, Set.of()));
                // standalone templates (igloo/top, shipwreck/with_mast...) live in a folder named after their structure
                String path = id.getPath();
                int slash = path.indexOf('/');
                if (slash > 0) {
                    ResourceLocation folder = ResourceLocation.tryParse(id.getNamespace() + ":" + path.substring(0, slash));
                    if (folder != null && ra.registryOrThrow(Registries.STRUCTURE).containsKey(folder)) users.add(folder);
                }
                reportStructure(p, kind, id, users, users.isEmpty() ? null : nearest(level, origin, holders(ra, users)));
            }
            case POI -> {
                ResourceKey<PoiType> key = ResourceKey.create(Registries.POINT_OF_INTEREST_TYPE, id);
                if (ra.registryOrThrow(Registries.POINT_OF_INTEREST_TYPE).getHolder(key).isEmpty()) {
                    unknown(p, kind, id);
                    return;
                }
                Optional<Pair<Holder<PoiType>, BlockPos>> found =
                        level.getPoiManager().findClosestWithType(h -> h.is(key), origin, POI_RADIUS, PoiManager.Occupancy.ANY);
                if (found.isEmpty()) {
                    notFound(p, kind, id);
                    return;
                }
                BlockPos pos = found.get().getSecond();
                reply(p, Component.translatable("msg.tsurugi.locate.found", kind, id.toString(),
                        coords(pos), distance(origin, pos)).withStyle(ChatFormatting.GREEN));
            }
            case FEATURE -> {
                ConfiguredFeature<?, ?> cf = ra.registryOrThrow(Registries.CONFIGURED_FEATURE).get(id);
                PlacedFeature pf = ra.registryOrThrow(Registries.PLACED_FEATURE).get(id);
                if (cf == null && pf == null) {
                    unknown(p, kind, id);
                    return;
                }
                Predicate<Holder<Biome>> uses = b -> usesFeature(b.value(), cf, pf);
                Pair<BlockPos, Holder<Biome>> found = level.findClosestBiome3d(uses, origin, BIOME_RADIUS, 32, 64);
                if (found == null) {
                    notFound(p, kind, id);
                    return;
                }
                String biome = found.getSecond().unwrapKey().map(k -> k.location().toString()).orElse("?");
                reply(p, Component.translatable("msg.tsurugi.locate.feature", id.toString(), biome,
                        coords(found.getFirst()), distance(origin, found.getFirst()))
                        .withStyle(ChatFormatting.GREEN));
            }
            default -> {
            }
        }
    }

    private static void reportStructure(ServerPlayer p, String kind, ResourceLocation id, Set<ResourceLocation> users,
                                        Pair<BlockPos, Holder<Structure>> found) {
        if (found == null) {
            if (users != null && users.isEmpty()) {
                reply(p, Component.translatable("msg.tsurugi.locate.no_users", kind, id.toString())
                        .withStyle(ChatFormatting.RED));
            } else {
                notFound(p, kind, id);
            }
            return;
        }
        BlockPos pos = found.getFirst();
        String structure = found.getSecond().unwrapKey().map(k -> k.location().toString()).orElse("?");
        BlockPos origin = p.blockPosition();
        if (users == null) { // plain "structure"
            reply(p, Component.translatable("msg.tsurugi.locate.found", kind, id.toString(),
                    coords(pos), distance(origin, pos)).withStyle(ChatFormatting.GREEN));
        } else { // jigsaw / template: say which structure it is found in
            reply(p, Component.translatable("msg.tsurugi.locate.found_in", kind, id.toString(), structure,
                    coords(pos), distance(origin, pos)).withStyle(ChatFormatting.GREEN));
        }
    }

    private static Pair<BlockPos, Holder<Structure>> nearest(ServerLevel level, BlockPos origin, List<Holder<Structure>> candidates) {
        if (candidates.isEmpty()) return null;
        HolderSet<Structure> set = HolderSet.direct(candidates);
        return level.getChunkSource().getGenerator().findNearestMapStructure(level, set, origin, STRUCTURE_RADIUS_CHUNKS, false);
    }

    private static List<Holder<Structure>> holders(RegistryAccess ra, Set<ResourceLocation> ids) {
        Registry<Structure> reg = ra.registryOrThrow(Registries.STRUCTURE);
        List<Holder<Structure>> out = new ArrayList<>();
        for (ResourceLocation id : ids) {
            reg.getHolder(ResourceKey.create(Registries.STRUCTURE, id)).ifPresent(out::add);
        }
        return out;
    }

    private static boolean usesFeature(Biome biome, ConfiguredFeature<?, ?> cf, PlacedFeature pf) {
        for (HolderSet<PlacedFeature> step : biome.getGenerationSettings().features()) {
            for (Holder<PlacedFeature> ph : step) {
                PlacedFeature f = ph.value();
                if (pf != null && f == pf) return true;
                if (cf != null && f.getFeatures().anyMatch(x -> x == cf)) return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ messages

    private static void reply(ServerPlayer p, Component body) {
        p.sendSystemMessage(Diagnosis.prefix().append(body));
    }

    private static void unknown(ServerPlayer p, String kind, ResourceLocation id) {
        reply(p, Component.translatable("msg.tsurugi.locate.unknown", kind, id.toString()).withStyle(ChatFormatting.RED));
    }

    private static void notFound(ServerPlayer p, String kind, ResourceLocation id) {
        reply(p, Component.translatable("msg.tsurugi.locate.none", kind, id.toString()).withStyle(ChatFormatting.RED));
    }

    private static int distance(BlockPos a, BlockPos b) {
        double dx = a.getX() - b.getX();
        double dz = a.getZ() - b.getZ();
        return (int) Math.round(Math.sqrt(dx * dx + dz * dz));
    }

    /** "[x, ~, z]", click to copy. Height is unknown for most results, like vanilla's /locate. */
    private static Component coords(BlockPos pos) {
        String copy = pos.getX() + " ~ " + pos.getZ();
        MutableComponent c = Component.literal(pos.getX() + ", ~, " + pos.getZ()).withStyle(s -> s
                .withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, copy))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                        Component.translatable("msg.tsurugi.locate.copy"))));
        return ComponentUtils.wrapInSquareBrackets(c);
    }

    // ------------------------------------------------------------------ pool / template index

    private static PoolIndex index(ServerLevel level) {
        Object owner = level.getServer();
        if (index == null || indexOwner != owner) {
            index = new PoolIndex(level);
            indexOwner = owner;
        }
        return index;
    }

    /**
     * Which structures use which template pools and templates. Built once per world, the first time a jigsaw or
     * template lookup runs, by walking every jigsaw structure's start pool through the jigsaw blocks of its pieces
     * (so pools and templates from mods are included). Can take a moment on very large modpacks.
     */
    private static final class PoolIndex {
        final Map<ResourceLocation, Set<ResourceLocation>> poolToStructures = new HashMap<>();
        final Map<ResourceLocation, Set<ResourceLocation>> templateToStructures = new HashMap<>();

        private record PoolInfo(Set<ResourceLocation> children, Set<ResourceLocation> templates) {}

        private static final Pattern RES = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
        private final Map<ResourceLocation, PoolInfo> infoCache = new HashMap<>();

        PoolIndex(ServerLevel level) {
            RegistryAccess ra = level.registryAccess();
            Registry<Structure> structures = ra.registryOrThrow(Registries.STRUCTURE);
            Registry<StructureTemplatePool> pools = ra.registryOrThrow(Registries.TEMPLATE_POOL);
            StructureTemplateManager mgr = level.getStructureManager();
            RandomSource rnd = RandomSource.create(0L);

            for (Map.Entry<ResourceKey<Structure>, Structure> e : structures.entrySet()) {
                ResourceLocation sid = e.getKey().location();
                Holder<StructureTemplatePool> start = startPool(e.getValue());
                if (start == null) continue;
                Deque<ResourceLocation> queue = new ArrayDeque<>();
                start.unwrapKey().ifPresent(k -> queue.add(k.location()));
                Set<ResourceLocation> seen = new HashSet<>();
                while (!queue.isEmpty() && seen.size() < 5000) {
                    ResourceLocation pid = queue.poll();
                    if (!seen.add(pid)) continue;
                    poolToStructures.computeIfAbsent(pid, k -> new LinkedHashSet<>()).add(sid);
                    PoolInfo info = infoCache.computeIfAbsent(pid, k -> inspect(k, pools, mgr, rnd));
                    for (ResourceLocation t : info.templates) {
                        templateToStructures.computeIfAbsent(t, k -> new LinkedHashSet<>()).add(sid);
                    }
                    queue.addAll(info.children);
                }
            }
        }

        private PoolInfo inspect(ResourceLocation pid, Registry<StructureTemplatePool> pools,
                                 StructureTemplateManager mgr, RandomSource rnd) {
            Set<ResourceLocation> children = new LinkedHashSet<>();
            Set<ResourceLocation> templates = new LinkedHashSet<>();
            StructureTemplatePool pool = pools.get(pid);
            if (pool == null) return new PoolInfo(children, templates);
            pool.getFallback().unwrapKey().ifPresent(k -> children.add(k.location()));
            Set<StructurePoolElement> elements = new LinkedHashSet<>(pool.getShuffledTemplates(rnd));
            for (StructurePoolElement el : elements) {
                try {
                    // single/legacy/list elements print their template id(s), e.g. "Single[Left[minecraft:village/...]]"
                    Matcher m = RES.matcher(el.toString());
                    while (m.find()) {
                        ResourceLocation t = ResourceLocation.tryParse(m.group());
                        if (t != null) templates.add(t);
                    }
                    for (StructureTemplate.StructureBlockInfo jb
                            : el.getShuffledJigsawBlocks(mgr, BlockPos.ZERO, Rotation.NONE, rnd)) {
                        CompoundTag nbt = jb.nbt();
                        if (nbt == null) continue;
                        ResourceLocation target = ResourceLocation.tryParse(nbt.getString("pool"));
                        if (target != null && !target.getPath().equals("empty")) children.add(target);
                    }
                } catch (Exception ignored) {
                    // a broken or missing piece in some pack must not break the whole index
                }
            }
            return new PoolInfo(children, templates);
        }

        /** JigsawStructure keeps its start pool in a private field with no getter; it is the only Holder it has. */
        @SuppressWarnings("unchecked")
        private static Holder<StructureTemplatePool> startPool(Structure s) {
            if (!(s instanceof JigsawStructure)) return null;
            try {
                for (Class<?> c = s.getClass(); c != null && c != Structure.class; c = c.getSuperclass()) {
                    for (Field f : c.getDeclaredFields()) {
                        if (Holder.class.isAssignableFrom(f.getType())) {
                            f.setAccessible(true);
                            return (Holder<StructureTemplatePool>) f.get(s);
                        }
                    }
                }
            } catch (Exception | LinkageError ignored) {
                // fall through
            }
            return null;
        }
    }
}
