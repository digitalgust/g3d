/*
 * Copyright (c) 2020. Morgan Lewis <https://github.com/MESLewis>
 * This file is part of the SimpleGLTF2 project which is released under the MIT License.
 * See <https://github.com/MESLewis/SimpleGLTF2/blob/master/LICENSE> for more information
 */

package org.mini.g3d.animation.gltf2;


import org.mini.g3d.animation.gltf2.render.*;
import org.mini.g3d.animation.gltf2.loader.data.GLTFAccessor;
import org.mini.g3d.core.Light;
import org.mini.g3d.core.Scene;
import org.mini.g3d.shadowmap.ShadowMappingFrameBuffer;
import org.mini.g3d.entity.EntityShader;
import org.mini.g3d.core.vector.Matrix4f;
import org.mini.g3d.core.vector.Vector3f;
import org.mini.glwrap.GLUtil;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;

import static org.mini.gl.GL.*;

//Inspiration from shader.js and LWJGL3 book
public class AnimatedShader extends org.mini.g3d.core.ShaderProgram {
    //for drawElementsInstanced
    public static final int MAX_INSTANCED_SIZE = 100;
    // Adreno 610 动态索引 ivec2 数组时相邻实例会读到同一帧，改用完整的 ivec4。
    public static final int INSTANCE_FRAME_STRIDE = 4;


//    private Map<String, UniformData> uniforms = new HashMap<>();
//    private Map<String, Integer> attributes = new HashMap<>();

//    private List<String> unknownAttributes = new ArrayList<>();
//    private List<String> unknownUniforms = new ArrayList<>();


    int location_u_ViewProjectionMatrix;
    int[] location_u_ModelMatrix;
    int location_u_NormalMatrix;
    int location_u_Exposure;
    int location_u_Camera;
    private int sceneLightCount;
    private int sceneryMatrix, receiveShadow;
    private final int[] scenePosition = new int[EntityShader.MAX_LIGHTS];
    private final int[] sceneColour = new int[EntityShader.MAX_LIGHTS];
    private final int[] sceneAttenuation = new int[EntityShader.MAX_LIGHTS];
    int[] location_u_jointMatrix;
    int[] location_u_jointNormalMatrix;
    int location_u_jointMatrixTex;//using texture replace  u_jointMatrix
    int location_u_jointMatrixTexWidth;
    int location_instanceFrames;
    int location_u_morphWeights;
    int[] location_u_Lights;
    int[] location_u_MaterialProperties;
    int[] location_u_MaterialTextures;
    // 新增贴图拆分相关变量
    int location_u_TextureGridSize;
    //
    int[] location_attribute;
    public int location_a_Position;
    private int location_a_InstanceGlow;


    public AnimatedShader(int programID) {
        super(programID);
    }

    protected void getAllUniformLocations() {

    }

