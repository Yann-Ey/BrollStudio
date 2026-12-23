package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.yanney.photostudio.model.Bones;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Limb;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ElytraModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.CrossedArmsItemLayer;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.entity.layers.DolphinCarryingItemLayer;
import net.minecraft.client.renderer.entity.layers.FoxHeldItemLayer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.PandaHoldsItemLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ElytraItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.armortrim.ArmorTrim;
import net.minecraft.world.item.component.DyedItemColor;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Habille les corps qui n'ont pas forme humaine : Pokémon et animaux. Le jeu n'y met ni casque ni cape ; ici, chaque
 * pièce est posée sur un membre et étirée à la taille de son plus gros volume.
 */
final class Outfit {
    private static final ResourceLocation WINGS = ResourceLocation.withDefaultNamespace("textures/entity/elytra.png");
    private static final int LEATHER = -6265536;

    /** Le volume qu'une pièce d'armure couvre sur un joueur, en pixels, dans son propre repère. */
    private record Box(float x0, float y0, float z0, float x1, float y1, float z1) {
        Vector3f middle() {
            return new Vector3f(x0 + x1, y0 + y1, z0 + z1).div(2);
        }

        Vector3f size() {
            return new Vector3f(x1 - x0, y1 - y0, z1 - z0);
        }
    }

    private static final Box HEAD = new Box(-4, -8, -4, 4, 0, 4), BODY = new Box(-4, 0, -2, 4, 12, 2), RIGHT_ARM = new Box(-3, -2, -2, 1, 10, 2), LEFT_ARM = new Box(-1, -2, -2, 3, 10, 2),
            LEG = new Box(-2, 0, -2, 2, 12, 2), FOOT = new Box(-2, 7, -2, 2, 12, 2);

    /** Vrai pendant le dessin d'un corps couché sur ses pattes. */
    private boolean lying;
    private final Stage stage;
    private final Minecraft mc = Minecraft.getInstance();
    private ModelPart inner, outer, cloak;
    private ElytraModel<LivingEntity> elytra;

    Outfit(Stage stage) {
        this.stage = stage;
    }

    /** Vrai si le jeu sait déjà mettre une armure à cette créature. */
    static boolean human(LivingEntity e) {
        return has(e, HumanoidArmorLayer.class);
    }

    /** Vrai si le jeu montre lui-même ce qu'on met dans cette case. */
    static boolean shows(LivingEntity e, int slot) {
        if (human(e)) return true;
        return switch (slot) {
            case 0 -> has(e, ItemInHandLayer.class, FoxHeldItemLayer.class, CrossedArmsItemLayer.class, PandaHoldsItemLayer.class, DolphinCarryingItemLayer.class);
            case 1 -> has(e, ItemInHandLayer.class);
            case 5 -> has(e, CustomHeadLayer.class);
            default -> false;
        };
    }

    private static boolean has(LivingEntity e, Class<?>... kinds) {
        if (!(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(e) instanceof LivingEntityRenderer<?, ?> r)) return false;
        for (Object layer : r.layers) for (Class<?> kind : kinds) if (kind.isInstance(layer)) return true;
        return false;
    }

    /** Juste après l'animation, dans le repère du modèle. */
    void draw(LivingEntity e, Figure f, Limbs limbs, PoseStack pose, MultiBufferSource buffers, int light) {
        lying = Bones.lying(limbs.parts.keySet());
        for (int slot = 0; slot < Figure.GEAR; slot++) {
            ItemStack stack = stage.cast.worn(f, slot);
            if (stack.isEmpty()) continue;
            Limb l = f.limb(Bones.key(slot));
            if (l.hidden) continue;
            for (Bones.Worn worn : Bones.wear(limbs.parts.keySet(), slot, f.hooks[slot])) {
                boolean wings = stack.getItem() instanceof ElytraItem && worn.piece() == Bones.Piece.BODY && f.hooks[slot].isEmpty();
                Limbs.Bone bone = limbs.bone(wings ? Bones.back(limbs.parts.keySet()) : worn.key());
                boolean mouth = worn.piece() == Bones.Piece.ITEM && Bones.wear(limbs.parts.keySet(), 5, "").stream().anyMatch(w -> w.key().equals(worn.key()));
                if (bone != null) piece(e, f, slot, stack, worn.piece(), mouth, bone, l, pose, buffers, light);
            }
        }
        if (!f.isPlayer() && !f.cape.isEmpty() && !f.cape.equals(Figure.NO_CAPE)) cape(f, limbs, pose, buffers, light);
    }

