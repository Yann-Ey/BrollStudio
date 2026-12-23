package io.github.yanney.photostudio.client;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.yanney.photostudio.film.Inside;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** Une construction lue dans un fichier : structure du jeu (.nbt), WorldEdit (.schem) ou Litematica (.litematic). */
final class Blueprint {
    static final String FOLDER = "constructions";
    /** Au-delà, l'image devient trop lente à dessiner. */
    static final int MOST = 60_000;
    private static final long HEAVY = 256L << 20;

    final Map<BlockPos, BlockState> blocks = new HashMap<>();
    /** Contenu des coffres, texte des panneaux, têtes. */
    final Map<BlockPos, CompoundTag> data = new HashMap<>();
    /** Les blocs dont une face au moins se voit : les autres ne sont jamais dessinés. */
    final List<BlockPos> shell = new ArrayList<>();
    int width, height, depth;

    /** @param name fichier du joueur, ou {@code minecraft:igloo/top} pour une construction du jeu ou d'un mod */
    static Blueprint load(Path folder, String name) throws IOException {
        int colon = name.indexOf(':');
        CompoundTag tag;
        if (colon > 0) {
            Path file = FabricLoader.getInstance().getModContainer(name.substring(0, colon)).flatMap(m -> m.findPath("data/" + name.substring(0, colon) + "/structure/" + name.substring(colon + 1) + ".nbt")).orElse(null);
            if (file == null) throw new IOException("Construction inconnue : " + name);
            tag = read(file);
        } else {
            Path file = Inside.of(folder.resolve(FOLDER), name);
            if (file == null) throw new IOException("Hors du dossier : " + name);
            tag = read(file);
        }
        Blueprint b = new Blueprint();
        if (tag.contains("Regions")) b.litematic(tag);
        else if (tag.contains("Schematic") || tag.contains("BlockData") || tag.contains("Palette") && tag.contains("Width")) b.sponge(tag.contains("Schematic") ? tag.getCompound("Schematic") : tag);
        else if (tag.contains("blocks")) b.vanilla(tag);
        else throw new IOException("Format inconnu : " + name);
        b.finish();
        return b;
    }

    private static CompoundTag read(Path file) throws IOException {
        byte[] bytes;
        try (InputStream in = Files.newInputStream(file)) {
            bytes = in.readAllBytes();
        }
        boolean zipped = bytes.length > 2 && bytes[0] == 0x1f && (bytes[1] & 255) == 0x8b;
        InputStream in = new ByteArrayInputStream(bytes);
        return zipped ? NbtIo.readCompressed(in, NbtAccounter.create(HEAVY)) : NbtIo.read(new java.io.DataInputStream(in), NbtAccounter.create(HEAVY));
    }

