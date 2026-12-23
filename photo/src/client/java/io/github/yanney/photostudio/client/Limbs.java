package io.github.yanney.photostudio.client;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableEntityModel;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.yanney.photostudio.client.mixin.AgeableListModelInvoker;
import io.github.yanney.photostudio.model.Elbow;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Grip;
import io.github.yanney.photostudio.model.Limb;
import io.github.yanney.photostudio.model.Poses;
import net.minecraft.client.model.AgeableListModel;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.ListModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Les membres d'un modèle, quel qu'il soit : Minecraft, Cobblemon ou un autre mod. */
final class Limbs {
    /** Où est un membre à l'écran. @param parent repère du parent, @param pivot et @param grip par rapport à la caméra */
    record Spot(String key, Matrix3f parent, Vector3f rotation, Vector3f base, Vector3f pivot, Vector3f grip) {}

    /** Un membre au moment du dessin : son repère dans celui du modèle, et son plus gros volume en pixels. */
    record Bone(Matrix4f at, Vector3f min, Vector3f max) {
        Vector3f middle() {
            return new Vector3f(min).add(max).div(2);
        }

        Vector3f size() {
            return new Vector3f(max).sub(min);
        }
    }

    /** Les hanches d'un personnage à deux jambes, en pixels depuis le cou. */
    private static final float HIPS = 12;

    private record Saved(ModelPart part, float x, float y, float z, float xRot, float yRot, float zRot, float xScale, float yScale, float zScale, boolean visible) {
        Saved(ModelPart p) {
            this(p, p.x, p.y, p.z, p.xRot, p.yRot, p.zRot, p.xScale, p.yScale, p.zScale, p.visible);
        }

        void restore() {
            part.setPos(x, y, z);
            part.setRotation(xRot, yRot, zRot);
            part.xScale = xScale;
            part.yScale = yScale;
            part.zScale = zScale;
            part.visible = visible;
        }
    }

    final Map<String, ModelPart> parts = new LinkedHashMap<>();
    private final HumanoidModel<?> human;
    private final List<Saved> saved = new ArrayList<>();
    private final Map<String, Vector3f> bases = new LinkedHashMap<>();
    /** Les angles avant de plier le buste : c'est dans ce repère que se règlent la tête et les bras. */
    private final Map<String, Vector3f> before = new LinkedHashMap<>();
    private Quaternionf bent = new Quaternionf();
    private ModelPart root;
    /** Cobblemon descend son modèle de 24 pixels, juste avant de le dessiner. */
    private final boolean lowered;

    Limbs(EntityModel<?> model) {
        lowered = model instanceof PosableEntityModel<?>;
        human = model instanceof HumanoidModel<?> h ? h : null;
        if (human != null) {
            parts.put(Poses.HEAD, human.head);
            parts.put("body", human.body);
            parts.put(Poses.RIGHT_ARM, human.rightArm);
            parts.put(Poses.LEFT_ARM, human.leftArm);
            parts.put(Poses.RIGHT_LEG, human.rightLeg);
            parts.put(Poses.LEFT_LEG, human.leftLeg);
            return;
        }
        root = root(model);
        if (root != null) collect(root, "");
    }

    private static ModelPart root(EntityModel<?> model) {
        if (model instanceof PosableEntityModel<?> p) return p.posableModel != null && p.posableModel.getRootPart() instanceof ModelPart m ? m : null;
        if (model instanceof HierarchicalModel<?> h) return h.root();
        Iterable<ModelPart> some = model instanceof ListModel<?> l ? l.parts() : model instanceof AgeableListModel<?> a ? ((AgeableListModelInvoker) a).photostudio$body() : List.of();
        var first = some.iterator();
        if (!first.hasNext()) return null;
        ModelPart up = first.next();
        for (ModelPart next = up; next != null; next = ((PartParent) (Object) next).photostudio$parent()) up = next;
        return up;
    }

    private void collect(ModelPart part, String path) {
        part.children.forEach((name, child) -> {
            // Cobblemon met à part les volumes tournés sur eux-mêmes : ce ne sont pas des membres.
            if (name.startsWith("%")) return;
            String key = path.isEmpty() ? name : path + "/" + name;
            // Une branche sans aucun volume (point d'accroche, bout d'os) n'a rien à montrer.
            if (solid(child)) parts.put(key, child);
            collect(child, key);
        });
    }

    private static boolean solid(ModelPart part) {
        if (!part.cubes.isEmpty()) return true;
        for (ModelPart child : part.children.values()) if (solid(child)) return true;
        return false;
    }

    boolean human() {
        return human != null;
    }