    private void piece(LivingEntity e, Figure f, int slot, ItemStack stack, Bones.Piece piece, boolean mouth, Limbs.Bone bone, Limb l, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.mulPose(bone.at());
        if (piece == Bones.Piece.ITEM) {
            held(e, stack, slot == 1, mouth, bone, l, pose, buffers, light);
        } else if (stack.getItem() instanceof ArmorItem armor) {
            armor(stack, armor, slot, piece, bone, l, pose, buffers, light);
        } else if (stack.getItem() instanceof ElytraItem) {
            if (piece == Bones.Piece.BODY) wings(f, stack, bone, l, pose, buffers, light);
        } else {
            // Une citrouille, une tête ou n'importe quel objet : posé comme sur la tête d'un joueur.
            fit(pose, bone, HEAD, l, false, false);
            pose.translate(0, -.25f, 0);
            pose.mulPose(Axis.YP.rotationDegrees(180));
            pose.scale(.625f, -.625f, -.625f);
            item(e, stack, ItemDisplayContext.HEAD, false, pose, buffers, light);
        }
        pose.popPose();
    }

    /** Au bout du membre, dans le même sens que dans la main d'un joueur ; en travers si c'est la gueule qui tient. */
    private void held(LivingEntity e, ItemStack stack, boolean left, boolean mouth, Limbs.Bone bone, Limb l, PoseStack pose, MultiBufferSource buffers, int light) {
        Vector3f middle = bone.middle(), size = bone.size(), end = new Vector3f();
        // Le membre s'allonge du côté où son volume s'éloigne le plus de son articulation.
        int axis = Math.abs(middle.x) + size.x / 2 > Math.abs(middle.y) + size.y / 2 ? 0 : 1;
        if (Math.abs(middle.z) + size.z / 2 > Math.abs(middle.get(axis)) + size.get(axis) / 2) axis = 2;
        end.setComponent(axis, middle.get(axis) < 0 ? -1 : 1);
        Vector3f at = new Vector3f(end).mul(size.get(axis) * .4f).add(middle);
        pose.translate((at.x + l.px) / 16, (at.y + l.py) / 16, (at.z + l.pz) / 16);
        if (mouth) {
            turn(pose, l);
            pose.mulPose(Axis.XP.rotationDegrees(90));
            // Une épée est dessinée en biais : la voilà en travers.
            pose.mulPose(Axis.ZP.rotationDegrees(-45));
            item(e, stack, ItemDisplayContext.GROUND, left, pose, buffers, light);
            return;
        }
        // Chaque modèle tourne ses bras à sa façon : c'est le sens du membre par rapport au corps qui compte, pas le sien.
        Quaternionf limb = bone.at().getNormalizedRotation(new Quaternionf());
        Vector3f along = limb.transform(new Vector3f(end)).normalize();
        pose.mulPose(limb.conjugate(new Quaternionf()).mul(new Quaternionf().rotationTo(new Vector3f(0, 1, 0), along)));
        turn(pose, l);
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        pose.mulPose(Axis.YP.rotationDegrees(180));
        pose.translate(0, .125f, 0);
        item(e, stack, left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, left, pose, buffers, light);
    }

    private void item(LivingEntity e, ItemStack stack, ItemDisplayContext how, boolean left, PoseStack pose, MultiBufferSource buffers, int light) {
        mc.getItemRenderer().renderStatic(e, stack, how, left, pose, buffers, e.level(), light, OverlayTexture.NO_OVERLAY, e.getId() + how.ordinal());
    }

    private static void turn(PoseStack pose, Limb l) {
        pose.mulPose(new Quaternionf().rotationZYX((float) Math.toRadians(l.rz), (float) Math.toRadians(l.ry), (float) Math.toRadians(l.rx)));
        pose.scale(l.scale * l.sx, l.scale * l.sy, l.scale * l.sz);
    }

    /**
     * Amène le repère d'une pièce de joueur sur le volume du membre.
     *
     * @param stretch vrai pour épouser le volume, faux pour garder les proportions de la pièce
     * @param back    vrai pour la coller au dos au lieu du milieu
     */
    private void fit(PoseStack pose, Limbs.Bone bone, Box box, Limb l, boolean stretch, boolean back) {
        Vector3f middle = bone.middle(), size = bone.size(), of = box.size();
        // Le corps d'un quadrupède est couché : le haut de la pièce va vers l'avant.
        boolean flat = box == BODY && (size.z > size.y * 1.3f || lying && size.y < size.z * 1.3f);
        if (flat) size = new Vector3f(size.x, size.z, size.y);
        Vector3f by = new Vector3f(Math.max(size.x, .5f) / of.x, Math.max(size.y, .5f) / of.y, Math.max(size.z, .5f) / of.z);
        if (!stretch) by.set((float) Math.cbrt(by.x * by.y * by.z));
        if (back) by.set((by.x + by.y) / 2);
        pose.translate((middle.x + l.px) / 16, (middle.y + l.py) / 16, (middle.z + l.pz) / 16);
        if (flat) pose.mulPose(Axis.XP.rotationDegrees(90));
        turn(pose, l);
        if (back) pose.translate(0, 0, (size.z - of.z * by.z) / 32);
        pose.scale(by.x, by.y, by.z);
        Vector3f from = box.middle();
        pose.translate(-from.x / 16, -from.y / 16, -from.z / 16);
    }

