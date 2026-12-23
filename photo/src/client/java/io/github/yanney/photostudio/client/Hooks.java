package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.yanney.photostudio.Reels;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Limb;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.model.Poses;
import io.github.yanney.photostudio.client.mixin.NameTagInvoker;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.model.ElytraModel;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.nio.file.Path;

/** Ce que les mixins ont le droit de demander au studio. */
public final class Hooks {
    private static Limbs posed;
    /** Le replay en train de s'ouvrir, et le dernier qui s'est ouvert. */
    private static Path opening, film;

    private Hooks() {}

    private static Stage stage() {
        return PhotoStudioClient.stage;
    }

    private static Figure figure(Entity e) {
        // Les personnages du studio ont tous un numéro négatif : le test ne coûte rien aux autres.
        return e.getId() < 0 && stage() != null ? stage().cast.figure(e) : null;
    }

    /** Flashback commence à ouvrir cette partie filmée, ou {@code null} quand c'est fait. */
    public static void replayOpening(Path replay) {
        opening = replay;
        if (replay != null) film = replay;
    }

    static Path film() {
        return film;
    }

    /** Entre deux mondes. */
    public static void worldOpening() {
        if (opening != null) Order.restore(opening);
        opening = null;
    }

    /** Vrai si un écran du studio est ouvert : il a besoin de la souris. */
    public static boolean pointing() {
        return Minecraft.getInstance().screen instanceof BoardScreen;
    }

    /** Vrai si cet écran ne doit pas s'ouvrir : il remplacerait celui du studio par lui-même, hors du jeu, ou par le menu d'un autre mod que le replay rejoue. */
    public static boolean stays(Screen next) {
        Minecraft mc = Minecraft.getInstance();
        // Tout au début, le jeu ouvre un écran avant d'exister pour les autres.
        if (mc == null) return false;
        if (mc.screen instanceof BoardScreen && (next == mc.screen || !mc.isSameThread())) return true;
        return next != null && stage() != null && stage().filmed() && !(next instanceof BoardScreen) && !Trip.loading(next) && Reels.intrudes(next.getClass().getName());
    }

    /** Au tout début de chaque image. */
    public static void frame() {
        if (stage() != null && stage().open()) stage().frame();
    }

    /** Juste avant que le monde soit dessiné pour l'écran. */
    public static void before(DeltaTracker delta) {
        if (stage() != null && stage().open()) stage().before(delta);
    }

    public static PhotoScene.Shot camera() {
        return stage() != null && stage().open() ? stage().eyes() : null;
    }

    public static double fov() {
        return stage() != null && stage().open() ? stage().fov() : 0;
    }

    public static void view(Camera camera, Matrix4f view, Matrix4f projection) {
        if (stage() != null && stage().open()) stage().view.set(camera, view, projection);
    }

    public static void worldDrawn() {
        if (stage() != null && stage().open()) stage().worldDrawn();
    }

    public static boolean fogless() {
        return stage() != null && stage().fogless();
    }

    /** La scène ouverte, ou {@code null} : le ciel est alors celui du jeu. */
    public static PhotoScene scene() {
        return stage() != null && stage().open() ? stage().studio.scene : null;
    }

    public static float sunTurn() {
        return scene() == null ? 0 : stage().skyTurn(stage().sunHeading());
    }

    /**
     * Sans shader, le jeu éclaire les personnages depuis deux directions fixes, l'une en face de l'autre :
     * on les tourne avec le ciel. À appeler juste après que le jeu les a choisies.
     */
    public static void lamps() {
        if (scene() == null) return;
        Vector3f one = new Vector3f(.2f, 1, -.7f).normalize(), other = new Vector3f(-.2f, 1, .7f).normalize();
        float turn = (float) Math.toRadians(stage().skyTurn((float) Math.toDegrees(Math.atan2(-one.x, one.z))));
        if (turn != 0) RenderSystem.setShaderLights(one.rotateY(turn), other.rotateY(turn));
    }

    /** @return vrai si l'objet vient du joueur : il est alors déjà dessiné */
    public static boolean trinket(ItemStack stack, ItemDisplayContext how, boolean left, PoseStack pose, MultiBufferSource buffers, int light, int overlay, BakedModel model) {
        return stage() != null && stage().open() && stage().props.trinkets.draw(stack, how, left, pose, buffers, light, overlay, model);
    }

    // Objets lâchés : ces réglages servent surtout quand le studio est fermé.

    public static boolean itemsStill() {
        return stage() != null && stage().studio.settings.itemsStill;
    }

    public static boolean itemsFixed() {
        return stage() != null && stage().studio.settings.itemsFixed;
    }

    /** Appelé aussi par le serveur du monde, dans son propre fil. */
    public static boolean itemsKept() {
        return stage() != null && stage().studio.settings.itemsKept && Rules.mine();
    }

