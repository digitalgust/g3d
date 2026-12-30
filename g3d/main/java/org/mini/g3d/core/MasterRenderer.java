package org.mini.g3d.core;

import org.mini.g3d.animation.AnimatedModelRenderer;
import org.mini.g3d.entity.EntityRenderer;
import org.mini.g3d.fog.VolumetricFogRenderer;
import org.mini.g3d.gui.GuiRenderer;
import org.mini.g3d.particles.ParticleMaster;
import org.mini.g3d.particles.RibbonRenderer;
import org.mini.g3d.particles.ParticleRenderer;
import org.mini.g3d.shadowmap.ShadowMappingFrameBuffer;
import org.mini.g3d.shadowmap.ShadowMappingRenderer;
import org.mini.g3d.shadowmap.CharacterShadows;
import org.mini.g3d.skybox.SkyboxRenderer;
import org.mini.g3d.terrain.TerrainRenderer;
import org.mini.g3d.water.WaterFrameBuffers;
import org.mini.g3d.water.WaterRenderer;
import org.mini.glwrap.GLUtil;

import static org.mini.gl.GL.*;

public class MasterRenderer extends AbstractRenderer {

    MainFrameBuffer mainFbo;
    ShadowMappingFrameBuffer shadowMappingFbo;
    WaterFrameBuffers waterFbos;

    private ShadowMappingRenderer shadowMappingRenderer;
    private final CharacterShadows characterShadows = new CharacterShadows();
    private EntityRenderer enitiyRenderer;
    private TerrainRenderer terrainRenderer;
    private AnimatedModelRenderer animatedModelRenderer;
    private SkyboxRenderer skyboxRenderer;
    private WaterRenderer waterRenderer;
    private GuiRenderer guiRenderer;
    private ParticleRenderer particleRenderer;
    private final RibbonRenderer ribbons = new RibbonRenderer();
    private VolumetricFogRenderer fogRenderer;
    private final MapLightRenderer mapLights = new MapLightRenderer();

    public MasterRenderer(MainFrameBuffer mainFbo, ShadowMappingFrameBuffer shadowMappingFbo, WaterFrameBuffers waterFrameBuffers) {
        this.mainFbo = mainFbo;
        this.shadowMappingFbo = shadowMappingFbo;
        this.waterFbos = waterFrameBuffers;

        shadowMappingRenderer = new ShadowMappingRenderer(shadowMappingFbo);
        enitiyRenderer = new EntityRenderer();
        GLUtil.checkGlError(this.getClass().getCanonicalName() + "init EntityRenderer");
        terrainRenderer = new TerrainRenderer(shadowMappingFbo);
        GLUtil.checkGlError(this.getClass().getCanonicalName() + "init TerrainRenderer");
        animatedModelRenderer = new AnimatedModelRenderer();
        GLUtil.checkGlError(this.getClass().getCanonicalName() + "init AnimatedModelRenderer");
        skyboxRenderer = new SkyboxRenderer();
        GLUtil.checkGlError(this.getClass().getCanonicalName() + "init SkyboxRenderer");
        waterRenderer = new WaterRenderer(waterFbos);
        GLUtil.checkGlError(this.getClass().getCanonicalName() + "init WaterRenderer");
        guiRenderer = new GuiRenderer();
        GLUtil.checkGlError(this.getClass().getCanonicalName() + "init GuiRenderer");
        particleRenderer = new ParticleRenderer();
        GLUtil.checkGlError(this.getClass().getCanonicalName() + "init ParticleRenderer");
        fogRenderer = null;  // 将在第一次渲染时初始化
        GLUtil.checkGlError(this.getClass().getCanonicalName() + "init FogRenderer");
    }

    public void render(Scene scene) {
        mapLights.prepare(scene);
        renderShadowPass(scene);
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + "renderShadowPass");

