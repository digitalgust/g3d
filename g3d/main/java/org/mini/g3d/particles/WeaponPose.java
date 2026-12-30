package org.mini.g3d.particles;

import org.mini.g3d.animation.AnimatedModel;
import org.mini.g3d.animation.gltf2.loader.data.GLTFAccessor;
import org.mini.g3d.animation.gltf2.render.RenderMeshPrimitive;
import org.mini.g3d.animation.gltf2.render.RenderNode;
import org.mini.g3d.core.vector.Matrix4f;
import org.mini.g3d.core.vector.Vector3f;

/** Shared rigid equipment bounds and the exact world matrix used by the glTF renderer. */
class WeaponPose {
    final AnimatedModel model;
    final RenderNode slot;
    final Matrix4f world = new Matrix4f();
    RenderNode visibleSlot;
    RenderMeshPrimitive primitive;
    float[] minimum, maximum;
    int axis;
    float localLength, worldLength;

    WeaponPose(AnimatedModel model, RenderNode slot) {
        this.model = model;
        this.slot = slot;
    }

    final boolean resolve() {
        RenderNode visible = slot.getReplacer() == null ? slot : slot.getReplacer();
        if (visible != visibleSlot) {
            visibleSlot = visible;
            primitive = null;
            localLength = 0f;
            findPrimitive(visible);
        }
        if (primitive == null) return false;
        // Mirror AnimatedModelRenderer's cached-current-frame matrix selection exactly.
        Matrix4f[] cached = primitive.getModelMatrics();
        if (cached != null) {
            int keyFrame = primitive.getAnimatedModel().getCurKeyFrame();
            if (keyFrame >= 0 && keyFrame < cached.length) {
                Matrix4f.mul(primitive.getAnimatedModel().getTransform(), cached[keyFrame], world);
            } else {
                world.load(primitive.getWorldTransform());
            }
        } else {
            world.load(primitive.getWorldTransform());
        }
        float[] m = world.mat;
        int column = axis * 4;
        worldLength = localLength * (float) Math.sqrt(m[column] * m[column]
                + m[column + 1] * m[column + 1] + m[column + 2] * m[column + 2]);
        return worldLength > .01f && worldLength < 20f;
    }

    private void findPrimitive(RenderNode node) {
        if (node instanceof RenderMeshPrimitive) {
            RenderMeshPrimitive candidate = (RenderMeshPrimitive) node;
            // This path handles rigid replacements, not vertices needing CPU skinning.
            if (candidate.getMesh().getSkin() == null && !candidate.isSkip()) {
                GLTFAccessor positions = candidate.getGlAttributes().get("a_Position");
                float[] min = positions == null ? null : positions.getMin();
                float[] max = positions == null ? null : positions.getMax();
                if (min != null && max != null && min.length >= 3 && max.length >= 3) {
                    for (int i = 0; i < 3; i++) {
                        float length = max[i] - min[i];
                        if (length > localLength) {
                            primitive = candidate;
                            minimum = min;
                            maximum = max;
                            axis = i;
                            localLength = length;
                        }
                    }
                }
            }
        }
        for (RenderNode child : node.getChildren()) {
            findPrimitive(child.getReplacer() == null ? child : child.getReplacer());
        }
    }

    final void transformPoint(float x, float y, float z, Vector3f result) {
        float[] m = world.mat;
        result.set(m[0] * x + m[4] * y + m[8] * z + m[12],
                m[1] * x + m[5] * y + m[9] * z + m[13],
                m[2] * x + m[6] * y + m[10] * z + m[14]);
    }

    static void setComponent(Vector3f vector, int axis, float value) {
        if (axis == 0) vector.x = value;
        else if (axis == 1) vector.y = value;
        else vector.z = value;
    }

}
