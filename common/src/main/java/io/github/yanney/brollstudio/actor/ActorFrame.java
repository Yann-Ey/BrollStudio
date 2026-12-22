package io.github.yanney.brollstudio.actor;

import io.github.yanney.brollstudio.math.Vec;

/** Où est un acteur à un instant du jeu, et ce qu'il fait. */
public record ActorFrame(double x, double y, double z, float yaw, float pitch, float bodyYaw, int flags) {
    public static final int SNEAK = 1, SPRINT = 2, SWING = 4, USE = 8, GROUND = 16, SWIM = 32, GLIDE = 64;

    public boolean has(int flag) {
        return (flags & flag) != 0;
    }

    public Vec position() {
        return new Vec(x, y, z);
    }
}
