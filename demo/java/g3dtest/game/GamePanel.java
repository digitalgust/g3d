package g3dtest.game;

import org.mini.g3d.animation.AnimatedModel;
import org.mini.g3d.animation.gltf2.ExportJointsKeyFrameMatrics;
import org.mini.g3d.animation.gltf2.loader.GLTFImporter;
import org.mini.g3d.animation.gltf2.loader.data.AniGroup;
import org.mini.g3d.animation.gltf2.loader.data.GLTF;
import org.mini.g3d.core.*;
import org.mini.g3d.core.models.TexturedModel;
import org.mini.g3d.core.textures.SurfaceMaterials;
import org.mini.g3d.core.util.Loader;
import org.mini.g3d.core.util.MousePicker;
import org.mini.g3d.core.vector.Vector2f;
import org.mini.g3d.core.vector.Vector3f;
import org.mini.g3d.entity.Entity;
import org.mini.g3d.gui.GuiTexture;
import org.mini.g3d.particles.Effect;
import org.mini.g3d.particles.EffectMaster;
import org.mini.g3d.particles.controler.EmitterDirectionControler;
import org.mini.g3d.particles.controler.EmitterLocationControler;
import org.mini.g3d.shadowmap.ShadowMappingRenderer;
import org.mini.g3d.skybox.Skybox;
import org.mini.g3d.terrain.Terrain;
import org.mini.g3d.terrain.TerrainMaterials;
import org.mini.g3d.terrain.TerrainTexture;
import org.mini.g3d.terrain.TerrainTexturePack;
import org.mini.g3d.water.WaterTile;
import org.mini.glfw.Glfw;
import org.mini.gui.*;
import org.mini.gui.callback.GCallBack;
import org.mini.hmi.widget.*;
import org.mini.util.SysLog;
import org.mini.json.JsonParser;

import java.util.*;

import static org.mini.gl.GL.*;

public class GamePanel extends GOpenGLPanel {
    int renderCount = 0;
    int logicCount = 0;


    //Camera camera;
    Camera camera;
    Terrain terrain;
    Loader loader = new Loader();
    public static TexturedModel shodowModel;

    MousePicker picker;

    Player player;
    Map<String, GLTF> gltfData = new HashMap<>();

    WidgetContainer widgets;
    ViewMover viewMover;
    Joystick joystick;
    WButton jumpBtn;
    int particleIndex = 0;
    Scene scene;
    RenderEngine renderEngine;

    Light lightOnHead;
    // Opt-in, repeatable scene captures.
    SceneCapture sceneCapture = SceneCapture.fromSystemProperty();

    public GamePanel(GForm gf) {
        super(gf, 0f, 0f, 1f, 1f);
    }

    public GamePanel(GForm gf, int x, int y, int w, int h) {
        super(gf, (float) x, (float) y, (float) w, (float) h);
    }

