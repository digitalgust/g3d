package org.mini.g3d.entity;

import org.mini.g3d.core.ICamera;
import org.mini.g3d.core.Light;
import org.mini.g3d.core.ShaderProgram;
import org.mini.g3d.core.textures.SurfaceMaterials;
import org.mini.g3d.core.vector.Matrix4f;
import org.mini.g3d.core.vector.Vector2f;
import org.mini.g3d.core.vector.Vector3f;
import org.mini.g3d.core.vector.Vector4f;
import org.mini.gui.GToolkit;

import java.util.Iterator;
import java.util.List;

public class EntityShader extends ShaderProgram {

    public static final int MAX_LIGHTS = 4;

    private static final String VERTEX_FILE = "/org/mini/g3d/res/shader/entityVertex.glsl";
    private static final String FRAGMENT_FILE = "/org/mini/g3d/res/shader/entityFragment.glsl";

    private int location_projectionMatrix;
    private int location_viewMatrix;
    private int location_lightPosition[];
    private int location_lightColour[];
    private int location_attenuation[];
    private int location_shineDamper;
    private int location_reflectivity;
    private int location_useFakeLightning;
    private int location_skyColour;
    private int location_numberOfRows;
    private int location_transparencyDistance;
    private int location_transparentPass;
    private int location_material;
    private int location_tileParams;
    private int location_trimParams;
    private final Vector2f trimParams = new Vector2f();
    private final Vector3f tileParams = new Vector3f();
    private final Vector4f materialParams = new Vector4f();

    Vector3f defaultLightPosition = new Vector3f(0, 0, 0);
    Vector3f defaultLightColour = new Vector3f(0, 0, 0);
    Vector3f defaultLightAttenuation = new Vector3f(1, 0, 0);

    public EntityShader() {
        this(true);
    }

    EntityShader(boolean pbr) {
        super(VERTEX_FILE, FRAGMENT_FILE, LOAD_FROM_JAR, pbr ? "" : "#define LEGACY_SURFACE");
        start();
        loadInt(getUniformLocation("materialMap"), 1);
        stop();
    }

    protected String preProcessShader(String shader, int type) {
        return prepareSurfaceShader(shader);
    }

    public static String defineMaxLights(String shader) {
        return shader.replace("${MAX_LIGHT_DEFINE_IN_PROGRAM}",
                "\n#define MAX_LIGHT " + MAX_LIGHTS + "\n");
    }

    public static String prepareSurfaceShader(String shader) {
        shader = defineMaxLights(shader);
        if (shader.contains("//include surface.glsl")) {
            String surface = GToolkit.readFileFromJarAsString("/org/mini/g3d/res/shader/surface.glsl", "utf-8");
            String lighting = GToolkit.readFileFromJarAsString("/org/mini/g3d/res/shader/mapLighting.glsl", "utf-8");
            shader = shader.replace("//include surface.glsl", lighting + "\n" + surface);
        }
        return shader;
    }

    protected void bindAttributes() {
        super.bindAttribute(0, "position");
        super.bindAttribute(1, "textureCoordinates");
        super.bindAttribute(2, "normal");
        
        super.bindAttribute(3, "instancePosition");
        super.bindAttribute(4, "instanceRotation");
        super.bindAttribute(5, "instanceScale");
        super.bindAttribute(6, "instanceTextureOffset");
        super.bindAttribute(7, "instanceTransparency");
    }

    protected void getAllUniformLocations() {
        location_projectionMatrix = super.getUniformLocation("projectionMatrix");
        location_viewMatrix = super.getUniformLocation("viewMatrix");
        location_shineDamper = super.getUniformLocation("shineDamper");
        location_reflectivity = super.getUniformLocation("reflectivity");
        location_useFakeLightning = super.getUniformLocation("useFakeLighting");
        location_skyColour = super.getUniformLocation("skyColour");
        location_numberOfRows = super.getUniformLocation("numberOfRows");
        location_transparencyDistance = getUniformLocation("transparencyDistance");
        location_transparentPass = getUniformLocation("transparentPass");
        location_material = getUniformLocation("material");
        location_tileParams = getUniformLocation("tileParams");
        location_trimParams = getUniformLocation("trimParams");

        location_lightPosition = new int[MAX_LIGHTS];
        location_lightColour = new int[MAX_LIGHTS];
        location_attenuation = new int[MAX_LIGHTS];

        for (int i = 0; i < MAX_LIGHTS; i++) {
            location_lightPosition[i] = super.getUniformLocation("lightPosition[" + i + "]");
            location_lightColour[i] = super.getUniformLocation("lightColour[" + i + "]");
            location_attenuation[i] = super.getUniformLocation("attenuation[" + i + "]");
        }
    }

    public void loadMaterial(SurfaceMaterials.Layer layer, float nightFactor) {
        if (layer == null) {
            materialParams.set(0f, 0f, 0f, 0f);
        } else {
            boolean masked = layer.getTileRoughness() > 0f || layer.getTrimRoughness() > 0f;
            materialParams.set(layer.getRoughness(), layer.getMetallic(), layer.getEmissive(), masked ? 3f : 2f);
            if (masked) {
                tileParams.set(layer.getTileRoughness(), layer.getTileMetallic(), nightFactor);
                trimParams.set(layer.getTrimRoughness(), layer.getTrimMetallic());
                loadVector(location_tileParams, tileParams);
                loadVector2D(location_trimParams, trimParams);
            }
        }
        loadVector4f(location_material, materialParams);
    }

    public void loadNumberOfRows(int numberOfRows) {
        super.loadFloat(location_numberOfRows, numberOfRows);
    }

    public void loadTransparentPass(boolean transparent) {
        super.loadFloat(location_transparentPass, transparent ? 1f : 0f);
    }

    public void loadSkyColour(Vector3f fogColor) {
        super.loadVector(location_skyColour, fogColor);
    }

    public void loadShineVariables(float shineDamper, float reflectivity) {
        super.loadFloat(location_reflectivity, reflectivity);
        super.loadFloat(location_shineDamper, shineDamper);
    }

    public void loadLights(Iterator<Light> it) {
        for (int i = 0; i < MAX_LIGHTS; i++) {
            if (it.hasNext()) {
                Light light = it.next();
                super.loadVector(location_lightPosition[i], light.getPosition());
                super.loadVector(location_lightColour[i], light.getColour());
                super.loadVector(location_attenuation[i], light.getAttentuation());
            } else {
                super.loadVector(location_lightPosition[i], defaultLightPosition);
                super.loadVector(location_lightColour[i], defaultLightColour);
                super.loadVector(location_attenuation[i], defaultLightAttenuation);
            }
        }
    }

    public void loadProjectionMatrix(Matrix4f matrix) {
        super.loadMatrix(location_projectionMatrix, matrix);
    }

    public void loadViewMatrix(ICamera camera) {
        super.loadMatrix(location_viewMatrix, camera.getViewMatrix());
    }

    public void setLightning(float useFakeLightning) {
        super.loadFloat(location_useFakeLightning, useFakeLightning);
    }

    public void loadTransparencyDistance(float transparencyDistance) {
        super.loadFloat(location_transparencyDistance, transparencyDistance);
    }
}
