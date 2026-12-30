package org.mini.g3d.particles;

import org.mini.g3d.animation.AnimatedModel;
import org.mini.g3d.animation.gltf2.render.RenderNode;
import org.mini.g3d.core.vector.Vector3f;
import org.mini.g3d.core.vector.Matrix4f;

/** One attack. Samples after pose evaluation, in the main ribbon pass only. */
public final class WeaponTrailEffect extends WeaponPose implements RibbonEffect {
    private static final int[] POINTS = {0, 4, 6, 10, 16};
    private final int clip, rgb;
    private final boolean skill;
    private final Vector3f local = new Vector3f(), root = new Vector3f(), tip = new Vector3f();
    private final Vector3f lastPosition = new Vector3f();
    private final float[] history = new float[16 * 7]; // age, root XYZ, tip XYZ
    private final float[] roots = new float[48], tips = new float[48];
    private Vector3f customBase, customTip;
    private int size, previousFrame, tipDirection;
    private float elapsed, pending, brightness, lastYaw;
    private volatile boolean stopped;

    public WeaponTrailEffect(AnimatedModel model, RenderNode slot, int rgb, boolean skill) {
        super(model, slot);
        this.rgb = rgb;
        this.skill = skill;
        clip = model.getAniClipIndex();
    }

    /** Override the grip heuristic for weapons with a known long-axis direction. */
    public WeaponTrailEffect positiveTip(boolean positive) {
        tipDirection = positive ? 1 : -1;
        return this;
    }

    /** Optional mesh-local correction for a curved blade or an off-center grip. */
    public WeaponTrailEffect endpoints(Vector3f base, Vector3f end) {
        customBase = new Vector3f(base);
        customTip = new Vector3f(end);
        return this;
    }

    public void stop() { stopped = true; }

    public boolean update(float seconds) {
        elapsed += seconds;
        pending += seconds;
        if (elapsed > 5f || model.getAniClipIndex() != clip) stopped = true;
        return !stopped || (size > 1 && pending + history[0] < .21f);
    }

    private void point(float fraction, Vector3f out) {
        local.set((minimum[0]+maximum[0])*.5f, (minimum[1]+maximum[1])*.5f,
                (minimum[2]+maximum[2])*.5f);
        // The local origin is the grip. Choose the farther end as the tip.
        if (tipDirection < 0 || (tipDirection == 0 && Math.abs(minimum[axis]) > Math.abs(maximum[axis]))) fraction = 1f - fraction;
        setComponent(local, axis, minimum[axis] + localLength * fraction);
        transformPoint(local.x, local.y, local.z, out);
    }

    private void endpoints() {
        if (customBase == null) {
            point(skill ? .24f : .42f, root);
            point(1f, tip);
        } else {
            transformPoint(customBase.x, customBase.y, customBase.z, root);
            transformPoint(customTip.x, customTip.y, customTip.z, tip);
        }
    }