    public void getAllUniformLocations(RenderNode node, int lightCount) {

        //get location
        start();
        location_u_ViewProjectionMatrix = getUniformLocation("u_ViewProjectionMatrix");
        location_u_ModelMatrix = new int[MAX_INSTANCED_SIZE];
        for (int i = 0; i < MAX_INSTANCED_SIZE; i++) {
            location_u_ModelMatrix[i] = getUniformLocation("u_ModelMatrix[" + i + "]");
        }
        location_u_NormalMatrix = getUniformLocation("u_NormalMatrix");
        location_u_Exposure = getUniformLocation("u_Exposure");
        location_u_Camera = getUniformLocation("u_Camera");
        sceneLightCount = getUniformLocation("u_SceneLightCount");
        sceneryMatrix = getUniformLocation("u_SceneryMatrix");
        receiveShadow = getUniformLocation("u_ReceiveShadow");
        loadInt(getUniformLocation("u_SceneryDepth"), 12);
        for (int i = 0; i < scenePosition.length; i++) {
            scenePosition[i] = getUniformLocation("u_ScenePosition[" + i + "]");
            sceneColour[i] = getUniformLocation("u_SceneColour[" + i + "]");
            sceneAttenuation[i] = getUniformLocation("u_SceneAttenuation[" + i + "]");
        }
        location_u_morphWeights = getUniformLocation("u_morphWeights");
        // 获取新增的uniform变量位置
        location_u_TextureGridSize = getUniformLocation("u_TextureGridSize");
        location_instanceFrames = getUniformLocation("u_InstanceFrames[0]");
        //GLUtil.checkGlError("getAllUniformLocations 0 ");
        if (node instanceof RenderMeshPrimitive) {
            RenderMeshPrimitive rmp = (RenderMeshPrimitive) node;

            //此处很重要, 在setIndices 中创建了vao, 并随后在enableAttribute 中创建 vbo
            //否则,如果没有创建 vao,则创建vbo时会报错.
            boolean drawIndexed = rmp.getGltfMeshPrimitive().getIndicesAccessor() != null;
            if (drawIndexed) {
                GLDriver.setIndices(rmp.getGltfMeshPrimitive().getIndicesAccessor());
            }
            //
            int c = 0;
            location_attribute = new int[rmp.getGlAttributes().size()];
            for (Map.Entry<String, GLTFAccessor> entry : rmp.getGlAttributes().entrySet()) {
                String attributeName = entry.getKey();
                GLTFAccessor accessor = entry.getValue();


                int location = glGetAttribLocation(getProgramId(), GLUtil.toCstyleBytes(attributeName));
                location_attribute[c++] = location;
                if (location < 0) {
                    continue;
                }
                GLDriver.enableAttribute(location, accessor);
            }

            RenderMesh mesh = rmp.getMesh();
            if (mesh.getSkin() != null) {
                RenderSkin skin = mesh.getSkin();
                int size = skin.getJointMatrices().size();
                location_u_jointMatrix = new int[size];
                location_u_jointNormalMatrix = new int[size];
                for (int i = 0; i < size; i++) {
                    location_u_jointMatrix[i] = getUniformLocation("u_jointMatrix[" + i + "]");
                    location_u_jointNormalMatrix[i] = getUniformLocation("u_jointNormalMatrix[" + i + "]");
                }
                location_u_jointMatrixTex = getUniformLocation("u_jointMatrixTex");
                location_u_jointMatrixTexWidth = getUniformLocation("u_jointMatrixTexWidth");
            }

            //
            RenderMaterial material = rmp.getMaterial();
            Map<String, Object> map = material.getProperties();
            location_u_MaterialProperties = new int[map.size()];
            int i = 0;
            for (Map.Entry<String, Object> entry : map.entrySet()) {
                location_u_MaterialProperties[i] = getUniformLocation(entry.getKey());
                i++;
            }
            Map<String, RenderTexture> texs = material.getTexturesMap();
            location_u_MaterialTextures = new int[texs.size()];
            i = 0;
            for (Map.Entry<String, RenderTexture> entry : texs.entrySet()) {
                location_u_MaterialTextures[i++] = getUniformLocation(entry.getKey());
            }
        }
        //
        location_u_Lights = new int[lightCount];
        for (int i = 0; i < lightCount; i++) {
            location_u_Lights[i] = getUniformLocation("u_Lights[" + i + "]");
        }

        location_a_Position = glGetAttribLocation(getProgramId(), GLUtil.toCstyleBytes("a_Position"));
        location_a_InstanceGlow = glGetAttribLocation(getProgramId(), GLUtil.toCstyleBytes("a_InstanceGlow"));
        stop();
    }


    public void load_materialProperties(RenderMaterial material) {
        int i = 0;
        for (Map.Entry<String, Object> entry : material.getProperties().entrySet()) {
            loadUniform(location_u_MaterialProperties[i++], entry.getValue());
        }
    }

    // Zero lights selects the original unlit preview and the low quality path.
    public boolean loadSceneLights(Scene scene) {
        return loadSceneLights(scene, null);
    }

    public boolean loadSceneLights(Scene scene, ShadowMappingFrameBuffer scenery) {
        loadMapLighting(scene);
        int count = 0;
        if (scene != null && scene.isPbrEnabled()) {
            for (Light light : scene.getLights()) {
                if (count == scenePosition.length) break;
                loadVector(scenePosition[count], light.getPosition());
                loadVector(sceneColour[count], light.getColour());
                loadVector(sceneAttenuation[count], light.getAttentuation());
                count++;
            }
        }
        boolean receive = count > 0 && scenery != null;
        loadInt(receiveShadow, receive ? 1 : 0);
        if (receive) {
            loadMatrix(sceneryMatrix, scenery.getDepthBiasMVP());
            glActiveTexture(GL_TEXTURE12);
            glBindTexture(GL_TEXTURE_2D, scenery.getShadowMappingTexture());
        }
        loadInt(sceneLightCount, count);
        return count > 0;
    }

    public void load_materialTextures(RenderMaterial material) {
        load_materialTextures(material, true);
    }