    @Override
    public void gl_init() {

        scene = new Scene();
        camera = new Camera(getW(), getH(), Camera.FOV, Camera.NEAR_PLANE, Camera.FAR_PLANE);
        scene.setCamera(camera);
        //scene.getSun().setPosition(-300, 500, 0);//Z须等于0,要不会导致阴影贴图旋转
        renderEngine = new RenderEngine();
        renderEngine.gl_init(getW(), getH());
        setGlRendereredImg(renderEngine.getMainFbo().getFboimg());
        scene.getDayAndNight().setSecondsPerDay(144);
        //Gutil.checkGlError("Game glinit 0.1");

        picker = new MousePicker(scene);

        shodowModel = loader.loadTexturedModel("/res/models/sball.ply", "/res/textures/sball.png", 1);
        Random random = sceneCapture == null ? new Random() : new Random(20261024L);


        //Gutil.checkGlError("Game glinit 2");
        // Terrain
        //textures to paint the terrain with
        TerrainMaterials materials = TerrainMaterials.load("/res/textures/terrain/floor_material.json");
        TerrainTexture backgroundTexture = materials.loadTexture(loader, "/res/textures/terrain/floor_sad_0.png");
        TerrainTexture rTexture = materials.loadTexture(loader, "/res/textures/terrain/floor_river_0.png");
        TerrainTexture gTexture = materials.loadTexture(loader, "/res/textures/terrain/floor_sad_3.png");
        TerrainTexture bTexture = materials.loadTexture(loader, "/res/textures/terrain/floor_fens_0.png");
        TerrainTexturePack texturePack = new TerrainTexturePack(backgroundTexture, rTexture, gTexture, bTexture);
        // getting the design, pattern of how we are painting the terrain.
        TerrainTexture blendMap = new TerrainTexture(loader.loadTexture("/res/textures/terrain/blendMap1.png"));
        String heightMap = sceneCapture == null ? "/res/textures/terrain/heightmap1.png" : sceneCapture.heightMap();
        GImage img = GImage.createImageFromJar(heightMap);
        terrain = new Terrain(img.getWidth(), img.getHeight(), texturePack, blendMap, heightMap, 1.5f);
        scene.setTerrain(terrain);
        //Gutil.checkGlError("Game glinit 3");
        // Terrain end

        // Models
        // Environment Models
        TexturedModel tree = loadTexturedModel("/res/models/pine.ply", "/res/textures/pine.png", 1, loader);
        TexturedModel fern = loadTexturedModel("/res/models/fern.ply", "/res/textures/fern_atlas_texture.png", 2, loader);
        fern.getTexture().setHasTransparency(true);
        TexturedModel grass = loadTexturedModel("/res/models/grassModel.ply", "/res/textures/diffuse.png", 3, loader);
        grass.getTexture().setHasTransparency(true);
        grass.getTexture().setUseFakeLighting(true);
        TexturedModel flower = loadTexturedModel("/res/models/grassModel.ply", "/res/textures/flower.png", 1, loader);
        flower.getTexture().setHasTransparency(true);
        flower.getTexture().setUseFakeLighting(true);
        TexturedModel lamp = loadTexturedModel("/res/models/lamp.ply", "/res/textures/lamp.png", 1, loader);
        float mapSize = terrain.getMapScale();
        float tx, ty, tz;
        for (int i = 0; i < 30; i++) {
            tx = Math.abs(random.nextFloat()) * terrain.getCols() * mapSize;
            tz = Math.abs(random.nextFloat()) * terrain.getRows() * mapSize;
            ty = terrain.getHeightOfTerrain(tx, tz);
            scene.addEntity(new Entity(tree, new Vector3f(tx, ty, tz), 0f, 0f, 0f, 1.0f));
            tx = Math.abs(random.nextFloat()) * terrain.getCols() * mapSize;
            tz = Math.abs(random.nextFloat()) * terrain.getRows() * mapSize;
            ty = terrain.getHeightOfTerrain(tx, tz);
            scene.addEntity(new Entity(grass, random.nextInt(6), new Vector3f(tx, ty, tz), 0f, 0f, 0f, 1.f));
            tx = Math.abs(random.nextFloat()) * terrain.getCols() * mapSize;
            tz = Math.abs(random.nextFloat()) * terrain.getRows() * mapSize;
            ty = terrain.getHeightOfTerrain(tx, tz);
            scene.addEntity(new Entity(flower, new Vector3f(tx, ty, tz), 0f, 0f, 0f, 1.5f));
            tx = Math.abs(random.nextFloat()) * terrain.getCols() * mapSize;
            tz = Math.abs(random.nextFloat()) * terrain.getRows() * mapSize;
            ty = terrain.getHeightOfTerrain(tx, tz);
            scene.addEntity(new Entity(fern, random.nextInt(4), new Vector3f(tx, ty, tz), 0f, 0f, 0f, 1.0f));

        }

        //Gutil.checkGlError("Game glinit 4");
        // Environment Models end
        // GUI
        // Health Bar
        scene.addGuiTex(new GuiTexture(loader.loadTexture("/res/textures/health.png"), 1, 0, new Vector2f(-0.745f, 0.94f), new Vector2f(0.25f, 0.25f)));
        // GUI end

        MapLighting lighting = new JsonParser<MapLighting>().deserial(
                GToolkit.readFileFromJarAsString("/res/mapLighting.json", "utf-8"), MapLighting.class);
        if (sceneCapture == null || sceneCapture.lighting) scene.setMapLighting(lighting);
        addLamps(scene, lamp, lighting);

        //Gutil.checkGlError("Game glinit 5");
        // Models end
        // Animation

        String actorPath = sceneCapture != null && (sceneCapture.swing || sceneCapture.hit != null)
                ? "/res/ani/swing/Ren_Nan_JianKe" : "/res/ani/Xian_Nan_YiSheng";
        GLTF gltf = GLTFImporter.loadFile(actorPath + ".gltf");
        gltfData.put(gltf.getSource(), gltf);
        AniGroup aniGroup = GLTFImporter.loadAniGroup(actorPath + ".json");
        if (gltf.getAniGroup() == null) {
            ExportJointsKeyFrameMatrics.export(gltf, aniGroup);
        }
        float px = terrain.getCols() / 3 * terrain.getMapScale();
        float pz = terrain.getRows() / 3 * terrain.getMapScale();
        float py = terrain.getHeightOfTerrain(px, pz);
        player = new Player(gltf, new Vector3f(px, py, pz), 0, 90, 0, 1f, shodowModel);
        scene.addAnimatedModel(player);
        camera.setLookatTarget(player);
        camera.setDistanceFromTarget(30f);
        camera.setHeightOfLand(2f);
        Vector3f ppos = player.getPosition();
        lightOnHead = new Light(ppos.x, ppos.y + 3f, ppos.z, 1f, 0f, 1f, 0, 0.5f, 0f);
        scene.addLight(lightOnHead);

        GLTF gltf1 = GLTFImporter.loadFile("/res/ani/Xian_Nv_DaoShi.gltf");
        gltfData.put(gltf1.getSource(), gltf1);
        AniGroup aniGroup1 = GLTFImporter.loadAniGroup("/res/ani/Xian_Nv_DaoShi.json");
        if (gltf1.getAniGroup() == null) {
            ExportJointsKeyFrameMatrics.export(gltf1, aniGroup1);
        }

        for (int i = 0; i < 300; i++) {
            px = random.nextFloat() * terrain.getCols() * terrain.getMapScale();
            pz = random.nextFloat() * terrain.getRows() * terrain.getMapScale();
            py = terrain.getHeightOfTerrain(px, pz);
            Player p = new Player(gltf1, new Vector3f(px, py, pz), 0, 90, 0, 1f, shodowModel);
            p.setAniClipIndex(random.nextInt(aniGroup1.getFullAniIndex()));
            p.setRotY(random.nextInt(360));
            scene.addAnimatedModel(p);
        }

        px = 0f;
        pz = 0f;
        py = terrain.getHeightOfTerrain(px, pz) + 2f;
        scene.getWaters().add(new WaterTile(px, pz, py, terrain.getCols() * terrain.getMapScale()));

        //Gutil.checkGlError("Game glinit 9");
        String[] b0 = {"/res/textures/skybox/b_0_right.png", "/res/textures/skybox/b_0_left.png", "/res/textures/skybox/b_0_top.png", "/res/textures/skybox/b_0_bottom.png", "/res/textures/skybox/b_0_back.png", "/res/textures/skybox/b_0_front.png"};
        String[] b1 = {"/res/textures/skybox/b_1_right.png", "/res/textures/skybox/b_1_left.png", "/res/textures/skybox/b_1_top.png", "/res/textures/skybox/b_1_bottom.png", "/res/textures/skybox/b_1_back.png", "/res/textures/skybox/b_1_front.png"};
        Skybox skybox = new Skybox(loader, b0, b1);
        scene.setSkybox(skybox);

        picker = new MousePicker(scene);

        widgets = new WidgetContainer(this, 0, 0, getW(), getH());
        viewMover = new ViewMover("", 0, 0, getW(), getH());
        viewMover.setCamera(camera);
        widgets.add(viewMover);
        joystick = new Joystick("/res/textures/yellowball.png", "/res/textures/redball.png", 0, getH() - 200, 200, 200);
        widgets.add(joystick);
        jumpBtn = new WButton("/res/textures/stuff_48.png", "TouchMe", getW() - 100f, 100, 32f, 32f);
        jumpBtn.setListener(new WidgetListener() {
            @Override
            public void action(Widget widget) {
                showWeaponAura(player.getPosition());
//                showWeaponTrailAura(player.getPosition());
                if (true) return;

                int i = random.nextInt(6); // 增加到6个效果
                switch (particleIndex % 6) {
                    case 0:
                        showFalldown(player.getPosition());
                        break;
                    case 1:
                        showFire(player.getPosition());
                        break;
                    case 2:
                        showBomb(player.getPosition());
                        break;
                    case 3:
                        showCircle(player.getPosition());
                        break;
                    case 4:
                        showTest(player.getPosition());
                        break;
                    case 5:
                        // 武器流光效果
                        Vector3f weaponPos = new Vector3f();
                        weaponPos.x = player.getPosition().x + (float) Math.sin(Math.toRadians(player.getRotY())) * 1.0f;
                        weaponPos.y = player.getPosition().y + 1.0f;
                        weaponPos.z = player.getPosition().z + (float) Math.cos(Math.toRadians(player.getRotY())) * 1.0f;
                        showWeaponAura(weaponPos);
                        break;
                    default:
                        showColorChange(player.getPosition());
                }
                //SysLog.info("G3D|player particles  " + particleIndex);
                particleIndex++;
            }
        });
        widgets.add(jumpBtn);

    }


