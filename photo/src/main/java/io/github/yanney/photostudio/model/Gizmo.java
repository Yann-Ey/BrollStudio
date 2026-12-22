package io.github.yanney.photostudio.model;

import org.joml.Vector2f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Les poignées dessinées autour d'un personnage ou d'un membre : une par axe, toujours de la même taille à l'écran. */
public final class Gizmo {
    public enum Tool { MOVE, TURN, SIZE }

    /** La poignée du milieu : déplace librement, ou grandit sur tous les côtés. */
    public static final int CENTER = 3;
    /** En pixels de l'interface. */
    private static final float LONG = 42, GAP = 7, HEAD = 5, REACH = 5;
    private static final int STEPS = 48;

    public final Tool tool;
    private final Lens lens;
    private final int width, height;
    private final Vector3f center;
    private final Vector3f[] axes;
    private final Vector2f middle;
    /** Longueur d'une poignée dans le monde. */
    private final float reach;

    /** @param center depuis l'œil, @param axes trois directions de longueur 1 ; {@code null} pour un axe sans poignée */
    public Gizmo(Lens lens, int width, int height, Tool tool, Vector3f center, Vector3f... axes) {
        this.lens = lens;
        this.width = width;
        this.height = height;
        this.tool = tool;
        this.center = new Vector3f(center);
        this.axes = axes;
        Vector3f s = lens.screen(center);
        middle = s == null ? null : new Vector2f(s.x * width, s.y * height);
        reach = s == null ? 1 : LONG * s.z * 2 / (height * Math.abs(lens.projection.m11()));
    }

    public static double snap(double value, double step) {
        return step <= 0 ? value : Math.rint(value / step) * step;
    }

    private Vector2f pixel(Vector3f at) {
        Vector3f s = lens.screen(at);
        return s == null ? null : new Vector2f(s.x * width, s.y * height);
    }

    private Vector3f along(int axis, float far) {
        return new Vector3f(axes[axis]).mul(far).add(center);
    }

    /** Les traits d'une poignée, en pixels : x0, y0, x1, y1. Vide si elle ne se voit pas. */
    public List<float[]> lines(int axis) {
        List<float[]> all = new ArrayList<>();
        if (middle == null) return all;
        if (axis == CENTER) {
            if (tool != Tool.TURN) square(all, middle, 3);
            return all;
        }
        if (axes[axis] == null) return all;
        if (tool == Tool.TURN) {
            Vector2f last = null;
            for (int i = 0; i <= STEPS; i++) {
                Vector3f p = ring(axis, i * Math.PI * 2 / STEPS);
                // La moitié cachée derrière embrouille la vue et se ferait attraper à la place de l'autre.
                Vector2f now = new Vector3f(p).sub(center).dot(center) > .05f * reach * center.length() ? null : pixel(p);
                if (last != null && now != null) all.add(new float[] {last.x, last.y, now.x, now.y});
                last = now;
            }
            return all;
        }
        Vector2f end = pixel(along(axis, reach));
        if (end == null) return all;
        Vector2f way = new Vector2f(end).sub(middle);
        float far = way.length();
        // De bout, l'axe n'est plus qu'un point : le tirer ferait n'importe quoi.
        if (far < GAP + 4) return all;
        way.div(far);
        all.add(new float[] {middle.x + way.x * GAP, middle.y + way.y * GAP, end.x, end.y});
        if (tool == Tool.SIZE) square(all, end, 2);
        else for (int side = -1; side <= 1; side += 2) {
            all.add(new float[] {end.x, end.y, end.x - way.x * HEAD - way.y * side * HEAD * .7f, end.y - way.y * HEAD + way.x * side * HEAD * .7f});
        }
        return all;
    }

    private static void square(List<float[]> all, Vector2f at, float r) {
        all.add(new float[] {at.x - r, at.y - r, at.x + r, at.y - r});
        all.add(new float[] {at.x + r, at.y - r, at.x + r, at.y + r});
        all.add(new float[] {at.x + r, at.y + r, at.x - r, at.y + r});
        all.add(new float[] {at.x - r, at.y + r, at.x - r, at.y - r});
    }

