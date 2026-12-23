package io.github.yanney.photostudio.client;

import com.cobblemon.mod.common.api.snowstorm.ParticleMaterial;
import com.cobblemon.mod.common.client.render.SnowstormParticle;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL14C;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/** Relève les particules d'une attaque comme le jeu les dessinerait, puis les dessine de la plus loin à la plus proche. */
final class Sparks implements VertexConsumer {
    /** Le jeu ne dessine pas une particule hors de l'écran, mais il juge avec sa propre caméra. */
    private static final AABB EVERYWHERE = new AABB(-1e6, -1e6, -1e6, 1e6, 1e6, 1e6);

    /** Les quatre coins d'une particule, comptés depuis l'œil. */
    static final class Quad {
        private final ParticleRenderType sheet;
        /** Vrai pour une lueur : elle s'ajoute à ce qu'elle a derrière elle. */
        private final boolean glows;
        private final float[] at = new float[12], uv = new float[8];
        private final int[] color = new int[4], light = new int[4];
        private int corners;
        private float far;

        private Quad(ParticleRenderType sheet, boolean glows) {
            this.sheet = sheet;
            this.glows = glows;
        }

        private Vector3f middle() {
            return new Vector3f(at[0] + at[3] + at[6] + at[9], at[1] + at[4] + at[7] + at[10], at[2] + at[5] + at[8] + at[11]).div(4);
        }

        /** Sa largeur moyenne, d'autant moins comptée qu'elle est transparente. */
        private double weight() {
            double wide = new Vector3f(at[0], at[1], at[2]).distance(at[6], at[7], at[8]);
            return wide * (color[0] >>> 24) / 255;
        }

        /** Grandit autour d'un point. */
        private void grow(Vector3f around, float by) {
            for (int i = 0; i < 12; i++) {
                float c = around.get(i % 3);
                at[i] = c + (at[i] - c) * by;
            }
        }

        private void put(BufferBuilder out) {
            for (int i = 0; i < 4; i++) out.addVertex(at[i * 3], at[i * 3 + 1], at[i * 3 + 2]).setUv(uv[i * 2], uv[i * 2 + 1]).setColor(color[i]).setLight(light[i]);
        }
    }

    /** L'œil du studio, au format du jeu : celui de l'écran, ou celui d'une image à part. */
    static final class Eye extends Camera {
        private final Vec3 place;
        private final Quaternionf turn;
        private final float yaw, pitch;

        Eye(View view) {
            place = view.eye;
            turn = view.view.getNormalizedRotation(new Quaternionf()).conjugate();
            Vector3f ahead = turn.transform(new Vector3f(0, 0, -1));
            yaw = (float) Math.toDegrees(Math.atan2(-ahead.x, ahead.z));
            pitch = (float) Math.toDegrees(-Math.asin(Math.clamp(ahead.y, -1, 1)));
        }

        @Override
        public Vec3 getPosition() {
            return place;
        }

        @Override
        public Quaternionf rotation() {
            return turn;
        }

        @Override
        public float getYRot() {
            return yaw;
        }

        @Override
        public float getXRot() {
            return pitch;
        }

        boolean same(Eye other) {
            return other != null && place.equals(other.place) && turn.equals(other.turn);
        }
    }

    private final List<Quad> all = new ArrayList<>();
    private ParticleRenderType sheet;
    private boolean glows;
    private Quad now;

    /** Les particules d'une attaque à cet instant. @param partial où l'on est entre deux pas, de 0 à 1 */
    static List<Quad> of(Blast blast, Eye eye, float partial) {
        Sparks s = new Sparks();
        Random before = Attacks.dice;
        try {
            for (int i = 0; i < blast.living.size(); i++) {
                Particle p = blast.living.get(i);
                s.sheet = p.getRenderType();
                if (s.sheet == ParticleRenderType.NO_RENDER || s.sheet == ParticleRenderType.CUSTOM) continue;
                SnowstormParticle own = p instanceof SnowstormParticle q ? q : null;
                // Quelques particules de Cobblemon n'ont pas d'image : elles feraient un damier violet et noir.
                if (own != null && own.getSprite().contents().name().equals(MissingTextureAtlasSprite.getLocation())) continue;
                s.glows = own != null && own.getStorm().getEffect().getParticle().getMaterial() == ParticleMaterial.ADD;
                // Cobblemon tire de nouveaux hasards à chaque dessin : sans ce numéro, une attaque arrêtée tremblerait.
                Attacks.dice = new Random(blast.seed * 31 + blast.tick * 8191L + i);
                AABB box = p.getBoundingBox();
                p.setBoundingBox(EVERYWHERE);
                try {
                    Blast.safely(p, () -> p.render(s, eye, partial));
                } finally {
                    p.setBoundingBox(box);
                }
                s.now = null;
            }
        } finally {
            Attacks.dice = before;
            // Cobblemon 1.7.3 change le mélange des couleurs pendant ce relevé, et ne le remet pas.
            RenderSystem.defaultBlendFunc();
        }
        s.all.removeIf(q -> q.corners < 4);
        return s.all;
    }