    private void sample(float dt, float life) {
        RenderNode previous = visibleSlot;
        if (!resolve()) { size = 0; return; }
        int current = model.getCurKeyFrame();
        Vector3f pos = model.getPosition();
        float x = pos.x-lastPosition.x, y = pos.y-lastPosition.y, z = pos.z-lastPosition.z;
        float yaw = Math.abs(model.getRotY()-lastYaw) % 360f;
        if (previous != visibleSlot || dt > .15f || x*x+y*y+z*z > 2.25f
                || Math.min(yaw, 360f-yaw) > 45f) size = 0;
        // At low frame rates recover skipped baked poses. Never bridge a clip wrap.
        int gap = current - previousFrame;
        if (gap < -4 || gap > 6) size = 0;
        if (size > 0 && gap > 1 && gap <= 4 && dt > .04f) {
            Matrix4f[] baked = primitive.getModelMatrics();
            if (baked != null && previousFrame >= 0 && current < baked.length) {
                for (int i = 1; i < gap; i++) {
                    Matrix4f.mul(model.getTransform(), baked[previousFrame+i], world);
                    float f = 1f - (float)i/gap;
                    world.mat[12] -= x*f;
                    world.mat[13] -= y*f;
                    world.mat[14] -= z*f;
                    endpoints();
                    push(dt*f);
                    lastPosition.set(pos.x-x*f, pos.y-y*f, pos.z-z*f);
                }
                Matrix4f.mul(model.getTransform(), baked[current], world);
                x /= gap; y /= gap; z /= gap;
            }
        }
        previousFrame = current;
        endpoints();
        if (size > 0) {
            // Ignore whole-character translation and repeated keyframes.
            float dx = tip.x-history[4]-x, dy = tip.y-history[5]-y, dz = tip.z-history[6]-z;
            float speed = (float)Math.sqrt(dx*dx+dy*dy+dz*dz) / Math.max(.008f, history[0]);
            if (speed < 1.25f) {
                if (history[0] < (size > 1 ? life : .06f)) return;
                size = 0;
            } else {
                brightness = Math.min(1f, (speed-1.25f)*.13f);
            }
        }
        if (size == 0) brightness = 0;
        push(0);
        lastPosition.set(pos.x, pos.y, pos.z);
        lastYaw = model.getRotY();
    }

    private void push(float age) {
        size = Math.min(16, size + 1);
        System.arraycopy(history, 0, history, 7, (size-1)*7);
        history[0] = age;
        history[1] = root.x; history[2] = root.y; history[3] = root.z;
        history[4] = tip.x; history[5] = tip.y; history[6] = tip.z;
    }

    // Catmull-Rom interpolation through actual blade samples, newest first.
    private float curve(int i, int k, float t) {
        int j = i*7+k;
        float a = history[i == 0 ? j : j-7], b = history[j], c = history[j+7];
        float d = history[i+2 < size ? j+14 : j+7];
        return b + .5f*t*((c-a)+t*((2*a-5*b+4*c-d)+t*(3*(b-c)+d-a)));
    }

    public void draw(RibbonRenderer batch, int quality) {
        float dt = pending;
        pending = 0;
        float life = (.04f + quality*.04f) * (skill ? 1f : .75f);
        for (int i = 0; i < size; i++) history[i*7] += dt;
        if (!batch.visible(model.getPosition(), 4f)) { size = 0; return; }
        if (!stopped && model.getAniClipIndex() == clip && dt > 0) sample(dt, life);
        if (size < 2 || history[0] >= life) return;
        while (size > 2 && history[(size-2)*7] >= life) size--;
        float span = Math.min(life, history[(size-1)*7]) - history[0];
        int count = POINTS[quality], segment = 0;
        for (int i = 0; i < count; i++) {
            float age = history[0] + span*i/(count-1);
            while (segment+2 < size && history[(segment+1)*7] < age) segment++;
            float t = (age-history[segment*7]) / Math.max(.00001f, history[(segment+1)*7]-history[segment*7]);
            for (int k = 0; k < 3; k++) {
                roots[i*3+k] = curve(segment, k+1, t);
                tips[i*3+k] = curve(segment, k+4, t);
            }
        }
        float alpha = brightness * (1f-history[0]/life) * (skill ? 1f : .68f);
        batch.blade(roots, tips, count, rgb, alpha*.86f);
        batch.trail(tips, count, skill ? .038f : .022f, rgb, alpha);
        if (quality >= 3 && skill && brightness > .65f) {
            for (int i = 2; i < count; i += 3) {
                int j = 3*i;
                float f = (float)i/count, offset = .08f + .16f*f;
                batch.glow(tips[j]+(tips[j]-roots[j])*offset, tips[j+1]+f*.12f,
                        tips[j+2]+(tips[j+2]-roots[j+2])*offset, .028f, rgb, alpha*(1-f));
            }
        }
    }
}
