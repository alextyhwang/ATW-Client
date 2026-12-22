package com.atw.modern.game;

import net.minecraft.world.phys.Vec3;

/** Where points of the world are on the screen, worked out from the camera so it needs no renderer. */
public final class View {
    private final Vec3 eye;
    private final double fx, fy, fz, rx, rz, ux, uy, uz, zoom;
    private final double cx = Canvas.width() / 2.0, cy = Canvas.height() / 2.0;

    public View(float partial) {
        eye = Mc.eye();
        double yaw = Math.toRadians(Mc.yaw()), pitch = Math.toRadians(Mc.pitch());
        fx = -Math.sin(yaw) * Math.cos(pitch);
        fy = -Math.sin(pitch);
        fz = Math.cos(yaw) * Math.cos(pitch);
        rx = -Math.cos(yaw);
        rz = -Math.sin(yaw);
        // up = right x forward
        ux = -rz * fy;
        uy = rz * fx - rx * fz;
        uz = rx * fy;
        zoom = cy / Math.tan(Math.toRadians(Mc.fov(partial)) / 2);
    }

    /** {x, y, distance in front}, or null behind the camera. */
    public double[] at(Vec3 p) {
        double x = p.x - eye.x, y = p.y - eye.y, z = p.z - eye.z;
        double depth = x * fx + y * fy + z * fz;
        if (depth < 0.05) return null;
        return new double[] {cx + (x * rx + z * rz) / depth * zoom, cy - (x * ux + y * uy + z * uz) / depth * zoom, depth};
    }

    /** How many screen pixels one block is at this distance. */
    public double size(double depth) {
        return zoom / depth;
    }

    public Vec3 eye() {
        return eye;
    }

    public double degreesFromCentre(Vec3 p) {
        double x = p.x - eye.x, y = p.y - eye.y, z = p.z - eye.z, l = Math.sqrt(x * x + y * y + z * z);
        return l < 1e-6 ? 0 : Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, (x * fx + y * fy + z * fz) / l))));
    }
}
