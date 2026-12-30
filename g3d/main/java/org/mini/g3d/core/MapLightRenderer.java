package org.mini.g3d.core;

import org.mini.g3d.core.util.G3dUtil;
import org.mini.g3d.core.vector.Vector3f;
import org.mini.g3d.terrain.Terrain;

import static org.mini.gl.GL.*;

/** Render-thread owner of the map textures. Slots 0..10 belong to terrain and materials. */
final class MapLightRenderer {
    private final int[] textures = new int[3];
    private final int[] vao = new int[1];
    private MapLighting settings;
    private Terrain terrain;
    private LightVolume volume;
    private StreakShader shader;
    private double time;

    void prepare(Scene scene) {
        MapLighting next = scene.getMapLighting();
        if (next != settings || terrain != scene.getTerrain()) {
            releaseVolume();
            settings = next;
            terrain = scene.getTerrain();
            time = 0;
        }
        float[] p = scene.mapLightParams;
        p[0] = p[1] = p[3] = p[11] = 0;
        if (settings == null || terrain == null || !scene.isPbrEnabled()) return;
        float night = scene.getDayAndNight().getNightFactor();
        float day = 1 - night;
        // Store the reduction so the all-zero inactive uniform keeps the original ambient.
        p[3] = 1f - clamp(day * settings.ambientDay + night * settings.ambientNight);
        if (settings.cloudShadowEnabled) p[0] = clamp(settings.cloudShadowStrength) * day;
        if (settings.sunShaftEnabled) p[11] = clamp(settings.sunShaftStrength) * day;
        if (settings.nightLights != null && settings.nightLights.length != 0 && volume == null) {
            volume = new LightVolume(settings.nightLights, terrain);
            if (volume.count > 0) {
                glActiveTexture(GL_TEXTURE14);
                upload(1, volume.radiance);
                glActiveTexture(GL_TEXTURE15);
                upload(2, volume.direction);
                volume.radiance = volume.direction = null;
            }
        }
        if (volume != null && volume.count > 0 && night > 0) {
            p[1] = night;
            p[8] = volume.minX;
            p[9] = volume.minZ;
            p[10] = volume.minY;
            p[12] = 1f / volume.sizeX;
            p[13] = 1f / volume.sizeZ;
            p[14] = 1f / volume.sizeY;
            p[15] = clamp(settings.lampColorStrength);
            glActiveTexture(GL_TEXTURE14);
            glBindTexture(GL_TEXTURE_3D, textures[1]);
            glActiveTexture(GL_TEXTURE15);
            glBindTexture(GL_TEXTURE_3D, textures[2]);
        }
        time += Math.min(0.25f, Math.max(0, DisplayManager.getFrameTimeSeconds()));
        if (p[0] > 0 || p[11] > 0) {
            p[2] = Math.max(0.0001f, settings.cloudScale);
            float[] speed = settings.cloudSpeed;
            p[4] = speed != null && speed.length > 0 ? (float)(speed[0] * time) : 0;
            p[5] = speed != null && speed.length > 1 ? (float)(speed[1] * time) : 0;
            if (settings.cloudOffset != null && settings.cloudOffset.length >= 2) {
                p[4] += settings.cloudOffset[0];
                p[5] += settings.cloudOffset[1];
            }
            Vector3f sun = scene.getSun().getPosition();
            p[6] = sun.x / Math.max(sun.y, 1);
            p[7] = sun.z / Math.max(sun.y, 1);
            glActiveTexture(GL_TEXTURE13);
            if (textures[0] == 0) {
                // One periodic slice of the existing fog noise, independent of the fog pass.
                byte[] noise = G3dUtil.loadFileFromJar("/org/mini/g3d/res/perlinnoise64.dat");
                createTexture(0, GL_TEXTURE_2D, GL_REPEAT);
                glTexImage2D(GL_TEXTURE_2D, 0, GL_R8, 64, 64, 0, GL_RED, GL_UNSIGNED_BYTE, noise, 0);
            }
            glBindTexture(GL_TEXTURE_2D, textures[0]);
        }
        glActiveTexture(GL_TEXTURE0);
    }