    void apply(Figure f) {
        parts.forEach((key, part) -> bases.put(key, new Vector3f(part.xRot, part.yRot, part.zRot)));
        parts.values().forEach(p -> saved.add(new Saved(p)));
        if (human instanceof PlayerModel<?> p) for (ModelPart c : List.of(p.leftSleeve, p.rightSleeve, p.leftPants, p.rightPants, p.jacket)) saved.add(new Saved(c));
        if (human != null) saved.add(new Saved(human.hat));
        parts.forEach((key, part) -> {
            Limb l = f.limbs.get(key);
            if (l != null) add(part, l);
            before.put(key, new Vector3f(part.xRot, part.yRot, part.zRot));
        });
        if (human == null) return;
        Limb upper = f.limbs.get(Poses.UPPER);
        if (upper != null) bend(upper);
        follow(human.hat, human.head);
        if (human instanceof PlayerModel<?> p) {
            follow(p.leftSleeve, p.leftArm);
            follow(p.rightSleeve, p.rightArm);
            follow(p.leftPants, p.leftLeg);
            follow(p.rightPants, p.rightLeg);
            follow(p.jacket, p.body);
            fold(f, Poses.LEFT_ARM, p.leftSleeve);
            fold(f, Poses.RIGHT_ARM, p.rightSleeve);
            fold(f, Poses.LEFT_LEG, p.leftPants);
            fold(f, Poses.RIGHT_LEG, p.rightPants);
        } else {
            for (String part : List.of(Poses.LEFT_ARM, Poses.RIGHT_ARM, Poses.LEFT_LEG, Poses.RIGHT_LEG)) fold(f, part, null);
        }
    }

    /** La manche est dessinée avec le bras : pliée à part, un autre mod pourrait la redessiner toute droite. */
    private void fold(Figure f, String key, ModelPart clothes) {
        Limb l = f.limbs.get(key);
        ModelPart part = parts.get(key);
        if (l == null || l.bend == 0 || part.cubes.isEmpty()) return;
        ((Folding) (Object) part).photostudio$fold(elbow(key, part, l), clothes);
        if (clothes != null) clothes.visible = false;
    }

    private static Elbow elbow(String key, ModelPart part, Limb l) {
        ModelPart.Cube c = part.cubes.getFirst();
        return Elbow.of((c.minX + c.maxX) / 2, (c.minY + c.maxY) / 2, (c.minZ + c.maxZ) / 2, l.bend, l.bendTo, Poses.isLeg(key));
    }

    /** Amène un objet tenu au bout du bras plié. */
    void elbow(String key, PoseStack pose) {
        ModelPart part = parts.get(key);
        Elbow e = part == null ? null : ((Folding) (Object) part).photostudio$elbow();
        if (e != null) pose.mulPose(e.matrix());
    }

    private static void add(ModelPart part, Limb l) {
        part.xRot += (float) Math.toRadians(l.rx);
        part.yRot += (float) Math.toRadians(l.ry);
        part.zRot += (float) Math.toRadians(l.rz);
        part.x += l.px;
        part.y += l.py;
        part.z += l.pz;
        size(part, l);
        if (l.hidden) part.visible = false;
    }

    private static void size(ModelPart part, Limb l) {
        part.xScale *= l.scale * l.sx;
        part.yScale *= l.scale * l.sy;
        part.zScale *= l.scale * l.sz;
    }

    private static void follow(ModelPart clothes, ModelPart part) {
        clothes.copyFrom(part);
        if (!part.visible) clothes.visible = false;
    }

