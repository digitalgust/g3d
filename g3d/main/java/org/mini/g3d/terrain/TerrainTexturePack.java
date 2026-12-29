package org.mini.g3d.terrain;

public class TerrainTexturePack {

    private TerrainTexture backgroundTexture;
    private TerrainTexture rTexture;
    private TerrainTexture gTexture;
    private TerrainTexture bTexture;
    private float normalStrength = 1f;
    private boolean brdfEnabled;
    private final boolean allPacked;

    public TerrainTexturePack(TerrainTexture backgroundTexture, TerrainTexture rTexture, TerrainTexture gTexture, TerrainTexture bTexture) {
        this.backgroundTexture = backgroundTexture;
        this.rTexture = rTexture;
        this.gTexture = gTexture;
        this.bTexture = bTexture;
        allPacked = hasPackedMap(backgroundTexture) && hasPackedMap(rTexture)
                && hasPackedMap(gTexture) && hasPackedMap(bTexture);
        brdfEnabled = backgroundTexture.getMaterial() != null || rTexture.getMaterial() != null
                || gTexture.getMaterial() != null || bTexture.getMaterial() != null;
    }

    private static boolean hasPackedMap(TerrainTexture texture) {
        return texture.isPacked() && texture.getNormalMapID() != 0;
    }

    boolean usePackedShader() {
        return allPacked && brdfEnabled;
    }

    public TerrainTexture getBackgroundTexture() {
        return backgroundTexture;
    }

    public TerrainTexture getrTexture() {
        return rTexture;
    }

    public TerrainTexture getgTexture() {
        return gTexture;
    }

    public TerrainTexture getbTexture() {
        return bTexture;
    }

    public float getNormalStrength() {
        return normalStrength;
    }

    public boolean isBrdfEnabled() {
        return brdfEnabled;
    }

    public void setBrdfEnabled(boolean enabled) {
        brdfEnabled = enabled;
    }

    /** 0 uses the original terrain normals, 1 uses the authored strength. */
    public void setNormalStrength(float strength) {
        normalStrength = Math.max(0f, strength);
    }

}