    private Vector3f ring(int axis, double angle) {
        Vector3f a = axes[axis], u = new Vector3f(Math.abs(a.y) < .9f ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0)).cross(a).normalize(), v = new Vector3f(a).cross(u);
        return u.mul((float) Math.cos(angle) * reach).add(v.mul((float) Math.sin(angle) * reach)).add(center);
    }

    /** Distance en pixels d'un point à une poignée. */
    public double distance(int axis, double x, double y) {
        double best = Double.MAX_VALUE;
        for (float[] l : lines(axis)) {
            double dx = l[2] - l[0], dy = l[3] - l[1], all = dx * dx + dy * dy;
            double t = all == 0 ? 0 : Math.clamp(((x - l[0]) * dx + (y - l[1]) * dy) / all, 0, 1);
            best = Math.min(best, Math.hypot(x - l[0] - dx * t, y - l[1] - dy * t));
        }
        return best;
    }

    /** La poignée sous la souris, ou -1. */
    public int over(double x, double y) {
        if (middle != null && tool != Tool.TURN && Math.abs(x - middle.x) <= 4 && Math.abs(y - middle.y) <= 4) return CENTER;
        int found = -1;
        double near = REACH;
        for (int i = 0; i < 3; i++) {
            double d = distance(i, x, y);
            if (d < near) {
                near = d;
                found = i;
            }
        }
        return found;
    }

    /** Attrape une poignée. */
    public Pull pull(int axis, double x, double y) {
        return new Pull(axis, x, y);
    }

    private Vector3f ray(double x, double y) {
        return lens.ray(x / width, y / height);
    }

    /** Une poignée tenue à la souris. */
    public final class Pull {
        public final int axis;
        private final double x0, y0;
        /** Où la poignée a été prise : la place sur l'axe, ou le point sur l'anneau. */
        private double along;
        private Vector3f spoke;
        private Vector2f tangent;
        private double turned;

        private Pull(int axis, double x, double y) {
            this.axis = axis;
            x0 = x;
            y0 = y;
            if (axis == CENTER) return;
            if (tool != Tool.TURN) {
                along = place(x, y);
                return;
            }
            // Un anneau vu presque par la tranche ne coupe plus le rayon de la souris : on suit alors sa tangente.
            if (Math.abs(ray(x, y).dot(axes[axis])) > .25f) spoke = onRing(x, y);
            if (spoke == null) {
                double near = Double.MAX_VALUE, at = 0;
                for (int i = 0; i < STEPS; i++) {
                    Vector3f p = ring(axis, i * Math.PI * 2 / STEPS);
                    Vector2f s = p.sub(center, new Vector3f()).dot(center) > 0 ? null : pixel(p);
                    if (s != null && s.distance((float) x, (float) y) < near) {
                        near = s.distance((float) x, (float) y);
                        at = i * Math.PI * 2 / STEPS;
                    }
                }
                Vector2f a = pixel(ring(axis, at - .05)), b = pixel(ring(axis, at + .05));
                tangent = a == null || b == null ? new Vector2f(LONG, 0) : b.sub(a).div(.1f);
            }
        }

        /** Le point de l'axe le plus proche du rayon de la souris. */
        private double place(double x, double y) {
            Vector3f r = ray(x, y), a = axes[axis];
            double b = r.dot(a), square = 1 - b * b;
            return square < 1e-4 ? along : (b * center.dot(r) - center.dot(a)) / square;
        }

        private Vector3f onRing(double x, double y) {
            Vector3f r = ray(x, y), a = axes[axis];
            float facing = r.dot(a), far = facing == 0 ? -1 : center.dot(a) / facing;
            return far <= 0 ? null : r.mul(far).sub(center);
        }

        /** Le chemin fait depuis la prise : des blocs, un angle en radians autour de l'axe, ou une proportion. */
        public double to(double x, double y) {
            if (tool == Tool.SIZE && axis == CENTER) return Math.pow(2, (x - x0 - (y - y0)) / 60);
            if (tool == Tool.MOVE) return place(x, y) - along;
            if (tool == Tool.SIZE) return Math.max(.02, 1 + (place(x, y) - along) / reach);
            if (tangent != null) return ((x - x0) * tangent.x + (y - y0) * tangent.y) / Math.max(1, tangent.lengthSquared());
            Vector3f now = onRing(x, y);
            if (now == null) return turned;
            double angle = Math.atan2(new Vector3f(spoke).cross(now).dot(axes[axis]), spoke.dot(now));
            // Au-delà d'un demi-tour, on continue de compter au lieu de repartir à l'envers.
            return turned = angle + Math.rint((turned - angle) / (2 * Math.PI)) * 2 * Math.PI;
        }

        /** Le déplacement libre de la poignée du milieu, dans le plan de l'écran. */
        public Vector3f free(double x, double y) {
            Vector3f look = lens.forward();
            float deep = center.dot(look);
            Vector3f from = ray(x0, y0), to = ray(x, y);
            return to.mul(deep / to.dot(look)).sub(from.mul(deep / from.dot(look)));
        }
    }
}
