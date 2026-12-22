package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.yanney.photostudio.model.Elbow;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Dessine en deux moitiés un membre que le jeu dessine d'un bloc. */
public final class Fold {
    private Fold() {}

    public static void draw(ModelPart part, Elbow e, PoseStack.Pose pose, VertexConsumer out, int light, int overlay, int color) {
        for (ModelPart.Cube cube : part.cubes) {
            for (ModelPart.Polygon side : cube.polygons) {
                float low = Float.MAX_VALUE, high = -Float.MAX_VALUE;
                for (ModelPart.Vertex v : side.vertices) {
                    low = Math.min(low, v.pos.y);
                    high = Math.max(high, v.pos.y);
                }
                if (low < e.y()) half(side, e, false, pose, out, light, overlay, color);
                if (high > e.y()) half(side, e, true, pose, out, light, overlay, color);
            }
        }
    }

    /** La partie d'une face au-dessus ou en dessous du pli. Les sommets de l'autre côté sont ramenés sur le pli. */
    private static void half(ModelPart.Polygon side, Elbow e, boolean lower, PoseStack.Pose pose, VertexConsumer out, int light, int overlay, int color) {
        Matrix4f at = pose.pose();
        Vector3f normal = pose.transformNormal(lower ? e.normal(side.normal) : side.normal, new Vector3f());
        for (ModelPart.Vertex v : side.vertices) {
            Vector3f p = v.pos;
            float tu = v.u, tv = v.v;
            if (p.y > e.y() != lower) {
                // La même arête, à son autre bout : le pli est entre les deux.
                for (ModelPart.Vertex o : side.vertices) {
                    if (o.pos.x != p.x || o.pos.z != p.z || o.pos.y == p.y) continue;
                    float t = (e.y() - p.y) / (o.pos.y - p.y);
                    tu += (o.u - v.u) * t;
                    tv += (o.v - v.v) * t;
                }
                p = e.fold(p.x, p.z);
            } else if (lower) {
                p = e.lower(p);
            }
            Vector3f w = at.transformPosition(p.x / 16, p.y / 16, p.z / 16, new Vector3f());
            out.addVertex(w.x, w.y, w.z, color, tu, tv, overlay, light, normal.x, normal.y, normal.z);
        }
    }
}
