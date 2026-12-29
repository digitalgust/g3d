package org.mini.g3d.core.textures;

import org.mini.g3d.core.util.Loader;
import org.mini.gui.GToolkit;
import org.mini.json.JsonParser;
import org.mini.util.SysLog;

import java.util.Map;

/** Shared terrain and object material settings. Keys omit path and extension. */
public class SurfaceMaterials {
    public static class Layer {
        private float roughness = 0.85f;
        private float metallic;
        private float emissive;
        // A positive tile or trim roughness opts this atlas into the masked material format.
        private float tileRoughness;
        private float tileMetallic;
        private float trimRoughness;
        private float trimMetallic;

        public float getRoughness() { return roughness; }
        public float getMetallic() { return metallic; }
        public float getTileRoughness() { return tileRoughness; }
        public float getTileMetallic() { return tileMetallic; }
        public float getTrimRoughness() { return trimRoughness; }
        public float getTrimMetallic() { return trimMetallic; }
        public float getEmissive() { return emissive; }

        public void setRoughness(float value) { roughness = Math.max(0f, Math.min(1f, value)); }
        public void setMetallic(float value) { metallic = Math.max(0f, Math.min(1f, value)); }
        public void setTileRoughness(float value) { tileRoughness = Math.max(0f, Math.min(1f, value)); }
        public void setTileMetallic(float value) { tileMetallic = Math.max(0f, Math.min(1f, value)); }
        public void setTrimRoughness(float value) { trimRoughness = Math.max(0f, Math.min(1f, value)); }
        public void setTrimMetallic(float value) { trimMetallic = Math.max(0f, Math.min(1f, value)); }
        public void setEmissive(float value) { emissive = Math.max(0f, value); }
    }

    private Map<String, Layer> materials;

    public void setMaterials(Map<String, Layer> materials) {
        this.materials = materials;
    }

    public static SurfaceMaterials load(String path) {
        SurfaceMaterials library = new SurfaceMaterials();
        library.read(path);
        return library;
    }

    protected void read(String path) {
        String json = GToolkit.readFileFromJarAsString(path, "utf-8");
        if (json != null && !json.isEmpty()) {
            SurfaceMaterials library = new JsonParser<SurfaceMaterials>().deserial(json, SurfaceMaterials.class);
            if (library != null) materials = library.materials;
        }
        if (materials == null) SysLog.warn("G3D|Missing material library " + path);
    }

    protected Layer find(String path) {
        int start = path.lastIndexOf('/') + 1;
        int end = path.lastIndexOf('.');
        String key = path.substring(start, end < start ? path.length() : end);
        return materials == null ? null : materials.get(key);
    }

    /** Opt in by colour texture name. Unlisted or missing maps retain legacy shading. */
    public void applyTo(Texture texture, Loader loader, String path) {
        Layer layer = find(path);
        if (layer == null) {
            texture.setMaterial(0, null);
            return;
        }
        int start = path.lastIndexOf('/') + 1;
        int map = loader.loadOptionalTexture(path.substring(0, start) + "material/" + path.substring(start), true);
        texture.setMaterial(map, layer);
    }
}
