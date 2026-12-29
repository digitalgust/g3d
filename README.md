# Game 3d engine
iOS Android 3d game engine for miniJVM
* Download miniJVM: https://github.com/digitalgust/miniJVM/releases/download/v3.1/binary.zip     
* Download g3d demo: https://github.com/digitalgust/g3d/releases/download/release1.0.0/g3ddemo.jar   
* Run miniJVM , Install local file g3ddemo.jar in Setting.   
* Back to miniJVM main window, run g3ddemo.   

## Runtime material quality

Use `scene.setPbrEnabled(false)` for low-end devices and `scene.setPbrEnabled(true)`
to restore the configured materials. The default is on. Press **P** in the demo
to toggle this setting or use `capture.scene=objects` for three matching views
with PBR enabled, disabled and restored.

This setting controls terrain, instanced scene objects and animated glTF models.
The lower quality path skips detail texture binds and samples, tangent frame
construction and GGX shading. Switching preserves terrain preferences and cached
textures. It requires no shader rebuild or map reload.

## Map lighting

Load [mapLighting.json](demo/resource/res/mapLighting.json) as a `MapLighting`
object and call `scene.setMapLighting(settings)` after assigning the terrain.
Pass `null` to clear it. The scene PBR switch controls cloud shadows, shafts,
local lamps and ambient scaling. Set `ambientDay` and `ambientNight` from 0 to 1
(default 1) to scale indirect fill. Characters receive half the reduction.
Set `nightOnly` to true for caves. This overrides the reported day segment
and night factor even at low quality. The clock keeps running while inside.

Applications can use optional `daySunColor` and `dayFogColor` RGB arrays in
their day/night interpolation. For a moving player light, call
`settings.playerLight.applyTo(light)` once when switching maps if configured.
This sets the existing light's color and attenuation. The application follows
the player with the configured `height` offset and fades the light with night.
`enabled`, `color`, `intensity` and `radius` are independent of the static lamps.
At distance `radius`, the attenuation factor is 0.1.
The demo's `capture.scene=lighting` mode exports eight day and night comparisons.

Cloud shadows and sun shafts have independent enable flags and strengths.
`cloudScale` is in repeats per world unit. `cloudSpeed` is a two-component
UV offset per second and `cloudOffset` is the initial offset. Both effects
follow the sun's projected direction and fade out at night.

Set up to ten static `nightLights` with fractional terrain grid coordinates
`x` and `z`. Height above the interpolated terrain and radius use world units.
`color` takes RGB in [0, 1]. `intensity` scales light energy and `glow` controls
the halo. Use `glow: 0` for invisible sources. They still light surfaces and
the renderer skips their halo instances. The map-level `lampColorStrength`
ranges from 0 (original channel-wise multiplication) to 1 (default). Higher
values help colored static lights retain their hue on strongly tinted textures.
The engine bakes two filtered RGBA8 volumes at up to 128×128×16,
with a combined limit of 2 MiB. Replace the settings object to rebake lamps.
Lighting uses the surface normal and an approximate dominant direction.
It does not trace occlusion through walls. The renderer reserves texture units
13–15 for cloud density, irradiance and direction.

## Animated characters

The master renderer passes the scene to `AnimatedModelRenderer`. Custom previews
can call `render(camera, models, scene)`. The original two-argument overload and
scenes without lights retain unlit shading. The first light supplies direct GGX
lighting, with diffuse fill from up to three more lights. Mesh normals follow
the current skin pose and model transform.

Use glTF `pbrMetallicRoughness.metallicRoughnessTexture` for per-pixel roughness
(green) and metallic (blue). Both channels multiply the material factors. The
colour and material maps share the instance's costume offset. Without this map
the shader uses the scalar factors. Set `capture.scene=characters` for fixed
views with lighting off, daylight on and night lighting on.

## Scene objects

Load the [material library](demo/resource/res/textures/scene_material.json)
once. Apply the settings when creating a model.

```java
SurfaceMaterials materials = SurfaceMaterials.load("/res/textures/scene_material.json");
String path = "/res/textures/pine.png";
TexturedModel tree = loader.loadTexturedModel("/res/models/pine.ply", path, 1);
materials.applyTo(tree.getTexture(), loader, path);
```

The loader shares a texture across models using the same colour file. For
`pine.png`, the key is `pine` and the packed map is `material/pine.png`.
The format matches terrain RGBA8 below, with normal X and Y along the mesh
UVs. The shader derives tangents from the instance position and atlas UVs.
Missing entries, missing maps and fake-lit vegetation use legacy shading.
Alpha testing and transparent crystal emission still use the colour texture.

### Glazed roof tiles

Set `tileRoughness` (for example 0.34) and `tileMetallic` (0.15) for tiles.
For details such as beams or metal fittings, set `trimRoughness` and
`trimMetallic`. Positive roughness enables each mask independently. Use blue
byte 0 for tiles, 255 for trim and 57–220 for ordinary roughness offsets.
Filtered samples blend at 8–56 and 220–250. Red, green and alpha retain normal
and AO data. Both masks share the original texture lookup.

Tiles reflect the primary light. The night factor from `DayAndNight` cools and
strengthens its specular highlights during sunset and fades them out at dawn.
This uses the existing light direction and texture lookup. The runtime PBR
switch also disables tile effects.

## Terrain materials

Load one library per tile set and use it for each painted layer. The sun uses
GGX, Smith visibility and Schlick Fresnel. Local lights use diffuse shading.
The four colour maps and their detail maps share UVs and blend weights.

```java
TerrainMaterials floors = TerrainMaterials.load("/res/textures/terrain/floor_material.json");
TerrainTexture grass = floors.loadTexture(loader, "/res/textures/terrain/grass.png");
```

Keys in the [demo library](demo/resource/res/textures/terrain/floor_material.json)
are file names without extensions. Missing values default to `roughness=0.85`,
`metallic=0` and `emissive=0`. Emission scales the bright parts of the layer's
own colour. Colour is decoded with gamma 2.2. Detail maps contain linear data.

For `grass.png` the library first looks for `material/grass.png` (RGBA8).
Red and green store tangent normal X and Y along terrain +X and +Z, encoded
as `128 + 127 * component`. Blue adjusts the configured roughness by
`(byte - 128) / 510`. Alpha stores ambient occlusion (255 is unoccluded).
The shader reconstructs positive normal Z. When the packed map is missing,
the loader tries `normal/grass.png` (RGB tangent normal) then the mesh normal.
The original `TerrainTexture.load(loader, path)` and two-ID constructor keep
the RGB normal format and default to legacy lighting.

Press **B** in the demo to toggle `setBrdfEnabled` on the texture pack and
**N** to toggle `setNormalStrength` between 0 and 1 independently. With
`capture.dir` set in `scene-capture.properties`, use `capture.scene=brdf`
for matching legacy, GGX and GGX night views, or `capture.scene=terrain`
for the normal map and opposite-light comparison.

## License

This project is licensed under the [MIT License](LICENSE).

The vector/matrix math classes in `org.mini.g3d.core.vector` are derived from
[LWJGL](https://www.lwjgl.org) (BSD 3-Clause) and
[JOML](https://github.com/JOML-CI/JOML) (MIT); see
[THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).

## Screenshot:

  <div align=center><img width="400" height="230" src="https://raw.githubusercontent.com/digitalgust/g3d/master/demo/1.png"/><br/>
<img width="400" height="230" src="https://raw.githubusercontent.com/digitalgust/g3d/master/demo/2.png"/></div>
  