    /** Les constructions du jeu et des mods installés, comme {@code cobblemon:villages/plains/pokecenter}. */
    static List<String> known() {
        List<String> all = new ArrayList<>();
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            String id = mod.getMetadata().getId();
            Path root = mod.findPath("data/" + id + "/structure").orElse(null);
            if (root == null) continue;
            try (Stream<Path> files = Files.walk(root)) {
                files.filter(f -> f.toString().endsWith(".nbt")).map(f -> root.relativize(f).toString().replace('\\', '/')).sorted().forEach(f -> all.add(id + ":" + f.substring(0, f.length() - 4)));
            } catch (IOException | RuntimeException e) {
                System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Constructions illisibles : " + id, e);
            }
        }
        return all;
    }

    private void put(int x, int y, int z, BlockState state) {
        if (state.isAir() || state.is(Blocks.STRUCTURE_VOID) || state.is(Blocks.JIGSAW) || state.is(Blocks.STRUCTURE_BLOCK) || state.is(Blocks.BARRIER) || state.is(Blocks.LIGHT)) return;
        blocks.put(new BlockPos(x, y, z), state);
    }

    private void vanilla(CompoundTag tag) {
        ListTag palette = tag.contains("palettes") ? tag.getList("palettes", Tag.TAG_LIST).getList(0) : tag.getList("palette", Tag.TAG_COMPOUND);
        List<BlockState> states = new ArrayList<>();
        for (int i = 0; i < palette.size(); i++) states.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), palette.getCompound(i)));
        for (Tag t : tag.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag block = (CompoundTag) t;
            ListTag at = block.getList("pos", Tag.TAG_INT);
            BlockPos pos = new BlockPos(at.getInt(0), at.getInt(1), at.getInt(2));
            BlockState state = states.get(block.getInt("state"));
            CompoundTag nbt = block.getCompound("nbt");
            // Un bloc de montage laisse sa place à un autre quand le jeu construit un village.
            if (state.is(Blocks.JIGSAW)) state = parse(nbt.getString("final_state"));
            put(pos.getX(), pos.getY(), pos.getZ(), state);
            if (!nbt.isEmpty()) data.put(pos, nbt);
        }
    }

    private static BlockState parse(String text) {
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), text, false).blockState();
        } catch (CommandSyntaxException e) {
            // Un bloc d'un mod absent laisse un trou, sans perdre le reste.
            return Blocks.AIR.defaultBlockState();
        }
    }

    private void sponge(CompoundTag tag) throws IOException {
        CompoundTag inner = tag.contains("Blocks", Tag.TAG_COMPOUND) ? tag.getCompound("Blocks") : tag;
        int w = tag.getShort("Width") & 0xFFFF, l = tag.getShort("Length") & 0xFFFF, h = tag.getShort("Height") & 0xFFFF;
        CompoundTag palette = inner.getCompound("Palette");
        Map<Integer, BlockState> states = new HashMap<>();
        for (String key : palette.getAllKeys()) states.put(palette.getInt(key), parse(key));
        byte[] raw = inner.getByteArray(inner.contains("Data") ? "Data" : "BlockData");
        int at = 0;
        long total = (long) w * h * l;
        for (long i = 0; i < total; i++) {
            int value = 0, shift = 0;
            while (true) {
                if (at >= raw.length || shift > 28) throw new IOException("Fichier coupé");
                byte b = raw[at++];
                value |= (b & 127) << shift;
                if (b >= 0) break;
                shift += 7;
            }
            BlockState state = states.get(value);
            if (state != null) put((int) (i % w), (int) (i / ((long) w * l)), (int) (i / w % l), state);
        }
        for (Tag t : inner.getList("BlockEntities", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            int[] pos = e.getIntArray("Pos");
            if (pos.length == 3) data.put(new BlockPos(pos[0], pos[1], pos[2]), e.contains("Data") ? e.getCompound("Data") : e);
        }
    }

    private void litematic(CompoundTag tag) throws IOException {
        CompoundTag regions = tag.getCompound("Regions");
        for (String name : regions.getAllKeys()) {
            CompoundTag region = regions.getCompound(name);
            CompoundTag size = region.getCompound("Size"), pos = region.getCompound("Position");
            int sx = size.getInt("x"), sy = size.getInt("y"), sz = size.getInt("z"), w = Math.abs(sx), h = Math.abs(sy), l = Math.abs(sz);
            // Une taille négative veut dire que la zone part dans l'autre sens.
            int ox = pos.getInt("x") + Math.min(0, sx + 1), oy = pos.getInt("y") + Math.min(0, sy + 1), oz = pos.getInt("z") + Math.min(0, sz + 1);
            ListTag palette = region.getList("BlockStatePalette", Tag.TAG_COMPOUND);
            List<BlockState> states = new ArrayList<>();
            for (int i = 0; i < palette.size(); i++) states.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), palette.getCompound(i)));
            long[] packed = region.getLongArray("BlockStates");
            int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(Math.max(1, states.size() - 1)));
            long mask = (1L << bits) - 1, total = (long) w * h * l;
            if (packed.length < (total * bits + 63) / 64) throw new IOException("Fichier coupé");
            for (long i = 0; i < total; i++) {
                long bit = i * bits;
                int word = (int) (bit >> 6), shift = (int) (bit & 63);
                long value = packed[word] >>> shift;
                if (shift + bits > 64) value |= packed[word + 1] << 64 - shift;
                int id = (int) (value & mask);
                if (id < states.size()) put(ox + (int) (i % w), oy + (int) (i / ((long) w * l)), oz + (int) (i / w % l), states.get(id));
            }
        }
    }

    /** Ramène le coin à zéro et trouve les blocs visibles. */
    private void finish() throws IOException {
        if (blocks.isEmpty()) throw new IOException("Construction vide");
        int x0 = Integer.MAX_VALUE, y0 = x0, z0 = x0, x1 = Integer.MIN_VALUE, y1 = x1, z1 = x1;
        for (BlockPos p : blocks.keySet()) {
            x0 = Math.min(x0, p.getX());
            y0 = Math.min(y0, p.getY());
            z0 = Math.min(z0, p.getZ());
            x1 = Math.max(x1, p.getX());
            y1 = Math.max(y1, p.getY());
            z1 = Math.max(z1, p.getZ());
        }
        width = x1 - x0 + 1;
        height = y1 - y0 + 1;
        depth = z1 - z0 + 1;
        if (x0 != 0 || y0 != 0 || z0 != 0) {
            Map<BlockPos, BlockState> moved = new HashMap<>();
            for (var e : blocks.entrySet()) moved.put(e.getKey().offset(-x0, -y0, -z0), e.getValue());
            blocks.clear();
            blocks.putAll(moved);
            Map<BlockPos, CompoundTag> movedData = new HashMap<>();
            for (var e : data.entrySet()) movedData.put(e.getKey().offset(-x0, -y0, -z0), e.getValue());
            data.clear();
            data.putAll(movedData);
        }
        for (BlockPos p : blocks.keySet()) {
            boolean seen = false;
            for (Direction d : Direction.values()) {
                BlockState next = blocks.get(p.relative(d));
                seen |= next == null || !next.canOcclude();
            }
            if (seen) shell.add(p);
        }
        if (shell.size() > MOST) throw new IOException("Trop de blocs : " + shell.size());
    }

    /** Recopie une zone du monde dans un fichier de structure, que le jeu sait aussi relire. */
    static void copy(Level level, BlockPos a, BlockPos b, Path to) throws IOException {
        BlockPos from = BlockPos.min(a, b), last = BlockPos.max(a, b);
        ListTag palette = new ListTag(), blocks = new ListTag();
        Map<BlockState, Integer> ids = new HashMap<>();
        for (BlockPos p : BlockPos.betweenClosed(from, last)) {
            BlockState state = level.getBlockState(p);
            if (state.isAir()) continue;
            int id = ids.computeIfAbsent(state, s -> {
                palette.add(NbtUtils.writeBlockState(s));
                return palette.size() - 1;
            });
            CompoundTag block = new CompoundTag();
            block.put("pos", ints(p.getX() - from.getX(), p.getY() - from.getY(), p.getZ() - from.getZ()));
            block.putInt("state", id);
            var entity = level.getBlockEntity(p);
            if (entity != null) block.put("nbt", entity.saveWithId(level.registryAccess()));
            blocks.add(block);
        }
        if (blocks.isEmpty()) throw new IOException("Zone vide");
        CompoundTag tag = NbtUtils.addCurrentDataVersion(new CompoundTag());
        tag.put("size", ints(last.getX() - from.getX() + 1, last.getY() - from.getY() + 1, last.getZ() - from.getZ() + 1));
        tag.put("palette", palette);
        tag.put("blocks", blocks);
        tag.put("entities", new ListTag());
        Files.createDirectories(to.getParent());
        NbtIo.writeCompressed(tag, to);
    }

    private static ListTag ints(int... values) {
        ListTag list = new ListTag();
        for (int v : values) list.add(net.minecraft.nbt.IntTag.valueOf(v));
        return list;
    }
}
