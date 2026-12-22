package io.github.yanney.brollstudio.scene;

import io.github.yanney.brollstudio.actor.ActorFrame;
import io.github.yanney.brollstudio.math.Ease;
import io.github.yanney.brollstudio.math.Vec;

import java.util.List;

/** Une scène posée dans le monde : transforme les trajets en positions réelles, collées au sol. */
public final class Staging {
    /** Hauteur du sol sous un point. */
    public interface Ground {
        double at(double x, double y, double z);
    }

    private final Scene scene;
    private final Vec origin;
    private final double yaw;
    private final Ground ground;

    public Staging(Scene scene, Vec origin, double yaw, Ground ground) {
        this.scene = scene;
        this.origin = origin;
        this.yaw = yaw;
        this.ground = ground;
    }

    public ActorFrame frame(int actor, int tick) {
        List<Scene.Key> path = scene.paths.get(actor);
        Vec here = local(path, tick);
        Scene.Key key = key(path, tick);
        double heading;
        boolean moving = here.sub(local(path, tick - 1)).length() > .01;
        if (key.face() >= 0) {
            heading = turn(local(scene.paths.get(key.face()), tick).sub(here));
        } else if (key.face() == -1) {
            Vec way = local(path, tick + 1).sub(local(path, tick - 1));
            heading = way.length() > .01 ? turn(way) : lastWay(path, tick);
        } else {
            heading = key.yaw();
        }
        Vec world = here.toWorld(origin, yaw);
        double y = ground.at(world.x(), origin.y(), world.z()) + here.y();
        float look = (float) Ease.wrap(heading + yaw);
        int flags = here.y() < .01 ? ActorFrame.GROUND : 0;
        for (Scene.Cue c : scene.cues) if (c.actor() == actor && c.effect() == Scene.Effect.SWING && c.tick() == tick) flags |= ActorFrame.SWING;
        if (moving && here.sub(local(path, tick - 1)).length() > .24) flags |= ActorFrame.SPRINT;
        return new ActorFrame(world.x(), y, world.z(), look, 0, look, flags);
    }

    /** Angle dans le repère de la scène, où x va à droite : l'inverse de l'axe de Minecraft. */
    private static double turn(Vec way) {
        return -way.yaw();
    }

    private static double lastWay(List<Scene.Key> path, int tick) {
        for (int i = path.size() - 1; i > 0; i--) {
            if (path.get(i).tick() > tick) continue;
            Vec way = point(path.get(i)).sub(point(path.get(i - 1)));
            if (way.length() > .01) return turn(way);
        }
        return path.getFirst().yaw();
    }

    private static Vec point(Scene.Key k) {
        return new Vec(k.x(), k.y(), k.z());
    }

    private static Scene.Key key(List<Scene.Key> path, int tick) {
        Scene.Key found = path.getFirst();
        for (Scene.Key k : path) if (k.tick() <= tick) found = k;
        return found;
    }

    private static Vec local(List<Scene.Key> path, int tick) {
        Scene.Key a = path.getFirst();
        for (Scene.Key b : path) {
            if (b.tick() > tick) {
                if (b == a) return point(a);
                return point(a).lerp(point(b), (tick - a.tick()) / (double) (b.tick() - a.tick()));
            }
            a = b;
        }
        return point(a);
    }
}
