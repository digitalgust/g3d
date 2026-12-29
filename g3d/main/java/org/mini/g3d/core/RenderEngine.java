package org.mini.g3d.core;

import org.mini.g3d.animation.gltf2.GLDriver;
import org.mini.g3d.particles.ParticleMaster;
import org.mini.g3d.particles.EffectMaster;
import org.mini.g3d.shadowmap.ShadowMappingFrameBuffer;
import org.mini.g3d.water.WaterFrameBuffers;
import org.mini.glwrap.GLUtil;
import org.mini.gui.GForm;
import org.mini.gui.callback.GCmd;

import static org.mini.gl.GL.*;
import static org.mini.gl.GL.glClearColor;

public class RenderEngine {

    MasterRenderer masterRenderer;

    MainFrameBuffer mainFbo;
    private float renderScale = 2f;
    private int logicalWidth, logicalHeight;
    ShadowMappingFrameBuffer shadowMappingFbo;
    WaterFrameBuffers waterFbos;

    public void renderScene(Scene scene) {
        DisplayManager.updateDisplay();

        synchronized (scene.getLock()) {
            masterRenderer.render(scene);
        }
    }

    public void clearMainFbo() {
        if (masterRenderer != null) {
            mainFbo.begin();
            {
                glEnable(GL_DEPTH_TEST);
                glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
                glClearColor(0, 0, 0, 1);
            }
            mainFbo.end();
        }
    }

    public void gl_init(float w, float h) {

        logicalWidth = (int) w;
        logicalHeight = (int) h;
        DisplayManager.createDisplay(logicalWidth, logicalHeight);
        int smSize = 2048;
        shadowMappingFbo = new ShadowMappingFrameBuffer(smSize, smSize);
        shadowMappingFbo.gl_init();
        GLUtil.checkGlError("Game glinit 0.3");

        mainFbo = new MainFrameBuffer(logicalWidth, logicalHeight, renderScale);
        mainFbo.gl_init();
        GLUtil.checkGlError("Game glinit 0.5");

        waterFbos = new WaterFrameBuffers();
        GLUtil.checkGlError("Game glinit 0.8");

        masterRenderer = new MasterRenderer(mainFbo, shadowMappingFbo, waterFbos);
    }

    /** Call on the GL thread between frames. Camera and picking stay in logical coordinates. */
    public boolean setRenderScale(float scale) {
        if (!(scale > 0f) || Float.isInfinite(scale)) throw new IllegalArgumentException("Invalid render scale");
        if (renderScale == scale) return false;
        if (mainFbo != null) resizeMainBuffer(logicalWidth, logicalHeight, scale);
        renderScale = scale;
        return mainFbo != null;
    }

    public void onScreenReSize(int w, int h) {
        if (mainFbo == null || w <= 0 || h <= 0) return;
        resizeMainBuffer(w, h, renderScale);
        logicalWidth = w;
        logicalHeight = h;
        DisplayManager.createDisplay(w, h);
    }

    private void resizeMainBuffer(int w, int h, float scale) {
        int[] previous = new int[1];
        glGetIntegerv(GL_FRAMEBUFFER_BINDING, previous, 0);
        try {
            MainFrameBuffer next = new MainFrameBuffer(w, h, scale);
            next.gl_init();
            MainFrameBuffer old = mainFbo;
            mainFbo = next;
            masterRenderer.mainFbo = next;
            old.delete();
        } finally {
            glBindFramebuffer(GL_FRAMEBUFFER, previous[0]);
        }
    }

    private boolean cleanedUp = false;

    @Override
    protected void finalize() {
        GForm.addCmd(new GCmd(() -> {
            cleanUp();
        }));

    }
    public void cleanUp() {
        // 防止显式 cleanUp 与 GC 触发的 finalize 重复执行，
        // 否则会重复 delete 子对象的 GL 句柄（含已被驱动复用的 id）。
        if (cleanedUp) {
            return;
        }
        cleanedUp = true;
        if (masterRenderer != null) {
            masterRenderer.cleanUp();
        }
        if (waterFbos != null) {
            waterFbos.cleanUp();
        }
        if (mainFbo != null) {
            mainFbo.delete();
        }
        if (shadowMappingFbo != null) {
            shadowMappingFbo.delete();
        }
        EffectMaster.cleanUp();
        ParticleMaster.cleanUp();
        GLDriver.cleanUp();
        DisplayManager.closeDisplay();
    }


    public MainFrameBuffer getMainFbo() {
        return mainFbo;
    }

    public MasterRenderer getMasterRenderer() {
        return masterRenderer;
    }

    public ShadowMappingFrameBuffer getShadowMappingFbo() {
        return shadowMappingFbo;
    }
}