    private static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }

    private void createTexture(int index, int target, int wrap) {
        glGenTextures(1, textures, index);
        glBindTexture(target, textures[index]);
        glTexParameteri(target, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(target, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(target, GL_TEXTURE_WRAP_S, wrap);
        glTexParameteri(target, GL_TEXTURE_WRAP_T, wrap);
    }

    private void upload(int index, byte[] data) {
        createTexture(index, GL_TEXTURE_3D, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_R, GL_CLAMP_TO_EDGE);
        glTexImage3D(GL_TEXTURE_3D, 0, GL_RGBA8, volume.width, volume.depth, volume.height,
                0, GL_RGBA, GL_UNSIGNED_BYTE, data, 0);
    }

    // Without fog both types can share a single draw even at dusk.
    void render(Scene scene) {
        render(scene, true, true);
    }

    void renderShafts(Scene scene) {
        render(scene, true, false);
    }

    void renderHalos(Scene scene) {
        render(scene, false, true);
    }

    private void render(Scene scene, boolean shafts, boolean halos) {
        float[] p = scene.mapLightParams;
        int beams = shafts && p[11] > 0 ? 9 : 0;
        int lamps = halos && p[1] > 0 ? volume.glowCount : 0;
        if (beams + lamps == 0) return;
        if (shader == null) {
            shader = new StreakShader();
            glGenVertexArrays(1, vao, 0);
        }
        shader.start();
        shader.load(scene, beams, lamps, volume);
        glEnable(GL_DEPTH_TEST);
        glDepthMask(GL_FALSE);
        glDisable(GL_CULL_FACE);
        glEnable(GL_BLEND);
        glBlendEquation(GL_FUNC_ADD);
        glBlendFuncSeparate(GL_ONE, GL_ONE, GL_ZERO, GL_ONE);
        glBindVertexArray(vao[0]);
        glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, beams + lamps);
        glBindVertexArray(0);
        glDisable(GL_BLEND);
        glEnable(GL_CULL_FACE);
        glDepthMask(GL_TRUE);
        shader.stop();
    }

    private void releaseVolume() {
        if (textures[1] != 0) glDeleteTextures(2, textures, 1);
        textures[1] = textures[2] = 0;
        volume = null;
    }

    void cleanUp() {
        releaseVolume();
        if (textures[0] != 0) glDeleteTextures(1, textures, 0);
        textures[0] = 0;
        if (shader != null) {
            shader.cleanUp();
            glDeleteVertexArrays(1, vao, 0);
            shader = null;
        }
        terrain = null;
        settings = null;
    }

    private static final class StreakShader extends ShaderProgram {
        private int projection, view, anchor, camera, beams, positions, colors;
        StreakShader() {
            super("/org/mini/g3d/res/shader/mapLightVertex.glsl", "/org/mini/g3d/res/shader/mapLightFragment.glsl");
        }

        protected void bindAttributes() {}

        protected void getAllUniformLocations() {
            projection = getUniformLocation("projection");
            view = getUniformLocation("view");
            anchor = getUniformLocation("anchor");
            camera = getUniformLocation("camera");
            beams = getUniformLocation("beamCount");
            positions = getUniformLocation("lampPos[0]");
            colors = getUniformLocation("lampColor[0]");
        }

        void load(Scene scene, int n, int lamps, LightVolume volume) {
            Camera cam = scene.getCamera();
            loadMapLighting(scene);
            loadMatrix(projection, cam.getProjectionMatrix());
            loadMatrix(view, cam.getViewMatrix());
            loadVector(camera, cam.getPosition());
            loadVector(anchor, cam.getLookatTarget() == null ? cam.getPosition() : cam.getLookatTarget().getPosition());
            loadInt(beams, n);
            if (lamps > 0) {
                glUniform4fv(positions, lamps, volume.positions, 0);
                glUniform4fv(colors, lamps, volume.colors, 0);
            }
        }
    }
}