    static float[] textcolor = {1.f, 1.f, 1.f, 1.f};

    @Override
    public boolean paint(long vg) {
        super.paint(vg);
        if (widgets == null) {
            return true;
        }
        widgets.paint(vg);


        String cos = "player :" + (int) player.getPosition().x + ", " + (int) player.getPosition().y + ", " + (int) player.getPosition().z;
        float dx = 5f, dy = 75f;
        GToolkit.drawText(vg, dx, dy, 300f, 20f, cos, 12f, textcolor);
        dy += 15f;
        GToolkit.drawText(vg, dx, dy, 300f, 20f, "camera: " + (int) camera.getPosition().x + ", " + (int) camera.getPosition().y + ", " + (int) camera.getPosition().z, 12f, textcolor);
        dy += 15f;
        GToolkit.drawText(vg, dx, dy, 300f, 20f, "fps: " + GCallBack.getInstance().getFps(), 12f, textcolor);
        dy += 15f;
        GToolkit.drawText(vg, dx, dy, 300f, 20f, "/res/shadow/render trig: " + ShadowMappingRenderer.triangles + "/" + MainFrameBuffer.triangles, 12f, textcolor);
        dy += 15f;
        GToolkit.drawText(vg, dx, dy, 300f, 20f, "ani models: " + scene.getAnimatedModelSize(), 12f, textcolor);

        ShadowMappingRenderer.triangles = 0;
        MainFrameBuffer.triangles = 0;
        return true;
    }