    public void load_materialTextures(RenderMaterial material, boolean pbr) {
        int i = 0;
        for (Map.Entry<String, RenderTexture> entry : material.getTexturesMap().entrySet()) {
            int location = location_u_MaterialTextures[i++];
            // Keep texture unit indices stable, including the joint animation texture.
            if (!pbr && ("u_MetallicRoughnessSampler".equals(entry.getKey())
                    || "u_NormalSampler".equals(entry.getKey()))) continue;
            loadInt(location, i);
            glActiveTexture(GL_TEXTURE0 + i);
            entry.getValue().bindTexture();
        }
    }

    public void loadJointKFTextures(int slot, int jointTex) {
        glActiveTexture(GL_TEXTURE0 + slot);
        glBindTexture(GL_TEXTURE_2D, jointTex);
    }

    public void load_u_ViewProjectionMatrix(Matrix4f pm) {
        super.loadMatrix(location_u_ViewProjectionMatrix, pm);
    }

    public void load_u_ModelMatrix(Matrix4f[] pms) {
        load_u_ModelMatrix(pms, Math.min(pms.length, MAX_INSTANCED_SIZE));
    }

    public void load_u_ModelMatrix(Matrix4f[] pms, int count) {
        for (int i = 0; i < count; i++) {
            super.loadMatrix(location_u_ModelMatrix[i], pms[i]);
        }
    }

    public void load_u_NormalMatrix(Matrix4f pm) {
        super.loadMatrix(location_u_NormalMatrix, pm);
    }

    public void load_u_Exposure(float pm) {
        super.loadFloat(location_u_Exposure, pm);
    }

    public void load_u_Camera(Vector3f pm) {
        super.loadVector(location_u_Camera, pm);
    }

    public void load_u_morphWeights(float[] pm) {
        super.loadFloatArr(location_u_morphWeights, pm);
    }

    public void load_u_jointMatrixTex(int tex) {
        super.loadUniform(location_u_jointMatrixTex, tex);
    }

    public void load_u_jointMatrixTexWidth(int texW) {
        super.loadUniform(location_u_jointMatrixTexWidth, texW);
    }

    public void loadInstanceFrames(int[] frames, int count) {
        if (count < 0 || count > MAX_INSTANCED_SIZE || frames.length < count * INSTANCE_FRAME_STRIDE) {
            throw new IllegalArgumentException("Invalid instance frame buffer size");
        }
        glUniform4iv(location_instanceFrames, count, frames, 0);
    }

    public void load_u_TextureGridSize(int gridSize) {
        super.loadInt(location_u_TextureGridSize, gridSize);
    }


    public void load_u_jointMatrices(List<Matrix4f> list) {
        for (int i = 0, imax = list.size(); i < imax; i++) {
            Matrix4f pm = list.get(i);
            super.loadMatrix(location_u_jointMatrix[i], pm);
        }
    }

    public void load_u_jointNormalMatrices(List<Matrix4f> list) {
        for (int i = 0, imax = list.size(); i < imax; i++) {
            Matrix4f pm = list.get(i);
            super.loadMatrix(location_u_jointNormalMatrix[i], pm);
        }
    }

    public void load_u_Lights(List<RenderLight> list) {
        Field[] fields = UniformLight.class.getDeclaredFields();

        for (int i = 0; i < list.size(); ) {
            RenderLight rlight = list.get(i);
            for (int j = 0; j < fields.length; j++) {
                Field field = fields[j];
                String uniformName = "u_Lights[" + i + "]." + field.getName();
                try {
                    //setUniform(uniformName, field.get(rlight.getUniformLight()));
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
            i++;
        }
    }

    protected void bindAttributes() {
    }

    public void bindInstanceGlow(List<RenderMeshPrimitive> instances) {
        GLDriver.bindInstanceGlow(location_a_InstanceGlow, instances);
    }

    public int bindAttributes(Map<String, GLTFAccessor> getGlAttribute) {
        int vertCount = getGlAttribute.get("a_Position").getCount();
        int i = 0;
        for (GLTFAccessor accessor : getGlAttribute.values()) {
            int location = location_attribute[i++];

            if (location < 0) {
                continue;
            }
            GLDriver.enableAttribute(location, accessor);
        }
        return vertCount;
    }


    public void unbindAttributes() {
        if (location_a_InstanceGlow >= 0) {
            glVertexAttribDivisor(location_a_InstanceGlow, 0);
            glDisableVertexAttribArray(location_a_InstanceGlow);
        }
        int i = 0;
        for (; i < location_attribute.length; i++) {
            int location = location_attribute[i];
            if (location < 0) {
                continue;
            }
            glDisableVertexAttribArray(location);
            //GLUtil.checkGlError("drawRenderObject 10");
        }
    }
}
