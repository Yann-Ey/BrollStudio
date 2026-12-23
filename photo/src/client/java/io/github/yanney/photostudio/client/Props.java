package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.math.Axis;
import io.github.yanney.photostudio.film.Inside;
import io.github.yanney.photostudio.math.Ease;
import io.github.yanney.photostudio.model.Figure;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AbstractChestBlock;
import net.minecraft.world.level.block.BeaconBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Dessine les accessoires : blocs, objets, constructions, images et particules. Le jeu n'en connaît que la place. */
final class Props {
    static final String IMAGES = "images", GUIDES = "guides", CAPES = "capes", TEXTURES = "textures";
    private static final int FULL = OverlayTexture.NO_OVERLAY;

    /** Une image chargée. @param ratio largeur sur hauteur @param clear vrai si elle a des endroits à moitié transparents */
    record Picture(ResourceLocation id, float ratio, boolean clear) {}

    /** Un accessoire prêt à dessiner. */
    private static final class Made {
        String role;
        BlockState state;
        BlockEntity entity;
        ItemStack stack = ItemStack.EMPTY;
        Blueprint print;
        Miniature world;
        final Map<BlockPos, BlockEntity> entities = new HashMap<>();
        Picture picture;
        Statue statue;
        List<ResourceLocation> sprites = List.of();
    }

    private final Stage stage;
    final Trinkets trinkets;
    private final Minecraft mc = Minecraft.getInstance();
    private final Map<Integer, Made> made = new HashMap<>();
    private final Map<String, Picture> pictures = new HashMap<>();
    /** La figure en cours : un coffre demande son ouverture pendant le dessin. */
    private float opening;

    Props(Stage stage) {
        this.stage = stage;
        trinkets = new Trinkets(stage, this);
    }

    void clear() {
        made.clear();
        trinkets.clear();
        // Les images peuvent avoir changé sur le disque d'ici la prochaine fois.
        pictures.values().forEach(p -> {
            if (p != null) mc.getTextureManager().release(p.id);
        });
        pictures.clear();
    }

    /** Le fichier a changé : sa prochaine lecture repart du disque. */
    void forget(String key) {
        pictures.keySet().removeIf(k -> k.equals(key) || k.startsWith(key + "#"));
    }

    void keep(java.util.Set<Integer> ids) {
        made.keySet().retainAll(ids);
    }

    /** @return faux si le nom ne donne rien : l'ancien accessoire reste */
    boolean make(Figure f, ClientLevel level) {
        Made m = new Made();
        m.role = f.role;
        String what = f.subject().trim();
        switch (f.kind()) {
            case Figure.BLOCK -> {
                m.state = block(what);
                if (m.state == null) return false;
                m.entity = entity(m.state, BlockPos.containing(f.x, f.y, f.z), null, level);
                m.world = new Miniature(Map.of(BlockPos.ZERO, m.state), 1);
            }
            case Figure.ITEM -> {
                m.stack = item(what);
                if (m.stack.isEmpty()) return false;
            }
            case Figure.IMAGE -> {
                m.picture = picture(IMAGES, what);
                if (m.picture == null) return false;
            }
            case Figure.MODEL -> {
                try {
                    m.statue = Statue.load(this, stage.studio.folder, Statue.FOLDER, what);
                } catch (IOException | RuntimeException e) {
                    System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Modèle illisible : " + what, e);
                    stage.studio.notice = stage.text("photostudio.error.read", what);
                    return false;
                }
                if (m.statue.unpainted()) stage.studio.notice = stage.text("photostudio.model.unpainted");
            }
            case Figure.PARTICLE -> {
                m.sprites = sprites(what);
                if (m.sprites.isEmpty()) return false;
            }
            case Figure.STRUCTURE -> {
                try {
                    m.print = Blueprint.load(stage.studio.folder, what);
                } catch (IOException | RuntimeException e) {
                    System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Construction illisible : " + what, e);
                    stage.studio.notice = stage.text("photostudio.error.read", what);
                    return false;
                }
                m.world = new Miniature(m.print.blocks, m.print.height);
                for (BlockPos p : m.print.shell) {
                    BlockEntity e = entity(m.print.blocks.get(p), p, m.print.data.get(p), level);
                    if (e != null) m.entities.put(p, e);
                }
            }
            case Figure.SCREEN -> {
                if (f.watches() == 0) return false;
            }
            case Figure.ATTACK -> {
                if (stage.attacks.strike(f) == null) return false;
            }
            default -> {
                return false;
            }
        }
        made.put(f.id, m);
        return true;
    }