    long cost, update;

    @Override
    public void gl_paint() {
        renderCount++;

        long start = System.currentTimeMillis();
        if (!isGLInited()) {
            return;
        }
        glEnable(GL_POLYGON_OFFSET_FILL);
        glPolygonOffset(1.f, 1.f);
        // MainLoop

        //Gutil.checkGlError(this.getClass().getName() + " gl_paint 0");
        if (sceneCapture != null) sceneCapture.prepare(scene, lightOnHead);
        scene.update();

        //update

        collisionMultipleTerrainsAnimatedModel(player, terrain); // Move method for player is inside this method
        if (joystick.isTouched()) {
            float playerRotY = joystick.getDirection() + camera.getAngleAroundTarget() - 90;
            //SysLog.info("G3D|old roty:" + player.getRotY() + "   playerRotY:" + playerRotY);
            player.setRotY(playerRotY);
            player.moveForward();
        } else {
            player.moveStop();
        }
        Vector3f playerPosition = player.getPosition();
        lightOnHead.setPosition(playerPosition.x, playerPosition.y + 3f, playerPosition.z);


        updateAnimatedModel();

        if (sceneCapture != null && sceneCapture.swing) sceneCapture.pose(player);
        if (sceneCapture != null && sceneCapture.hit != null) sceneCapture.hit.pose();
        renderEngine.renderScene(scene);
        if (sceneCapture != null) sceneCapture.capture(renderEngine.getMainFbo());

        cost = System.currentTimeMillis() - start;

    }

    private void updateAnimatedModel() {
        if (player == null) {
            return;
        }

        for (Iterator<AnimatedModel> it = scene.getAnimatedModelsIterator(); it.hasNext(); ) {
            AnimatedModel sp = it.next();
            sp.update();
        }
    }

