package io.github.yanney.brollstudio.camera;

import io.github.yanney.brollstudio.math.Vec;

public record CameraPose(Vec position, double yaw, double pitch, double fov) {
    public static CameraPose lookingAt(Vec from, Vec target, double fov) {
        Vec d = target.sub(from);
        return new CameraPose(from, d.yaw(), d.pitch(), fov);
    }
}