        // #region debug-point B: GL_CLIP_DISTANCE0 is not available on Harmony GL ES.
        // The current shaders do not write gl_ClipDistance, so enabling this capability
        // is both ineffective and the first confirmed source of GL_INVALID_ENUM (1280).
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + "before renderWaterRefractionPass");
        // #endregion
        renderWaterRefractionPass(scene);
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + "renderWaterRefractionPass");
        renderWaterReflectionPass(scene);
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + "renderWaterReflectionPass");

        renderMainPass(scene);
    }

    private void renderMainPass(Scene scene) {
        // #region debug-point D/E: dense per-step checks for main pass
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + "before mainFbo.begin");
        mainFbo.begin();
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + "after mainFbo.begin");
        prepare();
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + "after renderMainPass prepare");
        enableCulling();
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + "after renderMainPass enableCulling");

        // 先渲染背景与不透明基础内容
        // 天空盒必须先于地形: 地形侧边渐隐带靠alpha混合溶入天空, 后画会混到清屏色上
        // #region debug-point E: detect whether an earlier pass already left a pending GL error
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + "before renderMainPass skyboxRenderer");
        // #endregion
        skyboxRenderer.render(scene);
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + " renderMainPass skyboxRenderer");

        terrainRenderer.render(scene);
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + "renderMainPass terrainRenderer");

        waterRenderer.render(scene.getWaters(), scene.getCamera(), scene.getSun().getDirection());
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + " renderMainPass waterRenderer");

        // Opaque entities populate depth before animated characters and translucent effects.
        enitiyRenderer.renderOpaque(scene);
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + "renderMainPass enitiyRenderer");

        // 渲染动画模型
        animatedModelRenderer.render(scene.getCamera(), scene.getAnimatedModelsIterator(), scene,
                scene.getTerrain() == null ? null : shadowMappingFbo);
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + "renderMainPass animatedModelRenderer");

        // 体积雾放在粒子之前: 粒子(技能特效/飘血数字)不写深度, 若先画粒子后画雾,
        // 雾按深度判断会把特效像素背后的天空当云海, 整片云画到特效上, 叠云部分被洗白
        // 包级总开关优先于用户设置和地图配置。关闭时不创建renderer，
        // 因而不会编译雾效/拷贝shader、上传3D噪声纹理或分配雾效FBO。
        if (DisplayManager.isVolumetricFogEnabled() && scene.isVolumetricFog() && scene.isMapVolumetricFog()) {
            mapLights.renderShafts(scene);
            // 在主帧缓冲begin/end之间渲染体积雾效
            if (fogRenderer == null) {
                fogRenderer = new VolumetricFogRenderer(scene.getCamera().getProjectionMatrix());
//                GLUtil.checkGlError(this.getClass().getCanonicalName() + "after create fogRenderer");
            }
            // 雾色跟随场景雾色(昼夜系统每帧在更新它), 云海范围和浓度来自地图配置
            fogRenderer.setFogColor(scene.getFogColor());
            fogRenderer.setFogDensity(scene.getFogDensity());
            float[] area = scene.getFogArea();
            fogRenderer.setFogArea(area[0], area[1], area[2], area[3]);
            fogRenderer.setFogEdgeFade(scene.getFogEdgeFade());
            fogRenderer.setFogHeight(scene.getFogHeight());
            fogRenderer.setFogDepthFade(scene.getFogDepthFade());
            fogRenderer.render(scene, mainFbo);
//            GLUtil.checkGlError(this.getClass().getCanonicalName() + " renderMainPass fogRenderer");
            // 光晕不写深度，若先画，盆口上方的光会被背景云海覆盖。保留场景深度测试。
            mapLights.renderHalos(scene);
        } else {
            mapLights.render(scene);
        }

        // Transparent entities need the terrain AND characters behind them already drawn.
        enitiyRenderer.renderTransparent(scene);

        // 粒子（本身包含混合控制）
        synchronized (ParticleMaster.class) {
            ParticleMaster.renderRibbons(ribbons, scene.getCamera());
            particleRenderer.render(ParticleMaster.getParticles(), scene);
        }
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + " renderMainPass particleRenderer");

        guiRenderer.render(scene.getGuis());
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + " renderMainPass guiRenderer");

//        GLUtil.checkGlError(this.getClass().getCanonicalName() + "before mainFbo.end");
        mainFbo.end();
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + "after mainFbo.end");
        // #endregion
    }

    private void renderShadowPass(Scene scene) {
        if (scene.getTerrain() == null) return;

        scene.setShadowRender(true);
        try {
            boolean pbr = scene.isPbrEnabled();
            shadowMappingFbo.begin();
            try {
                shadowMappingRenderer.render(scene);
                if (!pbr) characterShadows.renderProxies(scene, shadowMappingRenderer);
            } finally {
                shadowMappingFbo.end();
            }
            terrainRenderer.setCharacterMap(pbr
                    ? characterShadows.render(scene, shadowMappingRenderer, animatedModelRenderer) : null);
        } finally {
            scene.setShadowRender(false);
        }
    }

    private void renderWaterRefractionPass(Scene scene) {
        if (scene.getWaters().isEmpty()) return;

        // #region debug-point A/C: narrow the first failing call inside the refraction pass
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + "enter renderWaterRefractionPass");
        waterFbos.bindRefractionFrameBuffer();
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + "after bindRefractionFrameBuffer");
        prepare();
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + "after prepare renderWaterRefractionPass");
        enableCulling();
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + "after enableCulling renderWaterRefractionPass");
        terrainRenderer.render(scene, false);
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + "after terrainRenderer renderWaterRefractionPass");
        waterFbos.unbindCurrentFrameBuffer();
//        GLUtil.checkGlError(this.getClass().getCanonicalName() + "after unbindCurrentFrameBuffer");
        // #endregion
    }

    private void renderWaterReflectionPass(Scene scene) {
        if (scene.getWaters().isEmpty()) return;

        waterFbos.bindReflectionFrameBuffer();
        prepare();
        scene.getCamera().reflect(scene.getWaters().get(0).getHeight());
        //天空盒先画, 地形侧边渐隐带在反射中也要混合到天空上
        skyboxRenderer.render(scene);
        enitiyRenderer.renderOpaque(scene);
        terrainRenderer.render(scene, false);
        enitiyRenderer.renderTransparent(scene);
        waterFbos.unbindCurrentFrameBuffer();
        scene.getCamera().reflect(scene.getWaters().get(0).getHeight());
    }

    public void cleanUp() {
        GLUtil.checkGlError("err");
        mapLights.cleanUp();
        characterShadows.cleanUp();
        shadowMappingRenderer.cleanUp();
        GLUtil.checkGlError("err");
        enitiyRenderer.cleanUp();
        GLUtil.checkGlError("err");
        terrainRenderer.cleanUp();
        GLUtil.checkGlError("err");
        animatedModelRenderer.cleanUp();
        GLUtil.checkGlError("err");
        skyboxRenderer.cleanUp();
        GLUtil.checkGlError("err");
        waterRenderer.cleanUp();
        GLUtil.checkGlError("err");
        guiRenderer.cleanUp();
        GLUtil.checkGlError("err");
        particleRenderer.cleanUp();
        ribbons.cleanUp();
        GLUtil.checkGlError("err");
        if (fogRenderer != null) {
            fogRenderer.cleanUp();
            GLUtil.checkGlError("err");
        }
    }

    void prepare() {
        glEnable(GL_DEPTH_TEST);
        glClearColor(0, 0, 0, 0);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
    }

    public void resetShadowMap() {
        shadowMappingRenderer.reset();
    }
}