    /** Plie le buste, la tête et les bras ensemble autour des hanches : Minecraft n'a pas ce membre. */
    private void bend(Limb l) {
        Quaternionf turn = new Quaternionf().rotationZYX((float) Math.toRadians(l.rz), (float) Math.toRadians(l.ry), (float) Math.toRadians(l.rx));
        bent = turn;
        for (ModelPart part : upperBody()) {
            Vector3f at = turn.transform(new Vector3f(part.x, part.y - HIPS, part.z).mul(l.scale * l.sx, l.scale * l.sy, l.scale * l.sz));
            part.setPos(at.x + l.px, at.y + HIPS + l.py, at.z + l.pz);
            Vector3f angles = Grip.angles(new Quaternionf(turn).mul(new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot)));
            part.setRotation(angles.x, angles.y, angles.z);
            size(part, l);
            if (l.hidden) part.visible = false;
        }
    }

    private List<ModelPart> upperBody() {
        return List.of(human.body, human.head, human.rightArm, human.leftArm);
    }

    void restore() {
        parts.values().forEach(p -> ((Folding) (Object) p).photostudio$fold(null, null));
        saved.forEach(Saved::restore);
        saved.clear();
    }

    /** La place de chaque membre, relevée pendant le dessin. */
    List<Spot> spots(Figure f, PoseStack pose) {
        List<Spot> found = new ArrayList<>();
        Matrix4f base = new Matrix4f(pose.last().pose());
        if (lowered) base.translate(0, 1.5f, 0);
        if (root != null) {
            Matrix4f in = place(base, root);
            walk(root, "", in, found);
            return found;
        }
        if (human == null) return found;
        parts.forEach((key, part) -> {
            Matrix3f parent = new Matrix3f(base);
            if (upperBody().contains(part)) parent.rotate(bent);
            found.add(spot(key, part, base, parent));
            if (Poses.folds(key) && !part.cubes.isEmpty()) found.add(low(key, part, f.limb(key), place(base, part)));
        });
        // Le buste s'attrape au cou et tourne autour des hanches.
        found.addFirst(new Spot(Poses.UPPER, new Matrix3f(base), Grip.angles(bent), new Vector3f(),
                base.transformPosition(new Vector3f(0, HIPS / 16, 0)), base.transformPosition(new Vector3f(human.body.x, human.body.y, human.body.z).div(16))));
        return found;
    }

    private void walk(ModelPart part, String path, Matrix4f in, List<Spot> found) {
        part.children.forEach((name, child) -> {
            String key = path.isEmpty() ? name : path + "/" + name;
            if (parts.containsKey(key)) found.add(spot(key, child, in, new Matrix3f(in)));
            walk(child, key, place(in, child), found);
        });
    }

    /** @return {@code null} si le membre est caché ou n'existe pas */
    Bone bone(String key) {
        ModelPart part = root;
        Matrix4f in = new Matrix4f();
        if (root == null) {
            part = parts.get(key);
            if (part == null || !part.visible) return null;
            in = place(in, part);
        } else {
            if (lowered) in.translate(0, 1.5f, 0);
            in = place(in, root);
            for (String step : key.split("/")) {
                part = part.children.get(step);
                if (part == null || !part.visible) return null;
                in = place(in, part);
            }
        }
        // Un membre sans volume à lui (« torse » qui range tout le reste) prête celui de son premier enfant.
        while (true) {
            Bone found = box(part, in);
            if (found != null) return found;
            ModelPart next = null;
            for (ModelPart child : part.children.values()) if (next == null && child.visible && solid(child)) next = child;
            if (next == null) return null;
            part = next;
            in = place(in, part);
        }
    }

    private static Bone box(ModelPart part, Matrix4f in) {
        Vector3f min = new Vector3f(), max = new Vector3f();
        float[] best = {-1};
        measure(part, new Matrix4f(), min, max, best);
        // Les volumes tournés sur eux-mêmes sont rangés à part, mais font bien partie de ce membre.
        part.children.forEach((name, child) -> {
            if (name.startsWith("%")) measure(child, place(new Matrix4f(), child), min, max, best);
        });
        return best[0] < 0 ? null : new Bone(in, min, max);
    }

    private static void measure(ModelPart part, Matrix4f in, Vector3f min, Vector3f max, float[] best) {
        for (ModelPart.Cube c : part.cubes) {
            // Une feuille ou une moustache n'a pas d'épaisseur : elle ne passe qu'en dernier.
            float size = (c.maxX - c.minX + .01f) * (c.maxY - c.minY + .01f) * (c.maxZ - c.minZ + .01f);
            if (size <= best[0]) continue;
            best[0] = size;
            min.set(Float.MAX_VALUE);
            max.set(-Float.MAX_VALUE);
            for (int i = 0; i < 8; i++) {
                Vector3f v = in.transformPosition(new Vector3f(i % 2 == 0 ? c.minX : c.maxX, i / 2 % 2 == 0 ? c.minY : c.maxY, i / 4 == 0 ? c.minZ : c.maxZ).div(16)).mul(16);
                min.min(v);
                max.max(v);
            }
        }
    }

    private static Matrix4f place(Matrix4f in, ModelPart p) {
        return new Matrix4f(in).translate(p.x / 16, p.y / 16, p.z / 16).rotateZYX(p.zRot, p.yRot, p.xRot).scale(p.xScale, p.yScale, p.zScale);
    }

    private Spot spot(String key, ModelPart part, Matrix4f in, Matrix3f parent) {
        Matrix4f at = place(in, part);
        Vector3f middle = middle(part, new Matrix4f());
        return new Spot(key, parent, new Vector3f(before.get(key)), bases.getOrDefault(key, new Vector3f()),
                at.getTranslation(new Vector3f()), at.transformPosition(middle));
    }

    /** La main ou le pied, qui tourne autour du coude ou du genou. */
    private static Spot low(String key, ModelPart part, Limb l, Matrix4f at) {
        Elbow e = elbow(key, part, l);
        Vector3f end = e.lower(new Vector3f(e.x(), part.cubes.getFirst().maxY - 1.5f, e.z()));
        return new Spot(key + Poses.LOW, new Matrix3f(at), new Vector3f(), new Vector3f(),
                at.transformPosition(new Vector3f(e.x(), e.y(), e.z()).div(16)), at.transformPosition(end.div(16)));
    }

    /** Le centre du plus gros volume du membre : c'est là qu'on l'attrape. */
    private static Vector3f middle(ModelPart part, Matrix4f at) {
        ModelPart.Cube big = null;
        float size = -1;
        for (ModelPart.Cube c : part.cubes) {
            float s = Math.abs((c.maxX - c.minX) * (c.maxY - c.minY)) + Math.abs((c.maxZ - c.minZ) * (c.maxY - c.minY));
            if (s > size) {
                size = s;
                big = c;
            }
        }
        if (big != null) return at.transformPosition(new Vector3f(big.minX + big.maxX, big.minY + big.maxY, big.minZ + big.maxZ).div(32));
        for (ModelPart child : part.children.values()) {
            if (solid(child)) return middle(child, place(at, child));
        }
        return at.getTranslation(new Vector3f());
    }
}