    private void armor(ItemStack stack, ArmorItem armor, int slot, Bones.Piece piece, Limbs.Bone bone, Limb l, PoseStack pose, MultiBufferSource buffers, int light) {
        if (outer == null) {
            outer = mc.getEntityModels().bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR);
            inner = mc.getEntityModels().bakeLayer(ModelLayers.PLAYER_INNER_ARMOR);
        }
        // Le dessin de la pièce dépend de ce qu'elle est, pas de la case où on l'a mise.
        boolean leggings = armor.getType() == ArmorItem.Type.LEGGINGS;
        ModelPart root = leggings ? inner : outer;
        String name = switch (piece) {
            case BODY, WAIST -> "body";
            case RIGHT_ARM -> "right_arm";
            case LEFT_ARM -> "left_arm";
            case RIGHT_LEG, RIGHT_FOOT -> "right_leg";
            case LEFT_LEG, LEFT_FOOT -> "left_leg";
            default -> "head";
        };
        Box box = switch (piece) {
            case BODY, WAIST -> BODY;
            case RIGHT_ARM -> RIGHT_ARM;
            case LEFT_ARM -> LEFT_ARM;
            case RIGHT_LEG, LEFT_LEG -> LEG;
            case RIGHT_FOOT, LEFT_FOOT -> FOOT;
            default -> HEAD;
        };
        ModelPart part = root.getChild(name);
        part.setPos(0, 0, 0);
        part.setRotation(0, 0, 0);
        part.visible = true;
        fit(pose, bone, box, l, true, false);
        int dye = stack.is(ItemTags.DYEABLE) ? FastColor.ARGB32.opaque(DyedItemColor.getOrDefault(stack, LEATHER)) : -1;
        for (ArmorMaterial.Layer layer : armor.getMaterial().value().layers()) {
            part.render(pose, buffers.getBuffer(RenderType.armorCutoutNoCull(layer.texture(leggings))), light, OverlayTexture.NO_OVERLAY, layer.dyeable() ? dye : -1);
        }
        ArmorTrim trim = stack.get(DataComponents.TRIM);
        if (trim != null) {
            TextureAtlasSprite sprite = mc.getModelManager().getAtlas(Sheets.ARMOR_TRIMS_SHEET).getSprite(leggings ? trim.innerTexture(armor.getMaterial()) : trim.outerTexture(armor.getMaterial()));
            part.render(pose, sprite.wrap(buffers.getBuffer(Sheets.armorTrimsSheet(trim.pattern().value().decal()))), light, OverlayTexture.NO_OVERLAY);
        }
        if (stack.hasFoil()) part.render(pose, buffers.getBuffer(RenderType.armorEntityGlint()), light, OverlayTexture.NO_OVERLAY);
    }

    private void wings(Figure f, ItemStack stack, Limbs.Bone bone, Limb l, PoseStack pose, MultiBufferSource buffers, int light) {
        if (elytra == null) elytra = new ElytraModel<>(mc.getEntityModels().bakeLayer(ModelLayers.ELYTRA));
        fit(pose, bone, BODY, l, true, true);
        pose.translate(0, 0, .125f);
        for (ModelPart w : new ModelPart[] {elytra.leftWing, elytra.rightWing}) {
            int side = w == elytra.leftWing ? 1 : -1;
            w.setPos(5 * side, 0, 0);
            w.setRotation(Mth.lerp(f.wings, .262f, .349f), 0, side * Mth.lerp(f.wings, -.262f, -(float) Math.PI / 2));
            w.render(pose, buffers.getBuffer(RenderType.armorCutoutNoCull(WINGS)), light, OverlayTexture.NO_OVERLAY);
            if (stack.hasFoil()) w.render(pose, buffers.getBuffer(RenderType.armorEntityGlint()), light, OverlayTexture.NO_OVERLAY);
        }
    }

    private void cape(Figure f, Limbs limbs, PoseStack pose, MultiBufferSource buffers, int light) {
        Props.Picture image = stage.props.picture(Props.CAPES, f.cape);
        Limb l = f.limb(Bones.CAPE);
        String back = Bones.back(limbs.parts.keySet());
        Limbs.Bone bone = image == null || l.hidden || back == null ? null : limbs.bone(back);
        if (bone == null) return;
        if (cloak == null) cloak = mc.getEntityModels().bakeLayer(ModelLayers.PLAYER).getChild("cloak");
        pose.pushPose();
        pose.mulPose(bone.at());
        fit(pose, bone, BODY, l, true, true);
        pose.translate(0, 0, .125f);
        // Les mêmes angles que la cape d'un joueur dans le vent.
        pose.mulPose(Axis.XP.rotationDegrees(6 + f.capeLift * 75));
        pose.mulPose(Axis.ZP.rotationDegrees(f.capeSway * 10));
        pose.mulPose(Axis.YP.rotationDegrees(180 - f.capeSway * 10));
        cloak.setPos(0, 0, 0);
        cloak.visible = true;
        cloak.render(pose, buffers.getBuffer(RenderType.entityTranslucent(image.id())), light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
}