    public static boolean itemsFloat() {
        return stage() != null && stage().studio.settings.itemsFloat && Rules.mine();
    }

    public static boolean frozen(Entity e) {
        Figure f = figure(e);
        return f != null && (!f.alive || f.isBall() || stage().attacks.act(f) != null);
    }

    /** @return {@code null} pour laisser le jeu décider */
    public static Boolean shown(Entity e) {
        return stage() == null || !stage().open() ? null : stage().shown(e, figure(e));
    }

    public static float partial(Entity e, float partial) {
        Figure f = figure(e);
        if (f == null) return partial;
        Cast.Act act = stage().attacks.act(f);
        if (act == null && f.alive && !f.isBall()) return partial;
        float ticks = (act != null ? act.now() : f.isBall() ? Balls.now(stage(), f) : f.moment) * 20;
        return ticks - (int) ticks;
    }

    public static boolean bright(Entity e) {
        Figure f = figure(e);
        return f != null && f.bright;
    }

    /** Vrai pour nos personnages : leur nom est dessiné par le studio, pour qu'on puisse en choisir le texte. */
    public static boolean ours(Entity e) {
        return figure(e) != null;
    }

    /** Le nom au-dessus de la tête, une fois le personnage dessiné : il ne s'étire pas avec lui. */
    public static void tag(Entity e, PoseStack pose, MultiBufferSource buffers) {
        Figure f = figure(e);
        if (f == null || !f.named || f.isProp()) return;
        String text = f.tag.isBlank() ? stage().studio.name(f) : f.tag;
        Vec3 at = e.getAttachments().getNullable(EntityAttachment.NAME_TAG, 0, e.getYRot());
        if (at == null) return;
        pose.pushPose();
        pose.translate(0, e.getBbHeight() * f.tall - at.y, 0);
        // Par le jeu lui-même : les shaders reconnaissent ses étiquettes et les laissent lisibles. Le dessinateur des objets n'y ajoute rien.
        var plain = (NameTagInvoker) Minecraft.getInstance().getEntityRenderDispatcher().renderers.get(EntityType.ITEM);
        plain.photostudio$nameTag(e, Component.literal(text).withColor(f.tagColor), pose, buffers, LightTexture.FULL_BRIGHT, 1);
        pose.popPose();
    }

    /** L'image choisie par le joueur à la place de celle du jeu, ou {@code null}. */
    public static ResourceLocation coat(Entity e) {
        Figure f = figure(e);
        if (f == null || f.coat.isEmpty() || f.isPlayer()) return null;
        Props.Picture p = stage().props.picture(Props.TEXTURES, f.coat);
        return p == null ? null : p.id();
    }

    /** L'étape des flammes à montrer, ou -1 pour laisser le jeu les animer. */
    public static int fire(Entity e) {
        Figure f = figure(e);
        return f == null || f.alive ? -1 : f.fire;
    }

    /** L'éclat des objets enchantés. */
    public static float shine(float usual) {
        PhotoScene s = scene();
        return s == null || s.shine < 0 ? usual : s.shine;
    }

    /** L'heure qui fait défiler cet éclat, en millisecondes. */
    public static long shineTime(long now) {
        PhotoScene s = scene();
        return s == null || !s.shineStill ? now : (long) (s.shineMoment * 1000);
    }

    /** Penche tout le personnage autour de ses pieds, dans son propre sens, et dessine les accessoires. */
    public static void draw(Entity e, PoseStack pose, MultiBufferSource buffers, int light) {
        Figure f = figure(e);
        if (f == null) return;
        boolean prop = f.isProp(), still = !(e instanceof LivingEntity) || e instanceof EnderDragon;
        boolean plain = f.wide == 1 && f.tall == 1 && f.deep == 1;
        if (f.leanForward == 0 && f.leanSide == 0 && plain && !still) return;
        float yaw = prop && f.facing ? Props.toward(f, stage().view.eye) : f.yaw;
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        pose.mulPose(Axis.ZP.rotationDegrees(f.leanSide));
        pose.mulPose(Axis.XP.rotationDegrees(f.leanForward));
        // La taille d'une créature passe par le jeu ; un bateau, un bloc ou le dragon de l'End n'a pas ce réglage.
        if (still) pose.scale(f.scale, f.scale, f.scale);
        if (!plain) pose.scale(f.wide, f.tall, f.deep);
        if (prop) stage().props.draw(f, pose, veil(e, buffers), light);
        // Chacun se tourne ensuite lui-même. Une Ball le fait à l'envers des autres.
        else pose.mulPose(Axis.YP.rotationDegrees(f.isBall() ? -yaw : yaw));
    }

