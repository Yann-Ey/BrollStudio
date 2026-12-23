package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.yanney.photostudio.film.Inside;
import io.github.yanney.photostudio.model.Cutout;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.ItemText;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.joml.Vector3f;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Les objets du joueur : une image, à laquelle on donne l'épaisseur des objets du jeu, ou un modèle Blockbench.
 * Pour le jeu ce sont des bâtons : ils se tiennent, se portent et brillent donc comme n'importe quel objet.
 */
final class Trinkets {
    static final String FOLDER = "objets";
    static final String FILES = ".*(\\.png|\\.bbmodel|\\.geo\\.json)";
    private static final String TAG = "photostudio_objet";
    /** Pour voir ses retouches sans rouvrir le studio. */
    private static final long LOOK = 1000;
    /** Une tranche de seizième de bloc, au milieu, comme les objets du jeu. */
    private static final float FRONT = 8.5f / 16, BACK = 7.5f / 16;
    private static final Figure PLAIN = new Figure();

    /** @param w et h la taille de l'image, dont le plus grand côté fait un bloc */
    private record Flat(Props.Picture picture, List<Cutout.Edge> edges, int w, int h) {}

    private static final class Thing {
        long changed, looked;
        Flat flat;
        Statue statue;
    }

    private final Stage stage;
    private final Props props;
    private final Map<String, Thing> things = new HashMap<>();

    Trinkets(Stage stage, Props props) {
        this.stage = stage;
        this.props = props;
    }

    void clear() {
        things.clear();
    }

    /** @param text {@code objets/epee.png}, avec des données entre crochets si on veut */
    ItemStack stack(String text) {
        ItemText item = new ItemText(text);
        String file = item.id().substring(Figure.TRINKETS.length());
        if (thing(file) == null) return ItemStack.EMPTY;
        ItemStack stack = props.item("stick" + text.trim().substring(item.id().length()));
        if (stack.isEmpty()) return stack;
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        tag.putString(TAG, file);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    /** @return {@code null} si le fichier manque ou ne se lit pas */
    private Thing thing(String file) {
        Thing t = things.computeIfAbsent(file, k -> new Thing());
        long now = System.currentTimeMillis();
        if (now - t.looked > LOOK) {
            t.looked = now;
            Path at = Inside.of(stage.studio.folder.resolve(FOLDER), file);
            long changed = 0;
            try {
                if (at != null && Files.isRegularFile(at)) changed = Math.max(1, Files.getLastModifiedTime(at).toMillis());
            } catch (IOException e) {
                // Le fichier vient de disparaître : c'est comme s'il manquait.
            }
            if (changed != t.changed) {
                t.changed = changed;
                t.flat = null;
                t.statue = null;
                if (changed != 0) load(t, file, at);
            }
        }
        return t.flat == null && t.statue == null ? null : t;
    }

    private void load(Thing t, String file, Path at) {
        String key = FOLDER + "/" + file;
        props.forget(key);
        try {
            if (file.toLowerCase(java.util.Locale.ROOT).matches(Statue.FILES)) {
                t.statue = Statue.load(props, stage.studio.folder, FOLDER, file);
                if (t.statue.unpainted()) stage.studio.notice = stage.text("photostudio.model.unpainted");
                return;
            }
            byte[] data = Files.readAllBytes(at);
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(data));
            Props.Picture picture = image == null ? null : props.register(key, () -> new ByteArrayInputStream(data));
            if (picture == null) throw new IOException("Image illisible");
            // Le jeu ne dessine pas ce qui est presque transparent : pas de bord autour non plus.
            t.flat = new Flat(picture, Cutout.edges(image.getWidth(), image.getHeight(), (x, y) -> image.getRGB(x, y) >>> 24 > 25), image.getWidth(), image.getHeight());
        } catch (IOException | RuntimeException e) {
            System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Objet illisible : " + file, e);
            stage.studio.notice = stage.text("photostudio.error.read", file);
        }
    }

