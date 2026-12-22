package io.github.yanney.brollstudio.film;

import io.github.yanney.brollstudio.actor.ActorFrame;
import io.github.yanney.brollstudio.actor.Role;
import io.github.yanney.brollstudio.actor.Take;
import io.github.yanney.brollstudio.scene.Scene;
import io.github.yanney.brollstudio.scene.Staging;

import java.util.ArrayList;
import java.util.List;

/** Qui joue dans un plan, et où chacun se trouve à chaque tick. */
interface Cast {
    Cast EMPTY = of(List.of());

    int size();

    Role role(int actor);

    ActorFrame frame(int actor, int tick);

    default List<Scene.Cue> cues(int tick) {
        return List.of();
    }

    default List<Take.Equip> equips(int actor) {
        return List.of();
    }

    static Cast of(List<Take> takes) {
        return new Cast() {
            public int size() {
                return takes.size();
            }

            public Role role(int actor) {
                return Role.parse(takes.get(actor).role);
            }

            public ActorFrame frame(int actor, int tick) {
                return takes.get(actor).at(tick);
            }

            public List<Take.Equip> equips(int actor) {
                return takes.get(actor).equips;
            }
        };
    }

    static Cast of(Scene scene, List<String> roles, Staging staging) {
        return new Cast() {
            public int size() {
                return scene.roles.size();
            }

            public Role role(int actor) {
                String chosen = actor < roles.size() ? roles.get(actor) : "";
                return Role.parse(chosen.isBlank() ? scene.roles.get(actor) : chosen);
            }

            public ActorFrame frame(int actor, int tick) {
                return staging.frame(actor, Math.max(0, tick));
            }

            public List<Scene.Cue> cues(int tick) {
                List<Scene.Cue> now = new ArrayList<>();
                for (Scene.Cue c : scene.cues) if (c.tick() == tick) now.add(c);
                return now;
            }
        };
    }

    /** Un seul acteur immobile, face à celui qui a posé le plan. */
    static Cast still(String role, ActorFrame where) {
        return new Cast() {
            public int size() {
                return 1;
            }

            public Role role(int actor) {
                return Role.parse(role);
            }

            public ActorFrame frame(int actor, int tick) {
                return where;
            }
        };
    }
}
