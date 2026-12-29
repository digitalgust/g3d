package org.mini.g3d.shadowmap;

import org.mini.g3d.animation.AnimatedModel;
import org.mini.g3d.animation.AnimatedModelRenderer;
import org.mini.g3d.core.Scene;
import org.mini.g3d.core.models.TexturedModel;
import org.mini.g3d.core.util.G3dUtil;
import org.mini.g3d.core.vector.Matrix4f;
import org.mini.g3d.core.vector.Vector3f;
import org.mini.g3d.entity.Entity;
import org.mini.gl.GLMath;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import static org.mini.gl.GL.*;

/** Local depth map, independent of the scenery that shades characters. */
public final class CharacterShadows {
    private static final int SIZE = 1024;
    private static final float EXTENT = 32f;
    private static final float DETAIL_DISTANCE = 8f;

    private final List<AnimatedModel> detailed = new ArrayList<>(4);
    private float[] distances = new float[3];
    private final Map<TexturedModel, List<Entity>> proxies = new HashMap<>();
    private final Matrix4f projection = new Matrix4f(), view = new Matrix4f(), lightVP = new Matrix4f();
    private final float[] eye = new float[3], center = new float[3], up = {0, 1, 0};
    private ShadowMappingFrameBuffer map;

    @SuppressWarnings("unchecked")
    private void addProxy(AnimatedModel model) {
        Entity proxy = model.getShadowNode();
        TexturedModel mesh = proxy.getModel();
        List<Entity> batch = proxies.get(mesh);
        if (batch == null) {
            batch = G3dUtil.getCachedList();
            proxies.put(mesh, batch);
        }
        batch.add(proxy);
    }

    // Keep only the nearest few in sorted order. Displaced models still cast a proxy shadow.
    private void select(AnimatedModel model, float distanceSq, int limit) {
        int i = detailed.size();
        while (i > 0 && distanceSq < distances[i - 1]) i--;
        if (i == limit) {
            addProxy(model);
            return;
        }
        if (detailed.size() == limit) addProxy(detailed.remove(limit - 1));
        for (int j = detailed.size(); j > i; j--) distances[j] = distances[j - 1];
        distances[i] = distanceSq;
        detailed.add(i, model);
    }

    // Unlit characters do not sample scenery depth, so their proxies can share that map.
    public void renderProxies(Scene scene, ShadowMappingRenderer simple) {
        try {
            for (Iterator<AnimatedModel> it = scene.getAnimatedModelsIterator(); it.hasNext();) {
                AnimatedModel model = it.next();
                if (model.getShadowNode() != null) addProxy(model);
            }
            if (!proxies.isEmpty()) simple.renderProxies(proxies);
        } finally {
            releaseProxies();
        }
    }

    private void releaseProxies() {
        for (List<Entity> batch : proxies.values()) G3dUtil.putCachedList(batch);
        proxies.clear();
    }

    public ShadowMappingFrameBuffer render(Scene scene, ShadowMappingRenderer simple, AnimatedModelRenderer animated) {
        Entity target = scene.getCamera().getLookatTarget();
        Vector3f focus = target == null ? scene.getCamera().getPosition() : target.getPosition();
        boolean active = false;
        boolean pbr = scene.isPbrEnabled();
        int limit = pbr ? Math.min(scene.getNearbyDetailedShadowCount(), scene.getAnimatedModelSize()) : 0;
        if (limit > distances.length) distances = new float[limit];
        AnimatedModel hero = null;
        for (Iterator<AnimatedModel> it = scene.getAnimatedModelsIterator(); it.hasNext();) {
            AnimatedModel model = it.next();
            if (model.getShadowNode() == null) continue;
            if (pbr && model == target) {
                hero = model;
                active = true;
                continue;
            }
            Vector3f pos = model.getPosition();
            float x = pos.x - focus.x, y = pos.y - focus.y, z = pos.z - focus.z;
            // Keep off-screen casters when their shadow can still reach visible terrain.
            if (Math.abs(x) > EXTENT + 12 || Math.abs(z) > EXTENT + 12) continue;
            float d = x*x + y*y + z*z;
            if (limit > 0 && d < DETAIL_DISTANCE * DETAIL_DISTANCE) {
                select(model, d, limit);
            } else {
                addProxy(model);
            }
            active = true;
        }
        if (!active) return null;
        if (hero != null) detailed.add(hero);
        if (map == null) {
            // GLShadowMapping.gl_init leaves the default framebuffer bound.
            int[] previous = new int[1];
            glGetIntegerv(GL_FRAMEBUFFER_BINDING, previous, 0);
            map = new ShadowMappingFrameBuffer(SIZE, SIZE);
            map.gl_init();
            glBindFramebuffer(GL_FRAMEBUFFER, previous[0]);
            GLMath.mat4x4_ortho(projection.mat, -EXTENT, EXTENT, -EXTENT, EXTENT, 1, 160);
        }
        // Follow the directional light. Snap the light-space centre to whole shadow texels.
        Vector3f sun = scene.getSun().getPosition();
        float sx = sun.x, sy = Math.max(sun.y, 1f), sz = sun.z;
        if (sx == 0 && sz == 0) sx = -0.001f * sy;
        float k = 80f / (float)Math.sqrt(sx*sx + sy*sy + sz*sz);
        focus.store(center);
        eye[0] = center[0] + sx*k;
        eye[1] = center[1] + sy*k;
        eye[2] = center[2] + sz*k;
        GLMath.mat4x4_look_at(view.mat, eye, center, up);
        float step = 2 * EXTENT / SIZE;
        view.mat[12] = Math.round(view.mat[12] / step) * step;
        view.mat[13] = Math.round(view.mat[13] / step) * step;
        Matrix4f.mul(projection, view, lightVP);
        GLMath.mat4x4_mul(map.getDepthBiasMVP().mat, ShadowMappingRenderer.biasMatrix, lightVP.mat);

        map.begin();
        try {
            simple.renderBatches(proxies, lightVP);
            if (!detailed.isEmpty()) animated.renderDepth(scene.getCamera(), detailed, lightVP);
        } finally {
            map.end();
            detailed.clear();
            releaseProxies();
        }
        return map;
    }

    public void cleanUp() {
        proxies.clear();
        if (map != null) map.delete();
        map = null;
    }
}
