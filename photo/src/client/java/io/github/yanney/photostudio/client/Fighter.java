package io.github.yanney.photostudio.client;

import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.client.render.MatrixWrapper;
import com.cobblemon.mod.common.client.render.models.blockbench.LocatorAccess;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableEntityModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.PosableEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.yanney.photostudio.model.Effects;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Poses;
import io.github.yanney.photostudio.model.Strike;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Celui qui lance une attaque, ou celui qui la reçoit : où sont sa gueule, ses mains ou ses yeux à chaque instant. */
final class Fighter {
    private static final String ROOT = "root", FRONT = "target";
    /** Celui qu'on dessine dans le vide en ce moment, pour savoir où sont ses membres. */
    private static Fighter studied;

    private final Stage stage;
    final Figure figure;
    /** Son corps dans le jeu, ou un mannequin invisible quand personne ne lance ou ne reçoit l'attaque. */
    final Entity body;
    private final Vec3 at;
    /** Vers où il tire, en degrés. */
    private final float heading;
    /** Ce qu'il joue pendant l'attaque, ou {@code null} s'il garde sa propre pose. */
    private final Strike strike;
    private final boolean onTarget;
    /** L'échelle des accroches : Cobblemon grandit les effets avec le Pokémon. */
    private float size;
    private final Map<String, MatrixWrapper> places = new TreeMap<>();
    /** Les accroches qui viennent du modèle. Les autres se déduisent de la taille du corps. */
    private final Set<String> owned = new HashSet<>();

    /** @param figure {@code null} pour un mannequin @param strike {@code null} s'il ne joue pas l'attaque */
    Fighter(Stage stage, Figure figure, Vec3 at, float heading, Strike strike, boolean onTarget) {
        this.stage = stage;
        this.at = at;
        this.heading = heading;
        this.strike = strike;
        this.onTarget = onTarget;
        Entity real = figure == null ? null : stage.cast.entity(figure);
        this.figure = real == null ? null : figure;
        body = real != null ? real : new ArmorStand(Minecraft.getInstance().level, at.x, at.y, at.z);
        size = real == null ? 1 : real instanceof LivingEntity e ? e.getScale() : figure.scale;
        look(0, true);
    }

    /** Ce qu'il joue à cet instant de l'attaque. */
    private Cast.Act act(float time) {
        return strike == null ? null : Cast.Act.of(strike, onTarget, time);
    }

    /** Vrai si l'une de ces accroches bouge avec son animation : il faut alors la chercher à chaque instant. */
    boolean moves(List<String> names) {
        return strike != null && strike.moves.stream().anyMatch(m -> m.onTarget() == onTarget) && names.stream().filter(n -> !named(n).isEmpty()).findFirst().map(n -> named(n).stream().anyMatch(owned::contains)).orElse(false);
    }

    /** Met ses accroches à leur place de cet instant. @param model cherche aussi celles du modèle : il faut le dessiner pour les trouver */
    void look(float time, boolean model) {
        if (model && figure != null && body instanceof LivingEntity) study(time);
        AABB box = body.getBoundingBox();
        float high = (float) box.getYsize(), wide = (float) box.getXsize();
        plain(ROOT, 0, 0);
        plain("middle", high / 2, 0);
        plain("top", high, 0);
        plain(Effects.OVER, high + .5f * size, 0);
        plain(FRONT, high / 2, wide * .6f);
        plain("special_attack", high / 2, wide * .6f);
    }

    /** Une accroche que Cobblemon place d'après la taille : à cette hauteur, et avancée d'autant. */
    private void plain(String name, float up, float ahead) {
        if (owned.contains(name)) return;
        float stretch = figure == null ? 1 : Math.max(figure.wide, figure.deep);
        set(name, facing(lean().transformPosition(new Vector3f(0, up, 0))).translate(0, 0, -ahead * stretch / size));
    }

    /** Un repère à cet endroit, tourné vers là où il tire. */
    private Matrix4f facing(Vector3f point) {
        return new Matrix4f().translation(point).rotateY((float) Math.toRadians(180 - heading)).scale(size);
    }

    private void set(String name, Matrix4f matrix) {
        places.computeIfAbsent(name, k -> new MatrixWrapper()).updateMatrix(matrix).updatePosition(at);
    }

    /** Le corps penché et étiré par le studio, autour de ses pieds. */
    private Matrix4f lean() {
        Matrix4f m = new Matrix4f();
        if (figure == null) return m;
        float yaw = (float) Math.toRadians(figure.yaw);
        return m.rotateY(-yaw).rotateZ((float) Math.toRadians(figure.leanSide)).rotateX((float) Math.toRadians(figure.leanForward)).scale(figure.wide, figure.tall, figure.deep).rotateY(yaw);
    }

