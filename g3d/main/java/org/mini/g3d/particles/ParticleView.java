package org.mini.g3d.particles;

import org.mini.g3d.core.ICamera;
import org.mini.g3d.core.vector.Matrix4f;
import org.mini.g3d.core.vector.Vector3f;

/** Normalized clip planes, shared by all sphere checks for a camera pass. */
final class ParticleView {
    private Matrix4f clip;
    private final float[] planes = new float[24];

    void update(ICamera camera) {
        // Quality settings can be applied before the native math library is loaded.
        if (clip == null) clip = new Matrix4f();
        Matrix4f.mul(camera.getProjectionMatrix(), camera.getViewMatrix(), clip);
        float[] m = clip.mat;
        for (int i = 0; i < 6; i++) {
            int row = i / 2, base = i * 4;
            float sign = (i & 1) == 0 ? 1 : -1;
            float x = m[3] + sign * m[row], y = m[7] + sign * m[4 + row];
            float z = m[11] + sign * m[8 + row];
            float len = (float) Math.sqrt(x*x + y*y + z*z);
            float inv = len > 0 ? 1 / len : 0;
            planes[base] = x * inv;
            planes[base+1] = y * inv;
            planes[base+2] = z * inv;
            planes[base+3] = (m[15] + sign * m[12 + row]) * inv;
        }
    }

    boolean visible(Vector3f p, float radius) {
        for (int i = 0; i < 24; i += 4) {
            if (planes[i]*p.x + planes[i+1]*p.y + planes[i+2]*p.z + planes[i+3] < -radius)
                return false;
        }
        return true;
    }
}
