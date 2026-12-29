package org.mini.g3d.terrain;

import org.mini.g3d.core.AbstractRenderer;
import org.mini.g3d.core.MainFrameBuffer;
import org.mini.g3d.core.Scene;
import org.mini.g3d.core.models.RawModel;
import org.mini.g3d.core.util.G3dUtil;
import org.mini.g3d.core.vector.Matrix4f;
import org.mini.g3d.core.vector.Vector3f;
import org.mini.g3d.core.vector.Vector4f;
import org.mini.g3d.entity.Entity;
import org.mini.g3d.shadowmap.ShadowMappingFrameBuffer;

import static org.mini.gl.GL.*;

public class TerrainRenderer extends AbstractRenderer {

    private final TerrainShader materialShader = new TerrainShader();
    private final TerrainShader legacyShader = new TerrainShader("#define LEGACY_SURFACE");
    private final TerrainShader packedShader = new TerrainShader("#define PACKED_TERRAIN");
    private TerrainShader shader;

    ShadowMappingFrameBuffer shadowMappingFbo;
    private ShadowMappingFrameBuffer characterMap;

    public void setCharacterMap(ShadowMappingFrameBuffer map) {
        characterMap = map;
    }

    Matrix4f defaultDepthBiasMVP = new Matrix4f();
    Matrix4f cachedTransform = new Matrix4f();
    private final Vector4f cutawayTarget = new Vector4f();
    private final Vector4f cutawaySettings = new Vector4f();
    private final Vector4f targetView = new Vector4f();

    /**
     * 带阴影渲染, 可以为空
     *
     * @param shadowMappingFbo
     */
    public TerrainRenderer(ShadowMappingFrameBuffer shadowMappingFbo) {

        this.shadowMappingFbo = shadowMappingFbo;
        connectTextures(materialShader);
        connectTextures(legacyShader);
        connectTextures(packedShader);
    }

    private void connectTextures(TerrainShader shader) {
        shader.start();
        shader.connectTextureUnits();
        shader.stop();
    }

    public void render(Scene scene) {
        render(scene, true);
    }

    public void render(Scene scene, boolean mainPass) {
        if (scene.getTerrain() == null) return;

        boolean pbr = scene.isPbrEnabled();
        Terrain terrain = scene.getTerrain();
        if (!pbr) shader = legacyShader;
        else shader = terrain.getTexturePack().usePackedShader() ? packedShader : materialShader;
        shader.start();
        if (pbr) shader.loadMapLighting(scene);
        if (pbr && characterMap != null) {
            glActiveTexture(GL_TEXTURE5);
            glBindTexture(GL_TEXTURE_2D, characterMap.getShadowMappingTexture());
            shader.loadCharacterShadow(characterMap.getDepthBiasMVP(), 0.35f + 0.17f * scene.getDayAndNight().getNightFactor());
        } else if (pbr) {
            shader.loadCharacterShadow(null, 0f);
        }
        shader.loadSkyColour(scene.getFogColor());
        shader.loadLights(scene.getLightIterator());
        shader.loadViewMatrix(scene.getCamera());
        Matrix4f projectionMatrix = scene.getCamera().getProjectionMatrix();
        shader.loadProjectionMatrix(projectionMatrix);
        shader.loadTransparencyDistance(scene.getCamera().getDistanceFromTarget() - 1f);
        Entity target = scene.getCamera().getLookatTarget();
        boolean cutaway = mainPass && scene.isTerrainCutaway() && target != null;
        cutawaySettings.set(cutaway ? 1f : 0f, 0.35f, 1.5f, scene.getTerrainCutawayOpacity());
        cutawayTarget.set(0f, 0f, 0f, 0f);
        if (cutaway) {
            Vector3f feet = target.getPosition();
            cutawayTarget.set(feet.x, feet.y, feet.z, 1f);
            Matrix4f.transform(scene.getCamera().getViewMatrix(), cutawayTarget, targetView);
            // 默认只点透主角前方的地形；正 range 仅用于场景显式配置的后方扩展。
            cutawayTarget.w = -targetView.z + scene.getTerrainCutawayRange();
        }
        shader.loadCutaway(cutawayTarget, cutawaySettings);


        prepareTerrain(terrain, pbr);
        loadModelMatrix(terrain);
        loadDepthBiasMPVMatrix(terrain);

        RawModel model = terrain.getModel();
        //整块不透明绘制, 裙边的渐隐带在shader里用多级点透(discard)实现:
        //保留的片元不透明且写深度, 不再需要alpha混合与关深度写, 避免深度缓冲被半透明带污染
        glDrawElements(GL_TRIANGLES, model.getVertexCount(), GL_UNSIGNED_INT, null, 0);
        MainFrameBuffer.triangles += model.getVertexCount();
        unbindTexturedModel();
        //}

        shader.stop();
    }

