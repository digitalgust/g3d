package org.mini.g3d.particles;

/** Render-thread effect. Return false from update to retire the effect. */
public interface RibbonEffect {
    boolean update(float seconds);
    void draw(RibbonRenderer batch, int quality);
}
