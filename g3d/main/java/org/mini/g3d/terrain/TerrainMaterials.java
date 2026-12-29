package org.mini.g3d.terrain;

import org.mini.g3d.core.textures.SurfaceMaterials;
import org.mini.g3d.core.util.Loader;

public class TerrainMaterials extends SurfaceMaterials {
    public static TerrainMaterials load(String path) {
        TerrainMaterials library = new TerrainMaterials();
        library.read(path);
        return library;
    }

    public TerrainTexture loadTexture(Loader loader, String path) {
        Layer layer = find(path);
        return TerrainTexture.load(loader, path, layer == null ? new Layer() : layer);
    }
}
