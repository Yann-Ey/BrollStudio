package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.yanney.photostudio.model.Bench;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Se fait passer pour la carte graphique : au lieu d'être dessinées, les faces sont notées avec leur image. */
final class Recorder implements MultiBufferSource {
    /**
     * @param glow  brille dans le noir, comme les yeux d'un Enderman
     * @param sheer laisse voir au travers, comme l'eau. À ranger à part : Lightflow ne pose aucune ombre
     *              sur ce dont l'image contient un seul pixel à moitié transparent.
     */
    record Paint(ResourceLocation texture, boolean glow, boolean sheer) {}

    /** @param tint couleur ajoutée par le jeu, en ARGB */
    record Face(Bench.Corner[] corners, int tint) {}

    /** @param name le bloc, ou vide pour un personnage */
    record Layer(String name, Paint paint) {}

    /** Un bloc qui éclaire, à cette place comptée depuis le centre. */
    record Light(BlockState state, Vector3f at) {}

    final Map<Layer, List<Face>> layers = new LinkedHashMap<>();
    final List<Light> lights = new ArrayList<>();
    private final Map<RenderType, VertexConsumer> open = new HashMap<>();
    private String name = "";

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        return open.computeIfAbsent(type, t -> {
            Paint paint = paint(t);
            int corners = t.mode() == VertexFormat.Mode.QUADS ? 4 : t.mode() == VertexFormat.Mode.TRIANGLES ? 3 : 0;
            return paint == null || corners == 0 ? new Pen(null, 4) : new Pen(paint, corners);
        });
    }

    /** @return {@code null} pour ce qui n'a pas d'image ou n'est qu'un effet : reflet d'enchantement, ombre, contour */
    private static Paint paint(RenderType type) {
        String kind = type.toString();
        kind = kind.substring(0, Math.max(0, kind.indexOf(':') < 0 ? Math.min(80, kind.length()) : kind.indexOf(':')));
        if (kind.contains("glint") || kind.contains("shadow") || kind.contains("outline") || kind.contains("crumbling") || kind.contains("water_mask")) return null;
        if (!(type instanceof RenderType.CompositeRenderType made)) return null;
        ResourceLocation texture = made.state.textureState.cutoutTexture().orElse(null);
        // Cobblemon donne le même nom à toutes ses couches : seul le programme de dessin dit laquelle brille.
        return texture == null ? null : new Paint(texture, made.state.shaderState == RenderStateShard.RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER || kind.contains("eyes") || kind.contains("emissive") || kind.contains("beacon_beam") || kind.contains("swirl"), true);
    }

    private void add(Paint paint, Bench.Corner[] corners, int tint) {
        if (tint >>> 24 > 0) layers.computeIfAbsent(new Layer(name, paint), k -> new ArrayList<>()).add(new Face(corners, tint));
    }

    /** Un bloc avec ses couleurs, mais sans les ombres que le jeu peint dessus : c'est Blockbench qui éclairera. */
    void block(BlockState s, BlockPos p, BlockAndTintGetter world, PoseStack pose, boolean named) {
        var mc = Minecraft.getInstance();
        if (named) name = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
        var last = pose.last();
        if (s.getLightEmission() > 0) lights.add(new Light(s, last.pose().transformPosition(new Vector3f(.5f, .5f, .5f))));
        if (s.getRenderShape() == RenderShape.MODEL) {
            var model = mc.getBlockRenderer().getBlockModel(s);
            var random = RandomSource.create();
            Vec3 off = s.getOffset(world, p);
            Direction[] sides = Direction.values();
            for (int i = 0; i <= sides.length; i++) {
                Direction side = i < sides.length ? sides[i] : null;
                if (side != null && !Block.shouldRenderFace(s, world, p, side, p.relative(side))) continue;
                random.setSeed(s.getSeed(p));
                for (BakedQuad q : model.getQuads(s, side, random)) {
                    int tint = q.isTinted() ? mc.getBlockColors().getColor(s, world, p, q.getTintIndex()) | 0xFF000000 : -1;
                    quad(q, last, off, tint, ItemBlockRenderTypes.getChunkRenderType(s) == RenderType.translucent());
                }
            }
        }
        if (!s.getFluidState().isEmpty()) {
            mc.getBlockRenderer().renderLiquid(p, world, new Moved(new Pen(new Paint(TextureAtlas.LOCATION_BLOCKS, false, ItemBlockRenderTypes.getRenderLayer(s.getFluidState()) == RenderType.translucent()), 4), last, p.getX() - (p.getX() & 15) - p.getX(), p.getY() - (p.getY() & 15) - p.getY(), p.getZ() - (p.getZ() & 15) - p.getZ()), s, s.getFluidState());
        }
        name = "";
    }

    private void quad(BakedQuad q, PoseStack.Pose pose, Vec3 off, int tint, boolean sheer) {
        int[] data = q.getVertices();
        int size = data.length / 4;
        Bench.Corner[] c = new Bench.Corner[4];
        for (int i = 0; i < 4; i++) {
            int at = i * size;
            Vector3f v = pose.pose().transformPosition(new Vector3f(Float.intBitsToFloat(data[at]) + (float) off.x, Float.intBitsToFloat(data[at + 1]) + (float) off.y, Float.intBitsToFloat(data[at + 2]) + (float) off.z));
            c[i] = new Bench.Corner(v.x, v.y, v.z, Float.intBitsToFloat(data[at + 4]), Float.intBitsToFloat(data[at + 5]));
        }
        add(new Paint(TextureAtlas.LOCATION_BLOCKS, false, sheer), c, tint);
    }

    /** Note des coins jusqu'à avoir une face. */
    private final class Pen implements VertexConsumer {
        private final Paint paint;
        private final Bench.Corner[] corners;
        private int count;
        private float x, y, z, u, v, nx, ny, nz;
        private int tint = -1;
        private boolean started;

        Pen(Paint paint, int corners) {
            this.paint = paint;
            this.corners = new Bench.Corner[corners];
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            this.x = x;
            this.y = y;
            this.z = z;
            started = true;
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            tint = a << 24 | r << 16 | g << 8 | b;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            this.u = u;
            this.v = v;
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            // Le texte n'a pas de direction : sa lumière est la dernière chose donnée.
            if (textual()) close();
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            nx = x;
            ny = y;
            nz = z;
            close();
            return this;
        }

        private boolean textual() {
            return paint != null && paint.texture.getPath().startsWith("default/") || paint != null && paint.texture.getPath().contains("font");
        }

        private void close() {
            if (!started || paint == null) return;
            started = false;
            corners[count++] = new Bench.Corner(x, y, z, u, v);
            if (count < corners.length) return;
            count = 0;
            Bench.Corner[] c = corners.clone();
            float[] n = Bench.normal(c);
            if (n[0] * nx + n[1] * ny + n[2] * nz < 0) java.util.Collections.reverse(java.util.Arrays.asList(c));
            nx = ny = nz = 0;
            add(paint, c, tint);
        }
    }
}