    /** Combien cette attaque remplit l'image. */
    static double weight(List<Quad> quads) {
        return quads.stream().mapToDouble(Quad::weight).sum();
    }

    /** Les grandit chacune sur place, ou toutes ensemble autour d'un point. @param around compté depuis l'œil, ou {@code null} */
    static void grow(List<Quad> quads, Vector3f around, float by) {
        if (by != 1) for (Quad q : quads) q.grow(around == null ? q.middle() : around, by);
    }

    static void dye(List<Quad> quads, int tint, float opacity) {
        if (tint == 0xFFFFFF && opacity >= 1) return;
        for (Quad q : quads) for (int i = 0; i < 4; i++) {
            int c = q.color[i];
            q.color[i] = Math.round((c >>> 24) * opacity) << 24 | (c >> 16 & 255) * (tint >> 16 & 255) / 255 << 16 | (c >> 8 & 255) * (tint >> 8 & 255) / 255 << 8 | (c & 255) * (tint & 255) / 255;
        }
    }

    /** La boîte qui les contient toutes, comptée depuis l'œil, ou {@code null}. */
    static AABB bounds(List<Quad> quads) {
        AABB all = null;
        for (Quad q : quads) for (int i = 0; i < 12; i += 3) {
            AABB one = new AABB(q.at[i], q.at[i + 1], q.at[i + 2], q.at[i], q.at[i + 1], q.at[i + 2]);
            all = all == null ? one : all.minmax(one);
        }
        return all;
    }

    /** @param alone sur du vide : l'image doit garder à quel point chaque endroit est transparent */
    static void draw(List<Quad> quads, boolean alone) {
        for (Quad q : quads) q.far = q.middle().lengthSquared();
        List<Quad> sorted = new ArrayList<>(quads);
        sorted.sort(Comparator.comparingDouble((Quad q) -> q.far).reversed());
        ParticleRenderType sheet = null;
        boolean glows = false;
        BufferBuilder out = null;
        for (Quad q : sorted) {
            if (q.sheet != sheet || q.glows != glows) {
                finish(out);
                sheet = q.sheet;
                glows = q.glows;
                // Par la planche de Cobblemon elle-même : les couleurs et les shaders sont alors ceux du jeu.
                RenderSystem.setShader(GameRenderer::getParticleShader);
                out = sheet.begin(Tesselator.getInstance(), Minecraft.getInstance().getTextureManager());
                if (glows) RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
                if (alone) separate();
            }
            if (out != null) q.put(out);
        }
        finish(out);
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
    }

    private static void finish(BufferBuilder out) {
        MeshData mesh = out == null ? null : out.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
    }

    /** Le jeu dessine sur un décor plein, sans s'occuper de la transparence de l'image. */
    private static void separate() {
        int from = GL11C.glGetInteger(GL14C.GL_BLEND_SRC_RGB), to = GL11C.glGetInteger(GL14C.GL_BLEND_DST_RGB);
        boolean light = to == GL11C.GL_ONE;
        RenderSystem.blendFuncSeparate(from, to, light ? GL11C.GL_ZERO : GL11C.GL_ONE, light ? GL11C.GL_ONE : GL11C.GL_ONE_MINUS_SRC_ALPHA);
    }

    // Le pinceau que le jeu croit utiliser

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        if (now == null || now.corners == 4) {
            now = new Quad(sheet, glows);
            all.add(now);
        }
        int i = now.corners++ * 3;
        now.at[i] = x;
        now.at[i + 1] = y;
        now.at[i + 2] = z;
        return this;
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        now.color[now.corners - 1] = (alpha & 255) << 24 | (red & 255) << 16 | (green & 255) << 8 | blue & 255;
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        now.uv[now.corners * 2 - 2] = u;
        now.uv[now.corners * 2 - 1] = v;
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        now.light[now.corners - 1] = u & 0xFFFF | v << 16;
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        return this;
    }
}