    /** Couleur et transparence du personnage. */
    public static MultiBufferSource veil(Entity e, MultiBufferSource buffers) {
        Figure f = figure(e);
        if (f == null) return buffers;
        // Pour l'image de l'ombre : Cobblemon n'en calcule la taille qu'en dessinant le Pokémon.
        if (ghost(e)) return Nowhere.BRUSHES;
        // Images, particules et modèles se teignent eux-mêmes.
        int tint = f.dyesItself() ? 0xFFFFFF : f.tint;
        return tint == 0xFFFFFF && f.opacity >= 1 ? buffers : new Veil(buffers, tint, f.opacity);
    }

    public static float flash(Entity e, float white) {
        Figure f = figure(e);
        return f == null || f.flash == 0 ? white : f.flash;
    }

    /** Pliées, à moitié ou grandes ouvertes, comme en vol. */
    public static void wings(LivingEntity e, ElytraModel<?> model) {
        Figure f = figure(e);
        if (f == null) return;
        float crouch = e.isCrouching() ? 1 : 0;
        float forward = Mth.lerp(f.wings, .262f + crouch * .436f, .349f), side = Mth.lerp(f.wings, -.262f - crouch * .524f, -(float) Math.PI / 2);
        model.leftWing.xRot = model.rightWing.xRot = forward;
        model.leftWing.zRot = side;
        model.rightWing.zRot = -side;
        model.leftWing.yRot = crouch * .087f;
        model.rightWing.yRot = -crouch * .087f;
    }

    /** Au milieu des particules du jeu, là où il dessine celles qui sont à moitié transparentes. */
    public static void sparks() {
        if (stage() != null && stage().open()) stage().sparks();
    }

    /** @return vrai si cette particule appartient à une attaque du studio : le jeu ne doit pas la garder */
    public static boolean caught(Particle particle) {
        return Attacks.caught(particle);
    }

    /** Vrai pendant qu'on rejoue une attaque, bien plus vite qu'en vrai. */
    public static boolean replaying() {
        return Attacks.replaying();
    }

    /** Le hasard d'une attaque arrêtée, toujours le même, ou {@code null} pour celui du jeu. */
    public static java.util.Random dice() {
        return Attacks.dice;
    }

    public static boolean glowing(Entity e) {
        Figure f = figure(e);
        return f != null && f.glow != 0;
    }

    /** @return {@code null} pour laisser le jeu décider */
    public static Integer glow(Entity e) {
        Figure f = figure(e);
        return f == null || f.glow == 0 ? null : f.glow & 0xFFFFFF;
    }

    public static Boolean burning(Entity e) {
        Figure f = figure(e);
        return f == null ? null : f.burning;
    }

    /** Cobblemon choisit la pose selon le lieu et le combat : une pose choisie à la main passe avant. {@code null} pour le laisser faire. */
    public static Boolean poseFits(Entity e, String pose) {
        Figure f = figure(e);
        var wanted = f == null ? null : Cast.pose(e, f);
        return wanted == null ? null : wanted.getPoseName().equals(pose);
    }

    /** Vrai pour un personnage dont on ne veut que l'ombre en ce moment. */
    public static boolean ghost(Entity e) {
        return figure(e) != null && stage().ghosts();
    }

    /** Vrai pendant une photo : rien ne doit bouger d'une de ses images à l'autre, pour qu'elles se superposent. */
    public static boolean still() {
        return stage() != null && stage().still();
    }

    public static boolean shadeless(Entity e) {
        Figure f = figure(e);
        return f != null && f.shadeless;
    }

    public static void pose(LivingEntity e, EntityModel<?> model, PoseStack pose, MultiBufferSource buffers, int light) {
        posed = null;
        Figure f = figure(e);
        if (f == null) return;
        posed = new Limbs(model);
        posed.apply(f);
        Fighter.posed(e, model, posed, pose);
        if (stage().open()) stage().remember(f, posed, pose);
        stage().outfit.draw(e, f, posed, pose, buffers, light);
        stage().faces.draw(e, f, posed, pose, buffers, light);
    }

    public static void restore() {
        if (posed != null) posed.restore();
        posed = null;
    }

    public static void elbow(LivingEntity e, boolean left, PoseStack pose) {
        if (posed != null && figure(e) != null) posed.elbow(left ? Poses.LEFT_ARM : Poses.RIGHT_ARM, pose);
    }

    public static void item(LivingEntity e, boolean left, PoseStack pose) {
        Figure f = figure(e);
        if (f == null) return;
        Limb l = f.limb(left ? Poses.LEFT_ITEM : Poses.RIGHT_ITEM);
        if (l.neutral()) return;
        if (l.hidden) {
            pose.scale(0, 0, 0);
            return;
        }
        pose.translate(l.px / 16, l.py / 16, l.pz / 16);
        pose.mulPose(new org.joml.Quaternionf().rotationZYX((float) Math.toRadians(l.rz), (float) Math.toRadians(l.ry), (float) Math.toRadians(l.rx)));
        pose.scale(l.scale, l.scale, l.scale);
    }
}
