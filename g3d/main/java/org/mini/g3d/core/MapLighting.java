package org.mini.g3d.core;

/** Optional per-map settings. Replace the settings object to rebake static lamps. */
public final class MapLighting {
    public boolean nightOnly;
    // Optional overrides for the application's day/night and player light controllers.
    public float[] daySunColor;
    public float[] dayFogColor;
    public PlayerLight playerLight;

    public static final class PlayerLight {
        public boolean enabled = true;
        public float[] color = {1f, 1f, 1f};
        public float intensity = 1f;
        public float height = 2.5f;
        public float radius = 9f;

        /** Configure an existing moving light. At the chosen radius its attenuation is 1/10. */
        public void applyTo(Light light) {
            float power = enabled ? Math.max(0, intensity) : 0;
            float r = Math.max(0.5f, radius);
            if (color != null && color.length == 3) {
                light.getColour().set(color[0] * power, color[1] * power, color[2] * power);
            } else {
                light.getColour().set(power, power, power);
            }
            light.getAttentuation().set(1, 0, 9 / (r * r));
        }
    }

    public float ambientDay = 1f;
    public float ambientNight = 1f;
    public boolean cloudShadowEnabled;
    public float cloudShadowStrength = 0.42f;
    public float cloudScale = 0.009f;
    public float[] cloudSpeed = {0.0016f, 0.0006f}; // texture repeats per second
    public float[] cloudOffset = {0f, 0f};
    public boolean sunShaftEnabled;
    public float sunShaftStrength = 0.16f;
    // 0 keeps the original material response, 1 preserves more of the light's hue.
    public float lampColorStrength = 1f;
    public Lamp[] nightLights;

    public static final class Lamp {
        public float x, z; // terrain grid coordinates
        public float height = 3f; // world units above terrain
        public float radius = 8f; // world units
        public float[] color = {1f, 0.55f, 0.2f};
        public float intensity = 1f;
        public float glow = 0.5f;
    }
}
