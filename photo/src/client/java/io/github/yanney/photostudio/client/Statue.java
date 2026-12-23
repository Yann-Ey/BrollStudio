package io.github.yanney.photostudio.client;

import com.google.gson.JsonParseException;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.yanney.photostudio.film.Inside;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Limb;
import io.github.yanney.photostudio.model.Sculpt;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Dessine un modèle Blockbench, dont chaque os se règle comme un membre. */
final class Statue {
    static final String FOLDER = "modeles";
    static final String FILES = ".*(\\.bbmodel|\\.geo\\.json)";
    /** Ce que le jeu utilise quand une face n'a pas d'image. */
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    private final Sculpt sculpt;
    private final List<Props.Picture> pictures = new ArrayList<>();

    private Statue(Sculpt sculpt) {
        this.sculpt = sculpt;
    }

    /** @param studio le dossier du studio @param folder celui du modèle, dedans */
    static Statue load(Props props, Path studio, String folder, String name) throws IOException {
        Path root = studio.resolve(folder), file = Inside.of(root, name);
        if (file == null || !Files.isRegularFile(file)) throw new IOException("Fichier absent : " + name);
        Statue s;
        try {
            s = new Statue(Sculpt.read(Files.readString(file)));
        } catch (JsonParseException e) {
            throw new IOException("Modèle illisible : " + name, e);
        }
        String base = name.replaceFirst("(?i)(\\.bbmodel|\\.geo\\.json)$", "");
        for (int i = 0; i < s.sculpt.images.size(); i++) {
            Sculpt.Image image = s.sculpt.images.get(i);
            if (image.png() != null) {
                s.pictures.add(props.register(folder + "/" + name + "#" + i, () -> new ByteArrayInputStream(image.png())));
                continue;
            }
            // Un modèle Bedrock a son image à côté de lui, avec le même nom.
            Props.Picture beside = null;
            for (String wanted : new String[]{image.name(), base + ".png"}) {
                Path near = beside == null && wanted.toLowerCase(java.util.Locale.ROOT).endsWith(".png") ? Inside.of(root, wanted) : null;
                if (near != null && Files.isRegularFile(near)) beside = props.picture(folder, wanted);
            }
            s.pictures.add(beside);
        }
        return s;
    }

    /** Vrai si une image manque : le modèle est alors blanc par endroits. */
    boolean unpainted() {
        return pictures.isEmpty() || pictures.contains(null);
    }

    double width() {
        return Math.max(Math.max(Math.abs(sculpt.min.x), Math.abs(sculpt.max.x)), Math.max(Math.abs(sculpt.min.z), Math.abs(sculpt.max.z))) / 8;
    }

    double height() {
        return Math.max(.2, sculpt.max.y / 16);
    }

    /** La taille et le milieu, en blocs. */
    Vector3f size() {
        return new Vector3f(sculpt.max).sub(sculpt.min).div(16);
    }

    Vector3f middle() {
        return new Vector3f(sculpt.max).add(sculpt.min).div(32);
    }

    float bottom() {
        return sculpt.min.y / 16;
    }

    /** Comment tenir le modèle, d'après Blockbench. @return {@code null} si ce n'est pas réglé */
    float[] display(String how) {
        return sculpt.display.get(how);
    }

    /** @param spots reçoit la place des os, ou {@code null} */
    void draw(Figure f, PoseStack pose, MultiBufferSource buffers, int light, List<Limbs.Spot> spots) {
        // Une image après l'autre : le jeu ne garde qu'un seul tampon ouvert par type de dessin.
        for (int i = -1; i < pictures.size(); i++) {
            Props.Picture p = i < 0 ? null : pictures.get(i);
            ResourceLocation id = p == null ? WHITE : p.id();
            int texture = i;
            Supplier<VertexConsumer> to = () -> buffers.getBuffer(p != null && p.clear() ? RenderType.entityTranslucent(id) : RenderType.entityCutoutNoCull(id));
            for (Sculpt.Bone b : sculpt.roots) bone(b, f, pose, to, texture, light);
        }
        if (spots != null) for (Sculpt.Bone b : sculpt.roots) find(b, f, pose, spots);
    }

    private static Vector3f angles(Sculpt.Bone b, Limb l) {
        return new Vector3f(b.rotation).add((float) Math.toRadians(l.rx), (float) Math.toRadians(l.ry), (float) Math.toRadians(l.rz));
    }

    private static void enter(Sculpt.Bone b, Limb l, PoseStack pose) {
        Vector3f r = angles(b, l);
        pose.pushPose();
        pose.translate((b.pivot.x + l.px) / 16, (b.pivot.y + l.py) / 16, (b.pivot.z + l.pz) / 16);
        pose.mulPose(new org.joml.Quaternionf().rotationZYX(r.z, r.y, r.x));
        pose.scale(l.scale, l.scale, l.scale);
        pose.translate(-b.pivot.x / 16, -b.pivot.y / 16, -b.pivot.z / 16);
    }

    private void bone(Sculpt.Bone b, Figure f, PoseStack pose, Supplier<VertexConsumer> buffer, int texture, int light) {
        Limb l = f.limb(b.key);
        if (l.hidden) return;
        enter(b, l, pose);
        int color = 0xFF000000 | f.tint;
        VertexConsumer to = null;
        for (Sculpt.Face face : b.faces) {
            if ((face.texture() < 0 || face.texture() >= pictures.size() ? -1 : face.texture()) != texture) continue;
            if (to == null) to = buffer.get();
            for (Sculpt.Corner c : face.corners()) {
                to.addVertex(pose.last(), c.x() / 16, c.y() / 16, c.z() / 16).setColor(color).setUv(c.u(), c.v()).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(pose.last(), face.normal().x, face.normal().y, face.normal().z);
            }
        }
        for (Sculpt.Bone child : b.children) bone(child, f, pose, buffer, texture, light);
        pose.popPose();
    }

    private static void find(Sculpt.Bone b, Figure f, PoseStack pose, List<Limbs.Spot> spots) {
        Limb l = f.limb(b.key);
        Matrix4f in = new Matrix4f(pose.last().pose());
        enter(b, l, pose);
        if (!b.key.isEmpty() && b.solid()) {
            Vector3f pivot = in.transformPosition(new Vector3f(b.pivot).add(l.px, l.py, l.pz).div(16));
            spots.add(new Limbs.Spot(b.key, new Matrix3f(in), angles(b, l), new Vector3f(b.rotation), pivot, pose.last().pose().transformPosition(new Vector3f(b.grip).div(16))));
        }
        for (Sculpt.Bone child : b.children) find(child, f, pose, spots);
        pose.popPose();
    }
}
