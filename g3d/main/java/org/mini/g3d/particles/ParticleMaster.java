package org.mini.g3d.particles;

import org.mini.g3d.core.ICamera;
import org.mini.g3d.core.Camera;
import org.mini.g3d.core.vector.Vector3f;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/** Owns live particles and a bounded pool. All mutations run under the same lock. */
public class ParticleMaster {
    private static final Map<ParticleTexture, List<Particle>> particles = new ConcurrentHashMap<>();
    private static final List<Predicate<Particle>> removals = new ArrayList<>();
    private static final List<Particle> pool = new ArrayList<>();
    private static final List<RibbonEffect> ribbons = new ArrayList<>();
    private static int ribbonQuality = 4;

    public static synchronized void setRibbonQuality(int level) {
        ribbonQuality = Math.max(1, Math.min(4, level));
    }

    public static synchronized boolean addRibbon(RibbonEffect effect, boolean priority) {
        int cap = 32 << (ribbonQuality - 1);
        if (effect == null || ribbons.size() >= (priority ? cap : cap - 8)) return false;
        ribbons.add(effect);
        return true;
    }

    public static synchronized void renderRibbons(RibbonRenderer batch, ICamera camera) {
        batch.render(camera, ribbons, ribbonQuality);
    }
    private static final int MAX_POOLED = 4096;
    private static int maxParticles = 16000;
    private static int activeCount;
    private static volatile float emissionScale = 1f, maxRenderDistance;
    private static volatile boolean distanceLod;
    private static volatile int reserved;
    private static final ParticleView emissionView = new ParticleView();
    private static final Vector3f focus = new Vector3f();
    private static boolean cameraReady;

    public static void setEmissionScale(float value) { emissionScale = Math.max(0f, Math.min(1f, value)); }
    public static void setMaxRenderDistance(float value) { maxRenderDistance = Math.max(0f, value); }
    public static void setDistanceLodEnabled(boolean enabled) { distanceLod = enabled; }
    public static void setReservedParticles(int count) { reserved = Math.max(0, count); }

    /** Called before effect controllers emit. Measure LOD from the followed actor, independent of zoom. */
    public static void prepareEmission(Camera camera) {
        cameraReady = camera != null;
        if (!cameraReady) return;
        focus.set(camera.getLookatTarget() == null ? camera.getPosition() : camera.getLookatTarget().getPosition());
        if (distanceLod) emissionView.update(camera);
    }

    private static float distanceSquared(Vector3f p) {
        float x = p.x - focus.x, y = p.y - focus.y, z = p.z - focus.z;
        return x*x + y*y + z*z;
    }

    static boolean beyondRange(Particle p, float radius) {
        if (maxRenderDistance <= 0 || !cameraReady || (p.emitter != null && p.emitter.priority)) return false;
        float limit = maxRenderDistance + radius;
        return distanceSquared(p.getPosition()) > limit * limit;
    }

    static float rate(Emitter e, Vector3f center) {
        if (e.priority) return 1;
        if (!cameraReady) return emissionScale;
        float d = distanceSquared(center);
        if (maxRenderDistance > 0 && d > maxRenderDistance * maxRenderDistance) return 0;
        if (!distanceLod) return emissionScale;
        // Allow for jitter and ballistic travel. Moving attachments can override birth position.
        if (e.cullEmission) {
            float life = Math.abs(e.particleLife) + Math.abs(e.particleLifeError);
            float radius = Math.abs(e.scale) + Math.abs(e.scaleError) + 1f
                    + (e.locationError == null ? 0 : e.locationError.length())
                    + life * (Math.abs(e.speed) + Math.abs(e.speedError) + 10f * Math.abs(e.gravity) * life);
            if (!emissionView.visible(center, radius)) return 0;
        }
        return emissionScale * (d < 12*12 ? 1f : d < 26*26 ? .7f : .3f);
    }

    static synchronized Particle obtain() {
        return obtain(false);
    }

    static synchronized Particle obtain(boolean priority) {
        if (activeCount >= maxParticles - (priority ? 0 : Math.min(reserved, maxParticles / 4))) return null;
        Particle particle = pool.isEmpty() ? null : pool.remove(pool.size() - 1);
        if (particle == null) particle = new Particle();
        particle.pooled = true;
        return particle;
    }

    static synchronized void recycleUnused(Particle particle) {
        particle.release();
        if (particle.pooled && pool.size() < MAX_POOLED) pool.add(particle);
    }

    private static void release(Particle particle) {
        activeCount--;
        recycleUnused(particle);
    }

    public static synchronized void update(ICamera camera) {
        float dt = org.mini.g3d.core.DisplayManager.getFrameTimeSeconds();
        for (int i = ribbons.size()-1; i >= 0; i--) {
            if (!ribbons.get(i).update(dt)) {
                int last = ribbons.size()-1;
                if (last != i) ribbons.set(i, ribbons.get(last));
                ribbons.remove(last);
            }
        }
        Iterator<Map.Entry<ParticleTexture, List<Particle>>> batches = particles.entrySet().iterator();
        while (batches.hasNext()) {
            List<Particle> list = batches.next().getValue();
            int live = 0;
            for (int i = 0, size = list.size(); i < size; i++) {
                Particle particle = list.get(i);
                boolean remove = !particle.update(camera);
                for (int j = 0; !remove && j < removals.size(); j++) {
                    remove = removals.get(j).test(particle);
                }
                if (remove) {
                    release(particle);
                } else {
                    if (i != live) list.set(live, particle);
                    live++;
                }
            }
            // Remove only from the tail: no shifting even when a whole burst expires.
            for (int i = list.size() - 1; i >= live; i--) list.remove(i);
            if (list.isEmpty()) batches.remove();
        }
        removals.clear();
    }

    /** Clear scene ownership while keeping a small reusable pool for the next map. */
    public static synchronized void clear() {
        ribbons.clear();
        cameraReady = false;
        for (List<Particle> list : particles.values()) {
            for (Particle particle : list) release(particle);
        }
        particles.clear();
        removals.clear();
    }

    public static synchronized void cleanUp() {
        clear();
        pool.clear();
    }

    public static Map<ParticleTexture, List<Particle>> getParticles() { return particles; }
    public static synchronized int getActiveCount() { return activeCount; }
    public static synchronized int getPooledCount() { return pool.size(); }
    public static synchronized int getMaxParticles() { return maxParticles; }
    public static synchronized void setMaxParticles(int max) { maxParticles = Math.max(1, max); }

    public static synchronized void addParticle(Particle particle) {
        if (particle.registered) return;
        if (particle.getTexture() == null || activeCount >= maxParticles) {
            particle.release();
            return;
        }
        List<Particle> list = particles.get(particle.getTexture());
        if (list == null) {
            list = new ArrayList<>();
            particles.put(particle.getTexture(), list);
        }
        list.add(particle);
        particle.registered = true;
        activeCount++;
    }

    public static synchronized void removeParticle(Particle particle) {
        ParticleTexture texture = particle.getTexture();
        if (texture == null) return;
        List<Particle> list = particles.get(texture);
        if (list != null && list.remove(particle)) {
            release(particle);
            if (list.isEmpty()) particles.remove(texture);
        }
    }

    public static synchronized void removeParticleIf(Predicate<Particle> predicate) {
        if (predicate != null) removals.add(predicate);
    }
}
