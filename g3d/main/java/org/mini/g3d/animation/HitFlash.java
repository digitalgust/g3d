package org.mini.g3d.animation;

/** One pulse per target. No per-hit allocation, no queue and no animation changes. */
public final class HitFlash {
    public enum Profile {
        NORMAL(150, 650), ELITE(200, 550), BOSS(280, 400);

        final int intervalMs, peak;
        Profile(int intervalMs, int peak) {
            this.intervalMs = intervalMs;
            this.peak = peak;
        }
    }

    private static final int NORMAL_MS = 120, CRITICAL_MS = 200, REST_MS = 30;
    private final Profile profile;
    // Publish start time and critical bit together to all mesh primitives.
    private volatile long pulse = -1;

    public HitFlash(Profile profile) {
        this.profile = profile;
    }

    public void trigger(boolean critical) {
        // RenderEngine advances the frame clock only after game updates.
        trigger(System.currentTimeMillis(), critical);
    }

    /** Explicit frame clock for replay. Only a fresh pulse returns true. */
    public synchronized boolean trigger(long nowMs, boolean critical) {
        long state = pulse;
        if (state != -1) {
            long age = nowMs - (state >>> 1);
            boolean wasCritical = (state & 1) != 0;
            int duration = wasCritical ? CRITICAL_MS : NORMAL_MS;
            if (age >= 0 && age < Math.max(profile.intervalMs, duration + REST_MS)) {
                // Upgrade once, without moving the original start or reviving a faded pulse.
                if (critical && !wasCritical && age < NORMAL_MS) pulse = state | 1;
                return false;
            }
        }
        pulse = (nowMs << 1) | (critical ? 1 : 0);
        return true;
    }

    public synchronized void clear() { pulse = -1; }

    /** Signed thousandths: negative for a critical hit, zero at rest. */
    public int sample(long nowMs) {
        long state = pulse;
        if (state == -1) return 0;
        long age = nowMs - (state >>> 1);
        boolean critical = (state & 1) != 0;
        int duration = critical ? CRITICAL_MS : NORMAL_MS;
        if (age < 0 || age >= duration) return 0;
        float fade = Math.min(1f, (duration - age) / (duration - 20f));
        int amount = (int)(profile.peak * fade * fade * (critical ? 1f : .78f));
        return critical ? -amount : amount;
    }

    boolean edgeFocus() { return profile == Profile.BOSS; }
}