    long aniCost = 0;


    @Override
    public void gl_destroy() {
        cleanup();
    }

    public void cleanup() {
        loader.cleanUp();

    }


    static void addLamps(Scene scene, TexturedModel model, MapLighting lighting) {
        if (lighting == null || lighting.nightLights == null) return;
        Terrain terrain = scene.getTerrain();
        for (MapLighting.Lamp lamp : lighting.nightLights) {
            float x = lamp.x * terrain.getMapScale(), z = lamp.z * terrain.getMapScale();
            float y = terrain.getHeightOfTerrain(x, z);
            scene.addEntity(new Entity(model, new Vector3f(x, y, z), 0, 0, 0, lamp.height / 4.8f));
        }
    }

    private static void collisionMultipleTerrainsAnimatedModel(Player player, Terrain terrain) {
        player.move(terrain);
    }

    private static final SurfaceMaterials sceneMaterials = SurfaceMaterials.load("/res/textures/scene_material.json");

    static TexturedModel loadTexturedModel(String modelFileName, String textureFileName, int numberOfRows, Loader loader) {
        TexturedModel model = loader.loadTexturedModel(modelFileName, textureFileName, numberOfRows);
        sceneMaterials.applyTo(model.getTexture(), loader, textureFileName);
        return model;
    }

    @Override
    public boolean dragEvent(int button, float dx, float dy, float x, float y) {
        return widgets.dragEvent(button, dx, dy, x, y);
    }

    @Override
    public boolean scrollEvent(float scrollX, float scrollY, float x, float y) {
        Camera cam = scene.getCamera();
        float dis2tgt = cam.getDistanceFromTarget() - (scrollY * .2f);
        //SysLog.info("G3D|dis3tgt = " + dis2tgt + "  /  " + cam.getDistanceFromTarget());
        if (dis2tgt <= 30 && dis2tgt > 5) {
            cam.setDistanceFromTarget(dis2tgt);
        }
        return super.scrollEvent(scrollX, scrollY, x, y);
    }

    @Override
    public void keyEventGlfw(int key, int scanCode, int action, int mods) {
        if (key == Glfw.GLFW_KEY_P && scene != null) {
            if (action == Glfw.GLFW_PRESS) {
                scene.setPbrEnabled(!scene.isPbrEnabled());
                SysLog.info("Scene PBR: " + scene.isPbrEnabled());
            }
            return;
        }
        if ((key == Glfw.GLFW_KEY_N || key == Glfw.GLFW_KEY_B) && terrain != null) {
            if (action == Glfw.GLFW_PRESS) {
                TerrainTexturePack pack = terrain.getTexturePack();
                if (key == Glfw.GLFW_KEY_B) {
                    pack.setBrdfEnabled(!pack.isBrdfEnabled());
                } else {
                    pack.setNormalStrength(pack.getNormalStrength() > 0f ? 0f : 1f);
                }
                SysLog.info("Terrain BRDF: " + pack.isBrdfEnabled() + ", normals: " + pack.getNormalStrength());
            }
            return;
        }
        widgets.keyEvent(key, scanCode, action, mods);
        // 转发键盘事件给玩家
        if (player != null) {
            player.key(key, scanCode, action, mods);
        }
    }


    @Override
    public void mouseButtonEvent(int button, boolean pressed, int x, int y) {
        widgets.mouseButtonEvent(button, pressed, x, y);

    }

    @Override
    public void touchEvent(int touchid, int phase, int x, int y) {
        widgets.touchEvent(touchid, phase, x, y);
    }

    public void cursorPosEvent(int x, int y) {

        picker.cursorPos(x, y);
    }


    public void exit() {
    }


    public static void showFalldown(Vector3f pos) {
        String STR_PE_1 = GToolkit.readFileFromJarAsString("/res/effect/demo/multi_emitter.json", "utf-8");
        Effect pe1 = EffectMaster.parseEffect(STR_PE_1);
        EmitterLocationControler etc = new EmitterLocationControler(pos, null);
        pe1.addControler(etc);
        EffectMaster.add(pe1);
    }

