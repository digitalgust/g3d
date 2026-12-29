package org.mini.g3d.terrain;

import org.mini.g3d.core.util.Loader;

public class TerrainTexture {

    private final int textureID;
    private final int normalMapID;
    private final boolean packed;
    private final TerrainMaterials.Layer material;

    public TerrainTexture(int textureID) {
        this(textureID, 0);
    }

    public TerrainTexture(int textureID, int normalMapID) {
        this(textureID, normalMapID, false, null);
    }

    /** Packed maps store tangent XY, relative roughness and ambient occlusion. */
    public TerrainTexture(int textureID, int normalMapID, boolean packed, TerrainMaterials.Layer material) {
        this.textureID = textureID;
        this.normalMapID = normalMapID;
        this.packed = packed;
        this.material = material;
    }

    /** Load a tiled colour texture and its optional tangent-space RGB map in normal/. */
    public static TerrainTexture load(Loader loader, String path) {
        return load(loader, path, null);
    }

    public static TerrainTexture load(Loader loader, String path, TerrainMaterials.Layer material) {
        int start = path.lastIndexOf('/') + 1;
        String dir = path.substring(0, start);
        String file = path.substring(start);
        int colour = loader.loadTexture(path);
        int packed = material == null ? 0 : loader.loadOptionalTexture(dir + "material/" + file, true);
        int normal = packed != 0 ? packed : loader.loadOptionalTexture(dir + "normal/" + file, true);
        return new TerrainTexture(colour, normal, packed != 0, material);
    }

    public TerrainMaterials.Layer getMaterial() {
        return material;
    }

    public boolean isPacked() {
        return packed;
    }

    public int getTextureID() {
        return textureID;
    }

    public int getNormalMapID() {
        return normalMapID;
    }
}
