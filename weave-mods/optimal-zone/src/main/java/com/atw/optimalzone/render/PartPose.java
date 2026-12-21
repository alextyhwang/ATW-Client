package com.atw.optimalzone.render;

import net.minecraft.client.model.ModelRenderer;

import java.nio.FloatBuffer;

/** ModelRenderer's translation and Rz * Ry * Rx rotation, in row order. */
final class PartPose {
    float xx, xy, xz, x, yx, yy, yz, y, zx, zy, zz, z;

    void set(ModelRenderer p, float dy, float scale) {
        set(p.offsetX + scale * p.rotationPointX, dy + p.offsetY + scale * p.rotationPointY,
                p.offsetZ + scale * p.rotationPointZ, p.rotateAngleX, p.rotateAngleY, p.rotateAngleZ);
    }

    void set(float x, float y, float z, float rx, float ry, float rz) {
        float cx = (float)Math.cos(rx), sx = (float)Math.sin(rx);
        float cy = (float)Math.cos(ry), sy = (float)Math.sin(ry);
        float cz = (float)Math.cos(rz), sz = (float)Math.sin(rz);
        xx = cz * cy; xy = cz * sy * sx - sz * cx; xz = cz * sy * cx + sz * sx;
        yx = sz * cy; yy = sz * sy * sx + cz * cx; yz = sz * sy * cx - cz * sx;
        zx = -sy; zy = cy * sx; zz = cy * cx;
        this.x = x; this.y = y; this.z = z;
    }

    void write(FloatBuffer out) {
        out.put(xx).put(xy).put(xz).put(x).put(yx).put(yy).put(yz).put(y).put(zx).put(zy).put(zz).put(z);
    }
}