    public static void showFadeInFadeOut(Vector3f loc) {
        String STR_PE_2 = GToolkit.readFileFromJarAsString("/res/effect/demo/fadein_fadeout.json", "utf-8");
        Effect pe1 = EffectMaster.parseEffect(STR_PE_2);
        EmitterLocationControler etc = new EmitterLocationControler(loc, null);
        pe1.addControler(etc);
        EffectMaster.add(pe1);
    }

    public static void showFromTo(Vector3f from, Vector3f to) {
        String STR_PE_3 = GToolkit.readFileFromJarAsString("/res/effect/demo/from_to.json", "utf-8");
        Effect pe1 = EffectMaster.parseEffect(STR_PE_3);
        Vector3f v = new Vector3f();
        Vector3f.sub(to, from, v);
        EmitterLocationControler etc = new EmitterLocationControler(from, null);
        pe1.addControler(etc);
        EmitterDirectionControler edc = new EmitterDirectionControler(v, null);
        pe1.addControler(edc);

        EffectMaster.add(pe1);
    }


    public static void showFire(Vector3f loc) {
        String STR_PE_4 = GToolkit.readFileFromJarAsString("/res/effect/demo/direction_controler.json", "utf-8");
        Effect pe1 = EffectMaster.parseEffect(STR_PE_4);
        EmitterLocationControler etc = new EmitterLocationControler(loc, null);
        pe1.addControler(etc);
        EffectMaster.add(pe1);
    }


    public static void showCircle(Vector3f loc) {
        String STR_PE_5 = GToolkit.readFileFromJarAsString("/res/effect/demo/circle_modifier.json", "utf-8");
        Effect pe1 = EffectMaster.parseEffect(STR_PE_5);
        EmitterLocationControler etc = new EmitterLocationControler(loc, null);
        pe1.addControler(etc);
        EffectMaster.add(pe1);
    }

    public static void showColorChange(Vector3f loc) {
        String STR_PE_6 = GToolkit.readFileFromJarAsString("/res/effect/demo/color_modifier.json", "utf-8");
        Effect pe1 = EffectMaster.parseEffect(STR_PE_6);
        EmitterLocationControler etc = new EmitterLocationControler(loc, null);
        pe1.addControler(etc);
        EffectMaster.add(pe1);
    }

    public static void showBomb(Vector3f loc) {
        String STR_PE_7 = GToolkit.readFileFromJarAsString("/res/effect/demo/normal.json", "utf-8");
        Effect pe1 = EffectMaster.parseEffect(STR_PE_7);
        EmitterLocationControler etc = new EmitterLocationControler(loc, null);
        pe1.addControler(etc);
        EffectMaster.add(pe1);
    }


    public static void showNumber(Vector3f loc, int val) {
        String STR_PE_7 = GToolkit.readFileFromJarAsString("/res/effect/demo/normal.json", "utf-8");
        Effect pe1 = EffectMaster.parseEffect(STR_PE_7);
        EmitterLocationControler etc = new EmitterLocationControler(loc, null);
        pe1.addControler(etc);
        EffectMaster.add(pe1);
    }


    public static void showTest(Vector3f loc) {
        String STR_PE_7 = GToolkit.readFileFromJarAsString("/res/effect/demo/test.json", "utf-8");
        Effect pe1 = EffectMaster.parseEffect(STR_PE_7);
        EmitterLocationControler etc = new EmitterLocationControler(loc, null);
        pe1.addControler(etc);
        EffectMaster.add(pe1);
    }

    public static void showWeaponAura(Vector3f weaponLoc) {
        String STR_PE_WEAPON = GToolkit.readFileFromJarAsString("/res/effect/demo/weapon_aura.json", "utf-8");
        Effect pe1 = EffectMaster.parseEffect(STR_PE_WEAPON);
        EmitterLocationControler etc = new EmitterLocationControler(weaponLoc, null);
        pe1.addControler(etc);
        EffectMaster.add(pe1);
    }

    public static void showWeaponTrailAura(Vector3f weaponLoc) {
        String STR_PE_TRAIL = GToolkit.readFileFromJarAsString("/res/effect/demo/weapon_trail_aura.json", "utf-8");
        Effect pe1 = EffectMaster.parseEffect(STR_PE_TRAIL);
        EmitterLocationControler etc = new EmitterLocationControler(weaponLoc, null);
        pe1.addControler(etc);
        EffectMaster.add(pe1);
    }
}