    /** Le dessine dans le vide, dans la pose de cet instant, et relève ses accroches au passage. */
    private void study(float time) {
        // Le modèle d'un Pokémon n'est choisi qu'à son premier dessin : il ne connaît pas ses animations avant.
        if (body instanceof PokemonEntity p && p.getDelegate() instanceof PokemonClientDelegate state && state.getCurrentModel() == null) ghost();
        stage.cast.play(figure, act(time));
        studied = this;
        try {
            ghost();
        } finally {
            studied = null;
        }
    }

    private void ghost() {
        boolean before = stage.aside;
        stage.aside = true;
        try {
            Minecraft.getInstance().getEntityRenderDispatcher().render(body, 0, 0, 0, figure.yaw, 1, new PoseStack(), Nowhere.BRUSHES, LightTexture.FULL_BRIGHT);
        } finally {
            stage.aside = before;
        }
    }

    /** Appelé pendant le dessin d'une créature, une fois ses membres en place. */
    static void posed(LivingEntity e, EntityModel<?> model, Limbs limbs, PoseStack pose) {
        if (studied != null && studied.body == e) studied.measure(e, model, limbs, pose);
    }

    private void measure(LivingEntity e, EntityModel<?> model, Limbs limbs, PoseStack pose) {
        owned.clear();
        if (model instanceof PosableEntityModel<?> p && p.posableModel != null && e instanceof PosableEntity own && own.getDelegate() instanceof PosableState state) {
            // Cobblemon les a déjà cherchées, mais avant que le studio bouge les membres.
            p.posableModel.updateLocators(e, state);
            collect(p.posableModel.getLocatorAccess());
            Matrix4f out = lean().scale(e.getScale());
            state.getLocatorStates().forEach((name, place) -> {
                if (owned.contains(name)) set(name, new Matrix4f(out).mul(place.getMatrix()));
            });
            MatrixWrapper root = state.getLocatorStates().get(ROOT);
            size = e.getScale() * (root == null ? 1 : root.getMatrix().getScale(new Vector3f()).x);
            return;
        }
        size = e.getScale();
        Matrix4f base = pose.last().pose();
        String head = limbs.human() ? Poses.HEAD : limbs.parts.keySet().stream().filter(k -> k.endsWith("head")).findFirst().orElse(null);
        Limbs.Bone face = head == null ? null : limbs.bone(head);
        Vector3f front = null;
        if (face != null) {
            Matrix4f in = new Matrix4f(base).mul(face.at());
            Vector3f middle = face.middle().div(16);
            front = in.transformPosition(new Vector3f(middle.x, middle.y, face.min().z / 16));
            for (String name : List.of("mouth", "face", "eye", "jaw_lower")) point(name, front);
            point("hat", in.transformPosition(new Vector3f(middle.x, face.min().y / 16, middle.z)));
        }
        Vector3f right = front, left = front;
        for (Limbs.Spot s : limbs.spots(figure, pose)) {
            if (s.key().equals(Poses.RIGHT_ARM + Poses.LOW)) right = s.grip();
            if (s.key().equals(Poses.LEFT_ARM + Poses.LOW)) left = s.grip();
        }
        // Un joueur lance avec la main, une créature sans bras avec la tête.
        if (right != null) for (String name : List.of("hand", "hand_primary", "physical", "special")) point(name, right);
        if (left != null) point("hand_secondary", left);
    }

    private void point(String name, Vector3f where) {
        owned.add(name);
        set(name, facing(where));
    }

    private void collect(LocatorAccess in) {
        owned.addAll(in.getLocators().keySet());
        // La direction de tir passe avant celle du corps.
        owned.remove(ROOT);
        in.getChildren().forEach(this::collect);
    }

    MatrixWrapper root() {
        return places.get(ROOT);
    }

    /** Un Pokémon à deux têtes a « mouth » et « mouth2 » : toutes deux répondent au même nom. */
    private List<String> named(String name) {
        return places.keySet().stream().filter(k -> k.startsWith(name) && k.substring(name.length()).chars().allMatch(Character::isDigit)).toList();
    }

    /** Les accroches du premier de ces noms qu'il possède, ou devant lui. Elles suivent ses mouvements. */
    List<MatrixWrapper> first(List<String> names) {
        for (String name : names) {
            List<String> found = named(name);
            if (!found.isEmpty()) return found.stream().map(places::get).toList();
        }
        return List.of(places.get(FRONT));
    }
}