    private void prepareTerrain(Terrain terrain, boolean enabled) {
        RawModel rawModel = terrain.getModel();

        glBindVertexArray(rawModel.getVaoID());
        glEnableVertexAttribArray(0);
        glEnableVertexAttribArray(1);
        glEnableVertexAttribArray(2);
        glEnableVertexAttribArray(3);

        bindTextures(terrain, enabled);
        shader.loadShineVariables(1, 0);
    }

    private void bindTextures(Terrain terrain, boolean enabled) {
        TerrainTexturePack texturePack = terrain.getTexturePack();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texturePack.getBackgroundTexture().getTextureID());
        glActiveTexture(GL_TEXTURE1);
        glBindTexture(GL_TEXTURE_2D, texturePack.getrTexture().getTextureID());
        glActiveTexture(GL_TEXTURE2);
        glBindTexture(GL_TEXTURE_2D, texturePack.getgTexture().getTextureID());
        glActiveTexture(GL_TEXTURE3);
        glBindTexture(GL_TEXTURE_2D, texturePack.getbTexture().getTextureID());
        glActiveTexture(GL_TEXTURE4);
        glBindTexture(GL_TEXTURE_2D, terrain.getBlendMap().getTextureID());
        if (shadowMappingFbo != null) {
            glActiveTexture(GL_TEXTURE6);
            glBindTexture(GL_TEXTURE_2D, shadowMappingFbo.getShadowMappingTexture());
        }

        if (!enabled) {
            glActiveTexture(GL_TEXTURE0);
            return;
        }
        shader.loadMaterialSettings(texturePack, true);
        bindLayer(0, texturePack.getBackgroundTexture(), texturePack);
        bindLayer(1, texturePack.getrTexture(), texturePack);
        bindLayer(2, texturePack.getgTexture(), texturePack);
        bindLayer(3, texturePack.getbTexture(), texturePack);
        glActiveTexture(GL_TEXTURE0);
    }

    private void bindLayer(int index, TerrainTexture texture, TerrainTexturePack pack) {
        // Packed maps still supply roughness and AO when the normal strength is zero.
        boolean sample = texture.getNormalMapID() != 0 && (pack.getNormalStrength() > 0f
                || (pack.isBrdfEnabled() && texture.isPacked()));
        if (sample) {
            glActiveTexture(GL_TEXTURE7 + index);
            glBindTexture(GL_TEXTURE_2D, texture.getNormalMapID());
        }
        shader.loadLayer(index, texture, sample);
    }

    @Override
    public void cleanUp() {
        materialShader.cleanUp();
        legacyShader.cleanUp();
        packedShader.cleanUp();
    }

    private void unbindTexturedModel() {
        glDisableVertexAttribArray(0);
        glDisableVertexAttribArray(1);
        glDisableVertexAttribArray(2);
        glDisableVertexAttribArray(3);
        glBindVertexArray(0);
    }

    private void loadModelMatrix(Terrain terrain) {
        Matrix4f transformationMatrix = G3dUtil.createTransformationMatrix(new Vector3f(0, 0, 0), 0, 0, 0, 1, cachedTransform);
        shader.loadTransformationMatrix(transformationMatrix);
    }

    private void loadDepthBiasMPVMatrix(Terrain terrain) {
        shader.loadDepthBiasMVPMatrix(shadowMappingFbo == null ? defaultDepthBiasMVP : shadowMappingFbo.getDepthBiasMVP());
    }

}