    /** @param model le bâton, pour ses façons d'être tenu @return faux si ce n'est pas un de nos objets */
    boolean draw(ItemStack stack, ItemDisplayContext how, boolean left, PoseStack pose, MultiBufferSource buffers, int light, int overlay, BakedModel model) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.contains(TAG)) return false;
        CompoundTag tag = data.copyTag();
        Thing t = tag.contains(TAG, Tag.TAG_STRING) ? thing(tag.getString(TAG)) : null;
        if (t == null) return false;
        boolean shiny = stack.hasFoil();
        MultiBufferSource to = shiny ? type -> ItemRenderer.getFoilBufferDirect(buffers, type, false, true) : buffers;
        pose.pushPose();
        if (t.flat != null) {
            model.getTransforms().getTransform(how).apply(left, pose);
            pose.translate(-.5f, -.5f, -.5f);
            flat(t.flat, pose, to, light, overlay);
        } else {
            hold(t.statue, how, left, pose, model);
            t.statue.draw(PLAIN, pose, to, light, null);
        }
        pose.popPose();
        return true;
    }

    /** Place un modèle : comme réglé dans Blockbench, sinon comme un objet du jeu, à une taille qui convient. */
    private static void hold(Statue s, ItemDisplayContext how, boolean left, PoseStack pose, BakedModel model) {
        float[] own = s.display(how.getSerializedName());
        // Dans Blockbench, une main gauche non réglée fait comme la droite.
        if (own == null && left) own = s.display(how.getSerializedName().replace("left", "right"));
        if (own != null) {
            new ItemTransform(new Vector3f(own[0], own[1], own[2]), new Vector3f(own[3], own[4], own[5]).div(16), new Vector3f(own[6], own[7], own[8])).apply(left, pose);
            pose.translate(0, -.5f, 0);
            return;
        }
        Vector3f size = s.size(), middle = s.middle();
        float fit = 1 / Math.max(.05f, Math.max(size.x, Math.max(size.y, size.z)));
        switch (how) {
            case HEAD -> {
                // Posé sur la tête, à sa vraie taille : le jeu réduit ce qu'on porte là.
                pose.translate(0, .4f, 0);
                pose.scale(1.6f, 1.6f, 1.6f);
                pose.translate(-middle.x, -s.bottom(), -middle.z);
            }
            case THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND, FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND -> {
                // Les objets du jeu sont dessinés en diagonale : la main est vers le coin en bas à gauche.
                model.getTransforms().getTransform(how).apply(left, pose);
                pose.translate(-.4f, -.4f, 0);
                pose.mulPose(Axis.ZP.rotationDegrees(-45));
                pose.translate(-middle.x, -s.bottom(), -middle.z);
            }
            case GUI -> {
                pose.mulPose(Axis.XP.rotationDegrees(20));
                pose.mulPose(Axis.YP.rotationDegrees(150));
                pose.scale(fit * .9f, fit * .9f, fit * .9f);
                pose.translate(-middle.x, -middle.y, -middle.z);
            }
            default -> {
                model.getTransforms().getTransform(how).apply(left, pose);
                pose.scale(fit, fit, fit);
                pose.translate(-middle.x, -middle.y, -middle.z);
            }
        }
    }

    private static void flat(Flat f, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var id = f.picture.id();
        VertexConsumer to = buffers.getBuffer(f.picture.clear() ? RenderType.entityTranslucent(id) : RenderType.entityCutoutNoCull(id));
        PoseStack.Pose p = pose.last();
        float most = Math.max(f.w, f.h), left = .5f - f.w / most / 2, top = .5f + f.h / most / 2, right = 1 - left, bottom = 1 - top;
        corner(to, p, left, bottom, FRONT, 0, 1, 0, 0, 1, light, overlay);
        corner(to, p, right, bottom, FRONT, 1, 1, 0, 0, 1, light, overlay);
        corner(to, p, right, top, FRONT, 1, 0, 0, 0, 1, light, overlay);
        corner(to, p, left, top, FRONT, 0, 0, 0, 0, 1, light, overlay);
        corner(to, p, right, bottom, BACK, 1, 1, 0, 0, -1, light, overlay);
        corner(to, p, left, bottom, BACK, 0, 1, 0, 0, -1, light, overlay);
        corner(to, p, left, top, BACK, 0, 0, 0, 0, -1, light, overlay);
        corner(to, p, right, top, BACK, 1, 0, 0, 0, -1, light, overlay);
        for (Cutout.Edge e : f.edges) {
            float x0 = left + e.x0() / most, x1 = left + e.x1() / most, y0 = top - e.y0() / most, y1 = top - e.y1() / most;
            // Le bord prend la couleur du pixel qu'il longe, pas celle du vide d'à côté.
            float u0 = (e.x0() - e.nx() * .5f) / f.w, u1 = (e.x1() - e.nx() * .5f) / f.w, v0 = (e.y0() - e.ny() * .5f) / f.h, v1 = (e.y1() - e.ny() * .5f) / f.h;
            corner(to, p, x0, y0, FRONT, u0, v0, e.nx(), -e.ny(), 0, light, overlay);
            corner(to, p, x1, y1, FRONT, u1, v1, e.nx(), -e.ny(), 0, light, overlay);
            corner(to, p, x1, y1, BACK, u1, v1, e.nx(), -e.ny(), 0, light, overlay);
            corner(to, p, x0, y0, BACK, u0, v0, e.nx(), -e.ny(), 0, light, overlay);
        }
    }

    private static void corner(VertexConsumer to, PoseStack.Pose p, float x, float y, float z, float u, float v, float nx, float ny, float nz, int light, int overlay) {
        to.addVertex(p, x, y, z).setColor(-1).setUv(u, v).setOverlay(overlay).setLight(light).setNormal(p, nx, ny, nz);
    }
}
