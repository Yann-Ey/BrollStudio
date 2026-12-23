package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.yanney.photostudio.model.Face;
import io.github.yanney.photostudio.model.FacePaint;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Poses;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Dessine l'expression d'un joueur sur sa tête. C'est une petite image posée juste devant : le skin reste entier, et les
 * mods qui lui donnent du relief le reconnaissent toujours.
 */
final class Faces {
    /** En pixels de skin : assez loin de la tête pour ne pas s'y mêler, puis devant la deuxième couche, même en relief. */
    private static final float NEAR = .04f, FRONT = .8f;
    /** Les yeux arrivent au bord quand la caméra est à cet angle, sur le côté puis en hauteur. */
    private static final float ASIDE = 45, ABOVE = 35;
    private static final int KEPT = 256, READS = 4;

    /** Le visage lu sur un skin. */
    private static final class Look {
        private final AbstractTexture from;
        private int[] skin;
        private FacePaint.Traits traits;
        private int reads;
        private long next;

        private Look(AbstractTexture from) {
            this.from = from;
        }
    }

    private record Key(int[] skin, List<Object> face) {}

    private final Minecraft mc = Minecraft.getInstance();
    private final Map<ResourceLocation, Look> looks = new HashMap<>();
    /** Les plus anciens d'abord. */
    private final Map<Key, ResourceLocation> drawn = new LinkedHashMap<>(64, .75f, true);
    private int made;

    /** Juste après l'animation, dans le repère du modèle. */
    void draw(LivingEntity e, Figure f, Limbs limbs, PoseStack pose, MultiBufferSource buffers, int light) {
        if (f.face == null || f.face.neutral() || !(e instanceof AbstractClientPlayer player)) return;
        Limbs.Bone head = limbs.bone(Poses.HEAD);
        if (head == null) return;
        pose.pushPose();
        pose.mulPose(head.at());
        ResourceLocation image = image(player.getSkin().texture(), f.face.watches ? watching(f.face, head, pose) : f.face);
        if (image != null) {
            float x0 = head.min().x / 16, y0 = head.min().y / 16, x1 = head.max().x / 16, y1 = head.max().y / 16, z = (head.min().z - (f.face.front ? FRONT : NEAR)) / 16;
            VertexConsumer to = buffers.getBuffer(RenderType.entityCutoutNoCull(image));
            int over = LivingEntityRenderer.getOverlayCoords(e, Hooks.flash(e, 0));
            corner(to, pose.last(), x1, y0, z, 1, 0, over, light);
            corner(to, pose.last(), x0, y0, z, 0, 0, over, light);
            corner(to, pose.last(), x0, y1, z, 0, 1, over, light);
            corner(to, pose.last(), x1, y1, z, 1, 1, over, light);
        }
        pose.popPose();
    }

    private static void corner(VertexConsumer to, PoseStack.Pose at, float x, float y, float z, float u, float v, int over, int light) {
        to.addVertex(at, x, y, z).setColor(-1).setUv(u, v).setOverlay(over).setLight(light).setNormal(at, 0, 0, -1);
    }

    /** Le même visage, les yeux tournés vers la caméra. */
    private static Face watching(Face f, Limbs.Bone head, PoseStack pose) {
        // La caméra est toujours au point zéro : on cherche où il se trouve par rapport à la tête.
        Vector3f eye = pose.last().pose().invertAffine(new Matrix4f()).transformPosition(new Vector3f()).mul(16);
        eye.sub(head.middle().x, head.middle().y, head.min().z);
        Face turned = f.copy();
        turned.lookX = step(Math.toDegrees(Math.atan2(eye.x, -eye.z)) / ASIDE);
        turned.lookY = step(Math.toDegrees(Math.atan2(eye.y, Math.hypot(eye.x, eye.z))) / ABOVE);
        return turned;
    }

    /** Par pas de la taille d'un point : tourner autour ne demande que quelques images. */
    private static float step(double look) {
        return (float) (Math.round(Math.clamp(look, -1, 1) * 8) / 8.);
    }

    /** Ce qu'on a reconnu sur ce skin. @return {@code null} s'il n'est pas lisible */
    FacePaint.Traits traits(ResourceLocation skin) {
        return look(skin).traits;
    }

    /** L'image de cette expression pour ce skin. @return {@code null} s'il n'est pas lisible */
    ResourceLocation image(ResourceLocation skin, Face f) {
        Look l = look(skin);
        if (l.skin == null) return null;
        Key key = new Key(l.skin, f.values());
        ResourceLocation id = drawn.get(key);
        if (id != null) return id;
        int[] dots = FacePaint.paint(l.skin, f);
        int n = (int) Math.sqrt(dots.length);
        NativeImage image = new NativeImage(n, n, false);
        for (int i = 0; i < dots.length; i++) image.setPixelRGBA(i % n, i / n, dots[i] & 0xFF00FF00 | dots[i] >> 16 & 255 | (dots[i] & 255) << 16);
        id = ResourceLocation.fromNamespaceAndPath("photostudio", "visage/" + made++);
        mc.getTextureManager().register(id, new DynamicTexture(image));
        drawn.put(key, id);
        if (drawn.size() > KEPT) {
            Iterator<ResourceLocation> oldest = drawn.values().iterator();
            mc.getTextureManager().release(oldest.next());
            oldest.remove();
        }
        return id;
    }

    /** Un skin venu d'Internet remplace celui d'attente un peu plus tard : on le relit plusieurs fois. */
    private Look look(ResourceLocation skin) {
        AbstractTexture from = mc.getTextureManager().getTexture(skin);
        Look l = looks.get(skin);
        if (l == null || l.from != from) looks.put(skin, l = new Look(from));
        long now = Util.getMillis();
        if (l.reads >= READS || now < l.next) return l;
        l.next = now + (500L << l.reads++);
        int[] read = read(skin);
        if (read != null && !Arrays.equals(read, l.skin)) {
            l.skin = read;
            l.traits = FacePaint.traits(read, Face.OWN);
        }
        return l;
    }

    private static int[] read(ResourceLocation skin) {
        try (Texels t = Texels.read(skin)) {
            if (t == null || t.width() < 64 || t.height() < 32) return null;
            int s = t.width() / 64;
            int[] face = new int[Face.SIDE * Face.SIDE];
            for (int i = 0; i < face.length; i++) face[i] = t.at((8 + i % Face.SIDE) * s + s / 2, (8 + i / Face.SIDE) * s + s / 2);
            return face;
        }
    }
}