    /** La place que prend l'accessoire, pour l'attraper à la souris. */
    AABB box(Figure f) {
        if (f.isAttack()) {
            AABB seen = stage.attacks.box(f);
            // Avant sa première particule, elle s'attrape là d'où elle part.
            return seen != null ? seen : new AABB(f.x, f.y, f.z, f.x, f.y, f.z).inflate(.4).move(0, .4, 0);
        }
        Made m = made.get(f.id);
        double w = 1, h = 1;
        if (m != null && m.print != null) {
            w = Math.max(m.print.width, m.print.depth);
            h = m.print.height;
        } else if (m != null && m.picture != null) {
            w = m.picture.ratio;
        } else if (f.kind().equals(Figure.SCREEN)) {
            w = stage.studio.settings.aspect();
        } else if (m != null && m.statue != null) {
            w = m.statue.width();
            h = m.statue.height();
        } else if (m != null && !m.sprites.isEmpty()) {
            w = Math.max(.5, f.spread * 2);
            h = w;
        }
        w *= f.scale / 2;
        return new AABB(f.x - w, f.y, f.z - w, f.x + w, f.y + h * f.scale, f.z + w);
    }

    // Lire les noms

    static BlockState block(String text) {
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), text, false).blockState();
        } catch (CommandSyntaxException e) {
            return null;
        }
    }

    /** {@code diamond_sword}, ou {@code diamond_sword[enchantments={sharpness:5}]} comme dans /give, ou {@code objets/epee.png}. */
    ItemStack item(String text) {
        if (text.isBlank() || mc.level == null) return ItemStack.EMPTY;
        if (text.trim().startsWith(Figure.TRINKETS)) return trinkets.stack(text.trim());
        try {
            var read = new ItemParser(mc.level.registryAccess()).parse(new StringReader(text.trim()));
            return new ItemStack(read.item(), 1, read.components());
        } catch (CommandSyntaxException e) {
            return ItemStack.EMPTY;
        }
    }

    /** Les images d'une particule : {@code flame}, ou toutes celles de {@code generic} : generic_0, generic_1… */
    private List<ResourceLocation> sprites(String name) {
        ResourceLocation id = ResourceLocation.tryParse(name.toLowerCase(java.util.Locale.ROOT));
        if (id == null) return List.of();
        List<ResourceLocation> found = new ArrayList<>();
        ResourceLocation one = id.withPath(p -> "textures/particle/" + p + ".png");
        if (mc.getResourceManager().getResource(one).isPresent()) found.add(one);
        for (int i = 0; i < 64; i++) {
            int n = i;
            ResourceLocation next = id.withPath(p -> "textures/particle/" + p + "_" + n + ".png");
            if (mc.getResourceManager().getResource(next).isPresent()) found.add(next);
            else if (i > 0) break;
        }
        return found;
    }

    Picture picture(String folder, String name) {
        String key = folder + "/" + name;
        if (pictures.containsKey(key)) return pictures.get(key);
        Path file = Inside.of(stage.studio.folder.resolve(folder), name);
        Picture made = file != null && Files.isRegularFile(file) ? register(key, () -> Files.newInputStream(file)) : null;
        if (made == null) stage.studio.notice = stage.text("photostudio.error.read", name);
        pictures.put(key, made);
        return made;
    }

    interface Source {
        InputStream open() throws IOException;
    }

    /** Donne une image au jeu, une seule fois par nom. @return {@code null} si elle est illisible */
    Picture register(String key, Source source) {
        if (pictures.get(key) != null) return pictures.get(key);
        try (InputStream in = source.open()) {
            BufferedImage read = ImageIO.read(in);
            if (read == null) return null;
            boolean clear = false;
            NativeImage image = new NativeImage(read.getWidth(), read.getHeight(), false);
            for (int y = 0; y < read.getHeight(); y++) for (int x = 0; x < read.getWidth(); x++) {
                int c = read.getRGB(x, y), alpha = c >>> 24;
                clear |= alpha > 5 && alpha < 250;
                image.setPixelRGBA(x, y, c & 0xFF00FF00 | c >> 16 & 255 | (c & 255) << 16);
            }
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("photostudio", "image/" + Integer.toHexString(key.hashCode()));
            mc.getTextureManager().register(id, new DynamicTexture(image));
            Picture made = new Picture(id, read.getWidth() / (float) read.getHeight(), clear);
            pictures.put(key, made);
            return made;
        } catch (IOException | RuntimeException e) {
            System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Image illisible : " + key, e);
            return null;
        }
    }

    static boolean opens(BlockState s) {
        return s != null && (s.getBlock() instanceof AbstractChestBlock<?> || s.getBlock() instanceof ShulkerBoxBlock || s.getBlock() instanceof BeaconBlock);
    }

    /** Coffre, panneau, tête, bannière… : une partie du bloc est dessinée par un objet à part. */
    private BlockEntity entity(BlockState state, BlockPos pos, CompoundTag data, ClientLevel level) {
        if (!(state.getBlock() instanceof EntityBlock maker)) return null;
        BlockEntity e;
        // Le jeu ouvre ces blocs petit à petit ; ici, leur ouverture vient du réglage.
        if (state.getBlock() instanceof ChestBlock && state.is(net.minecraft.world.level.block.Blocks.CHEST)) {
            e = new ChestBlockEntity(pos, state) {
                @Override
                public float getOpenNess(float partial) {
                    return opening;
                }
            };
        } else if (state.getBlock() instanceof EnderChestBlock) {
            e = new EnderChestBlockEntity(pos, state) {
                @Override
                public float getOpenNess(float partial) {
                    return opening;
                }
            };
        } else if (state.getBlock() instanceof ShulkerBoxBlock box) {
            e = new ShulkerBoxBlockEntity(box.getColor(), pos, state) {
                @Override
                public float getProgress(float partial) {
                    return opening;
                }
            };
        } else if (state.getBlock() instanceof BeaconBlock) {
            e = new BeaconBlockEntity(pos, state) {
                @Override
                public List<BeaconBeamSection> getBeamSections() {
                    return opening > 0 ? List.of(new BeaconBeamSection(-1)) : List.of();
                }
            };
        } else {
            e = maker.newBlockEntity(pos, state);
        }
        if (e == null || mc.getBlockEntityRenderDispatcher().getRenderer(e) == null) return null;
        if (data != null) {
            try {
                e.loadWithComponents(data, level.registryAccess());
            } catch (RuntimeException ex) {
                // Un contenu abîmé ne doit pas faire perdre le bloc.
                System.getLogger("photostudio").log(System.Logger.Level.DEBUG, "Contenu ignoré : " + state, ex);
            }
        }
        e.setLevel(level);
        return e;
    }

    // Dessiner

    /** Le repère est déjà posé aux pieds de l'accessoire, tourné et à sa taille. */
    void draw(Figure f, PoseStack pose, MultiBufferSource buffers, int light) {
        Made m = made.get(f.id);
        if (m == null) return;
        opening = f.open;
        pose.pushPose();
        switch (f.kind()) {
            case Figure.BLOCK -> {
                // L'avant d'un bloc regarde le nord, celui d'un personnage regarde le sud.
                pose.mulPose(Axis.YP.rotationDegrees(180));
                pose.translate(-.5, 0, -.5);
                blocks(m, List.of(BlockPos.ZERO), f, pose, buffers, light);
                if (m.entity != null) entity(m.entity, f, pose, buffers, light);
            }
            case Figure.STRUCTURE -> {
                pose.mulPose(Axis.YP.rotationDegrees(180));
                pose.translate(-m.print.width / 2f, 0, -m.print.depth / 2f);
                blocks(m, m.print.shell, f, pose, buffers, light);
                m.entities.forEach((p, e) -> {
                    pose.pushPose();
                    pose.translate(p.getX(), p.getY(), p.getZ());
                    entity(e, f, pose, buffers, light);
                    pose.popPose();
                });
            }
            case Figure.ITEM -> {
                pose.translate(0, .5, 0);
                mc.getItemRenderer().renderStatic(m.stack, ItemDisplayContext.FIXED, light, FULL, pose, buffers, mc.level, f.id);
            }
            case Figure.IMAGE -> {
                VertexConsumer to = buffers.getBuffer(RenderType.entityTranslucent(m.picture.id));
                float half = m.picture.ratio / 2;
                quad(to, pose, -half, 0, half, 1, f.tint, light);
            }
            case Figure.MODEL -> {
                // Dans Blockbench, l'avant est au nord.
                pose.mulPose(Axis.YP.rotationDegrees(180));
                m.statue.draw(f, pose, buffers, light, stage.remember(f));
            }
            case Figure.SCREEN -> stage.monitor.screen(f, pose, buffers, light);
            case Figure.PARTICLE -> particles(f, m, pose, buffers, light);
            default -> {}
        }
        pose.popPose();
    }

    private void blocks(Made m, List<BlockPos> list, Figure f, PoseStack pose, MultiBufferSource buffers, int light) {
        var renderer = mc.getBlockRenderer();
        Miniature world = m.world.at(mc.level, BlockPos.containing(f.x, f.y, f.z), light);
        RandomSource random = RandomSource.create();
        for (BlockPos p : list) {
            BlockState s = world.getBlockState(p);
            if (buffers instanceof Recorder r) {
                pose.pushPose();
                pose.translate(p.getX(), p.getY(), p.getZ());
                r.block(s, p, world, pose, false);
                pose.popPose();
                continue;
            }
            if (s.getRenderShape() == RenderShape.MODEL) {
                pose.pushPose();
                pose.translate(p.getX(), p.getY(), p.getZ());
                renderer.renderBatched(s, p, world, pose, buffers.getBuffer(ItemBlockRenderTypes.getRenderType(s, false)), true, random);
                pose.popPose();
            }
            if (!s.getFluidState().isEmpty()) {
                VertexConsumer to = new Moved(buffers.getBuffer(Sheets.translucentCullBlockSheet()), pose.last(), p.getX() - (p.getX() & 15), p.getY() - (p.getY() & 15), p.getZ() - (p.getZ() & 15));
                renderer.renderLiquid(p, world, to, s, s.getFluidState());
            }
        }
        // Par-dessus tous les blocs : les fissures les assombrissent.
        if (f.cracks > 0) for (BlockPos p : list) {
            pose.pushPose();
            pose.translate(p.getX(), p.getY(), p.getZ());
            renderer.renderBreakingTexture(world.getBlockState(p), p, world, pose, Cracks.on(buffers, f.cracks, pose));
            pose.popPose();
        }
    }

    private <E extends BlockEntity> void entity(E e, Figure f, PoseStack pose, MultiBufferSource buffers, int light) {
        BlockEntityRenderer<E> renderer = mc.getBlockEntityRenderDispatcher().getRenderer(e);
        if (renderer == null) return;
        float ticks = f.moment * 20;
        float partial = f.alive ? 0 : ticks - (int) ticks;
        renderer.render(e, partial, pose, buffers, light, FULL);
        if (f.cracks == 0) return;
        VertexConsumer cracks = Cracks.on(buffers, f.cracks, pose);
        renderer.render(e, partial, pose, type -> cracks, light, FULL);
    }

    /** Un nuage de petites images qui regardent la caméra. Les places sont toujours les mêmes pour un même accessoire. */
    private void particles(Figure f, Made m, PoseStack pose, MultiBufferSource buffers, int light) {
        Random random = new Random(f.id * 31L + 7);
        for (int i = 0; i < f.count; i++) {
            Vector3f at = new Vector3f();
            if (f.count > 1) {
                do at.set(random.nextFloat() * 2 - 1, random.nextFloat() * 2 - 1, random.nextFloat() * 2 - 1);
                while (at.lengthSquared() > 1);
                at.mul(f.spread);
            }
            at.y += f.count > 1 ? f.spread : .25f;
            pose.last().pose().transformPosition(at);
            ResourceLocation sprite = m.sprites.get(f.count > 1 ? random.nextInt(m.sprites.size()) : Math.floorMod((int) (f.moment * 20), m.sprites.size()));
            float half = .25f * f.scale * (f.count > 1 ? .6f + random.nextFloat() * .6f : 1);
            PoseStack flat = new PoseStack();
            flat.translate(at.x, at.y, at.z);
            flat.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
            quad(buffers.getBuffer(f.bright ? RenderType.entityTranslucentEmissive(sprite) : RenderType.entityTranslucent(sprite)), flat, -half, -half, half, half, f.tint, light);
        }
    }

    private static void quad(VertexConsumer to, PoseStack pose, float x0, float y0, float x1, float y1, int tint, int light) {
        PoseStack.Pose p = pose.last();
        int color = 0xFF000000 | tint;
        // La normale vers le haut : une image plate garde la même lumière quel que soit son sens.
        to.addVertex(p, x0, y0, 0).setColor(color).setUv(0, 1).setOverlay(FULL).setLight(light).setNormal(0, 1, 0);
        to.addVertex(p, x1, y0, 0).setColor(color).setUv(1, 1).setOverlay(FULL).setLight(light).setNormal(0, 1, 0);
        to.addVertex(p, x1, y1, 0).setColor(color).setUv(1, 0).setOverlay(FULL).setLight(light).setNormal(0, 1, 0);
        to.addVertex(p, x0, y1, 0).setColor(color).setUv(0, 0).setOverlay(FULL).setLight(light).setNormal(0, 1, 0);
    }

    /** La direction d'une image qui suit la caméra. */
    static float toward(Figure f, Vec3 eye) {
        return (float) Ease.wrap(Math.toDegrees(Math.atan2(-(eye.x - f.x), eye.z - f.z)));
    }

    static int light(Figure f, int light) {
        return f.bright ? LightTexture.FULL_BRIGHT : light;
    }
}
