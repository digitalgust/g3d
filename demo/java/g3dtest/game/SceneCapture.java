package g3dtest.game;

import org.mini.g3d.animation.AnimatedModel;
import org.mini.g3d.core.Light;
import org.mini.g3d.core.MainFrameBuffer;
import org.mini.g3d.core.Scene;
import org.mini.g3d.core.MapLighting;
import org.mini.g3d.core.vector.Vector3f;
import org.mini.gui.callback.GCallBack;
import org.mini.g3d.entity.Entity;
import org.mini.g3d.particles.*;
import org.mini.g3d.core.vector.Vector4f;
import org.mini.gui.GToolkit;
import org.mini.g3d.core.models.TexturedModel;
import org.mini.g3d.core.util.Loader;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.util.Iterator;
import java.util.Properties;

import static org.mini.gl.GL.*;

/** Fixed views and raw framebuffer exports for visually comparing shader changes. */
final class SceneCapture {
    final HitDemo hit;
    final boolean swing;
    private final boolean swingBench;
    private final boolean flight;
    private final boolean flightBench;
    private Scene benchmarkScene;
    private static final String[] FLIGHT_VIEWS = {"shot","blade","spell","heal","buff","curse",
            "heal-impact","buff-impact","blade-impact","low","tracking"};
    private static final String[] VIEWS = {"day-close", "day-wide", "night"};
    private static final String[] TERRAIN_VIEWS = {"terrain-off", "terrain-on", "terrain-side"};
    private static final String[] CHARACTER_VIEWS = {"characters-off", "characters-on", "characters-night"};
    private static final String[] OBJECT_VIEWS = {"objects-on", "objects-off", "objects-restored"};
    private static final String[] BRDF_VIEWS = {"brdf-off", "brdf-on", "brdf-night"};
    private static final String[] PLATFORM_VIEWS = {"platform-front", "platform-side", "platform-standing"};
    private static final String[] GLOW_VIEWS = {"crystal-day", "crystal-night", "crystal-occlusion"};
    private static final String[] PARTICLE_VIEWS = {"particles-batch", "particles-reused", "particles-budget"};
    private final File directory;
    private final boolean particles;
    private Emitter limitedEmitter;
    private Emitter expiredEmitter;
    private int savedParticleBudget;
    private final boolean platform;
    private final boolean terrain;
    private final boolean brdf;
    private static final String[] LIGHT_VIEWS = {"day-clear", "day-shadow", "day-rays", "day-wind",
            "night-clear", "night-lit", "night-low", "night-restored"};
    final boolean lighting;
    private MapLighting lights;
    private final boolean objects;
    private final boolean characters;
    private final boolean glow;
    private TexturedModel crystalModel;
    private Loader captureLoader;
    private final Entity[] crystals = new Entity[3];
    private Entity occluder;
    private AnimatedModel crystalBackgroundActor;
    private float originalX, originalZ;
    private int frame;

    private SceneCapture(String path, String mode) {
        directory = new File(path);
        directory.mkdirs();
        hit = HitDemo.create(mode);
        swingBench = "swing-bench".equals(mode);
        swing = swingBench || "swing".equals(mode);
        flightBench = "flight-bench".equals(mode);
        flight = "flight".equals(mode) || flightBench;
        this.platform = "platform".equals(mode);
        this.characters = "characters".equals(mode);
        this.lighting = "lighting".equals(mode);
        this.objects = "objects".equals(mode);
        this.brdf = "brdf".equals(mode);
        this.terrain = brdf || "terrain".equals(mode);
        this.particles = "particles".equals(mode);
        this.glow = "glow".equals(mode) || particles;
    }

    static SceneCapture fromSystemProperty() {
        String path = System.getProperty("g3d.captureDir");
        String mode = "standard";
        File config = new File(GCallBack.getInstance().getApplication().getSaveRoot(), "scene-capture.properties");
        if (path == null && config.isFile()) {
            try (FileInputStream input = new FileInputStream(config)) {
                Properties properties = new Properties();
                properties.load(input);
                path = properties.getProperty("capture.dir");
                mode = properties.getProperty("capture.scene", "standard");
            } catch (Exception ex) {
                throw new RuntimeException("Cannot read capture configuration", ex);
            }
        }
        return path == null || path.length() == 0 ? null : new SceneCapture(path, mode);
    }

    String heightMap() {
        if (hit != null || swing || glow || objects || characters || lighting || flight) return "/res/textures/terrain/review_flat_heightmap.png";
        return platform ? "/res/textures/terrain/cutaway_heightmap.png" : "/res/textures/terrain/heightmap1.png";
    }

    void prepare(Scene scene, Light playerLight) {
        if (frame == 0) {
            // Separate pre-existing initialization errors from errors in the captured frames.
            int error;
            while ((error = glGetError()) != GL_NO_ERROR) {
                System.out.println("SCENE_CAPTURE initialization GL error: " + error);
            }
        }
        int view = frame / 4;
        boolean night = hit != null ? hit.night(frame) : swing ? false : lighting ? view >= 4 : glow ? view == 1 : !objects && !platform && (!terrain || brdf) && view == 2;
        scene.getDayAndNight().setSecondsPerDay(86400);
        scene.getDayAndNight().reset();
        scene.getDayAndNight().setTime((night ? 2 : hit != null ? 16 : 12) * 3600);
        scene.getSun().setColor(night ? Scene.SUN_COLOR_NIGHT : Scene.SUN_COLOR_DAY);
        scene.setFogColor(night ? Scene.FOG_COLOR_NIGHT : Scene.FOG_COLOR_DAY);
        // Only keep the sun and the same local fill in both shader versions.
        scene.getLights().clear();
        scene.getLights().add(scene.getSun());
        scene.getLights().add(playerLight);
        playerLight.setColor(night ? new Vector3f(.65f, .7f, .85f) : new Vector3f());
        scene.getCamera().setPitch(view == 1 ? 28f : 38f);
        scene.getCamera().setAngleAroundTarget(view == 1 ? 65f : 0f);
        scene.getCamera().setDistanceFromTarget(view == 1 ? 65f : 32f);
        if (terrain) {
            // Keep the same framing for A/B, then move the sun across the ground.
            if (frame == 0) {
                scene.getWaters().clear();
                scene.clearGuis();
                scene.getEntitieMap().clear();
                scene.clearAnimatedModels();
                scene.addAnimatedModel((AnimatedModel) scene.getCamera().getLookatTarget());
            }
            scene.getCamera().setPitch(44f);
            scene.getCamera().setAngleAroundTarget(0f);
            scene.getCamera().setDistanceFromTarget(19f);
            if (brdf) {
                scene.getTerrain().getTexturePack().setBrdfEnabled(view != 0);
            } else {
                scene.getTerrain().getTexturePack().setNormalStrength(view == 0 ? 0f : 1f);
            }
            scene.getSun().setPosition(!brdf && view == 2 ? 600f : -350f, 420f, 0f);
        }
        if (lighting) prepareLighting(scene, view);
        if (characters) prepareCharacters(scene, view);
        if (hit != null) {
            if (frame == 0) prepareCharacters(scene, 1);
            hit.prepare(scene, frame);
        }
        if (swing) prepareSwing(scene);
        if (flight) prepareFlight(scene, view);
        if (objects) prepareObjects(scene, view);
        if (platform) preparePlatform(scene, view);
        if (glow) prepareGlow(scene, view);
        if (particles) prepareParticles(scene, view);
        for (Iterator<AnimatedModel> it = scene.getAnimatedModelsIterator(); it.hasNext();) {
            it.next().setAnimationTimeScale(0f);
        }
    }

    private void prepareLighting(Scene scene, int view) {
        if (frame == 0) {
            lights = scene.getMapLighting();
            System.out.println("LIGHT_CAPTURE lamps=" + lights.nightLights.length);
            prepareCharacters(scene, 1);
            float y = scene.getTerrain().getHeightOfTerrain(127.5f, 127.5f);
            AnimatedModel player = (AnimatedModel) scene.getCamera().getLookatTarget();
            player.getPosition().set(128.4f, y, 127.5f);
            for (Iterator<AnimatedModel> it = scene.getAnimatedModelsIterator(); it.hasNext();) {
                AnimatedModel model = it.next();
                if (model != player) model.getPosition().set(126.6f, y, 127.5f);
            }
            captureLoader = new Loader();
            TexturedModel pine = GamePanel.loadTexturedModel("/res/models/pine.ply", "/res/textures/pine.png", 1, captureLoader);
            TexturedModel lamp = GamePanel.loadTexturedModel("/res/models/lamp.ply", "/res/textures/lamp.png", 1, captureLoader);
            GamePanel.addLamps(scene, lamp, lights);
            float[] trees = {134,129, 122,131, 131,136, 119,126, 136,135, 124,139, 141,142, 115,139};
            for (int i = 0; i < trees.length; i += 2) {
                scene.addEntity(new Entity(pine, new Vector3f(trees[i], y, trees[i+1]), 0, i*33, 0, 0.66f + (i%3)*0.14f));
            }
            // Fixed wind phases make shadow and beam comparisons reproducible.
            lights.cloudSpeed = new float[]{0, 0};
        }
        scene.getLights().clear();
        scene.getLights().add(scene.getSun());
        scene.setMapLighting(view == 0 || view == 4 ? null : lights);
        scene.setPbrEnabled(view != 6);
        lights.sunShaftEnabled = view != 1;
        lights.cloudOffset[0] = view == 3 ? -0.017f : -0.113f;
        lights.cloudOffset[1] = view == 3 ? -0.018f : -0.054f;
        scene.getCamera().setOffsetToTarget(-0.9f, -0.5f, 0f);
        scene.getCamera().setPitch(22f);
        scene.getCamera().setDistanceFromTarget(13.5f);
        scene.getCamera().setAngleAroundTarget(0f);
        scene.getSun().setPosition(-290f, 440f, 0f);
    }

    private static final int[] STARTS = {230, 230, 180, 270, 320, 180};
    private static final int[] LENGTHS = {30, 30, 36, 45, 40, 36};
    private int swingIndex, swingFrame;
    private WeaponTrailEffect activeSwing;

    private void prepareSwing(Scene scene) {
        benchmarkScene = scene;
        AnimatedModel actor = (AnimatedModel) scene.getCamera().getLookatTarget();
        if (frame == 0) {
            prepareCharacters(scene, 1);
            scene.clearAnimatedModels();
            scene.addAnimatedModel(actor);
            actor.setSubstitute("WuQi_.*", org.mini.g3d.animation.gltf2.loader.GLTFImporter.loadFile("/res/ani/swing/1.gltf"));
            scene.getCamera().setPositionSmoothingEnabled(false);
            scene.setVolumetricFog(false);
            actor.setRotY(145);
        }
        scene.getCamera().setOffsetToTarget(0f, 1.35f, 0f);
        scene.getCamera().setHeightOfLand(0);
        scene.getCamera().setAngleAroundTarget(0);
        scene.getCamera().setDistanceFromTarget(swingIndex == 3 || swingIndex == 4 ? 6.25f : 4.95f);
        scene.getCamera().setPitch(19);
    }

    void pose(AnimatedModel actor) {
        int clip = swingIndex == 5 ? 3 : Math.max(2, swingIndex + 1);
        actor.setAniClipIndex(clip);
        actor.setCurKeyFrame(STARTS[swingIndex] + Math.min(swingFrame, LENGTHS[swingIndex]-1));
        if (swingFrame == 0 && swingIndex > 0) {
            int[] colors = {0, 0xc4e4ff, 0xffb45a, 0x69ff90, 0x729aff, 0xffb45a};
            final WeaponTrailEffect trail = actor.weaponTrail("WuQi_.*", colors[swingIndex], swingIndex > 1);
            if (trail == null) throw new IllegalStateException("Missing weapon");
            activeSwing = trail;
            if (swingIndex == 5) {
                actor.clearNodeFlames();
                actor.setNodeGlow("WuQi_.*", 0, 0, 0, 0);
                ParticleMaster.clear();
            }
            if (swingIndex == 4) {
                actor.setNodeGlow("WuQi_.*", .2f, .5f, 1f, 2.4f);
                actor.setNodeFlame("WuQi_.*", GToolkit.getCachedImageFromJar("/res/textures/particle_whiteball.png"),
                        .2f,.5f,1f,1f,true);
            }
            // Pin the animation clock independently of framebuffer readback.
            final float step = swingIndex == 5 ? 1f/15 : 1f/30;
            ParticleMaster.addRibbon(new RibbonEffect() {
                public boolean update(float dt) { return trail.update(step); }
                public void draw(RibbonRenderer batch, int quality) { trail.draw(batch, quality); }
            }, true);
            trail.update(step);
        }
        if (swingFrame == LENGTHS[swingIndex] && activeSwing != null) activeSwing.stop();
    }

    private void prepareFlight(Scene scene, int view) {
        benchmarkScene = scene;
        prepareCharacters(scene, 1);
        AnimatedModel actor = (AnimatedModel) scene.getCamera().getLookatTarget();
        Vector3f start = actor.getPosition();
        actor.setRotY(90);
        scene.getCamera().setPositionSmoothingEnabled(false);
        scene.getCamera().setOffsetToTarget(3.5f, 1.4f, 0);
        scene.getCamera().setHeightOfLand(0);
        scene.getCamera().setDistanceFromTarget(7.2f);
        scene.getCamera().setPitch(14);
        scene.setVolumetricFog(false);
        Vector3f end = new Vector3f(start.x + 7, start.y, start.z);
        for (Iterator<AnimatedModel> it = scene.getAnimatedModelsIterator(); it.hasNext();) {
            AnimatedModel other = it.next();
            if (other != actor) {
                other.getPosition().set(end.x, end.y, end.z + (view == 10 ? 1.8f : 0));
                other.setRotY(270);
            }
        }
        if (frame % 4 != 0) return;
        ParticleMaster.clear();
        ParticleMaster.setRibbonQuality(view == 9 ? 1 : 4);
        FlightEffect.Style[] styles = FlightEffect.Style.values();
        int index = view < 6 ? view : view == 6 ? 3 : view == 7 || view == 9 ? 4 : view == 8 ? 1 : 2;
        final FlightEffect shot = new FlightEffect(start, () -> end, styles[index]);
        if (view == 10) end.z += 1.8f;
        shot.update(view >= 6 && view <= 8 ? shot.getDuration() + .105f : shot.getDuration() * .72f);
        ParticleMaster.addRibbon(new RibbonEffect() {
            public boolean update(float dt) { return true; }
            public void draw(RibbonRenderer batch, int quality) { shot.draw(batch, quality); }
        }, true);
    }

    private void prepareCharacters(Scene scene, int view) {
        AnimatedModel player = (AnimatedModel) scene.getCamera().getLookatTarget();
        if (frame == 0) {
            float floor = scene.getTerrain().getHeightOfTerrain(190f, 190f);
            AnimatedModel other = null;
            for (Iterator<AnimatedModel> it = scene.getAnimatedModelsIterator(); it.hasNext();) {
                AnimatedModel model = it.next();
                if (model != player) {
                    other = model;
                    break;
                }
            }
            scene.getWaters().clear();
            scene.clearGuis();
            scene.getEntitieMap().clear();
            scene.clearAnimatedModels();
            player.getPosition().set(190f, floor, 190f);
            player.setRotY(165f);
            scene.addAnimatedModel(player);
            if (other != null) {
                other.getPosition().set(188.5f, floor, 190f);
                other.setRotY(195f);
                other.setAniClipIndex(0);
                scene.addAnimatedModel(other);
            }
        }
        scene.setPbrEnabled(view != 0);
        scene.getCamera().setOffsetToTarget(-0.75f, -1f, 0f);
        scene.getCamera().setPitch(10f);
        scene.getCamera().setDistanceFromTarget(3.6f);
        scene.getCamera().setAngleAroundTarget(0f);
        scene.getSun().setPosition(-200f, 500f, 0f);
    }

    private void prepareObjects(Scene scene, int view) {
        float y = scene.getTerrain().getHeightOfTerrain(190f, 190f);
        if (frame == 0) {
            scene.getWaters().clear();
            scene.clearGuis();
            scene.clearAnimatedModels();
            scene.getEntitieMap().clear();
            captureLoader = new Loader();
            TexturedModel pine = GamePanel.loadTexturedModel("/res/models/pine.ply", "/res/textures/pine.png", 1, captureLoader);
            TexturedModel lamp = GamePanel.loadTexturedModel("/res/models/lamp.ply", "/res/textures/lamp.png", 1, captureLoader);
            TexturedModel fern = GamePanel.loadTexturedModel("/res/models/fern.ply", "/res/textures/fern_atlas_texture.png", 2, captureLoader);
            scene.addEntity(new Entity(pine, new Vector3f(194.4f, y, 192.6f), 0f, 0f, 0f, 1.1f));
            scene.addEntity(new Entity(lamp, new Vector3f(187.6f, y, 191.5f), 0f, 0f, 0f, 3.1f));
            scene.addEntity(new Entity(fern, 1, new Vector3f(194f, y, 189f), 0f, 0f, 0f, 1.4f));
            scene.addEntity(new Entity(fern, 2, new Vector3f(189.6f, y, 188.6f), 0f, 40f, 0f, 1.1f));
        }
        scene.setPbrEnabled(view != 1);
        scene.getCamera().getLookatTarget().getPosition().set(190f, y, 190f);
        scene.getCamera().setPitch(24f);
        scene.getCamera().setDistanceFromTarget(9.5f);
        scene.getCamera().setAngleAroundTarget(0f);
        scene.getSun().setPosition(-350f, 380f, -180f);
    }

    private void prepareGlow(Scene scene, int view) {
        Entity player = scene.getCamera().getLookatTarget();
        scene.getWaters().clear();
        if (crystalModel == null) {
            for (Iterator<AnimatedModel> it = scene.getAnimatedModelsIterator(); it.hasNext();) {
                AnimatedModel model = it.next();
                if (model != player) {
                    crystalBackgroundActor = model;
                    break;
                }
            }
            scene.clearAnimatedModels();
            scene.addAnimatedModel((AnimatedModel) player);
            if (crystalBackgroundActor != null) scene.addAnimatedModel(crystalBackgroundActor);
            scene.getEntitieMap().clear();
            // Loader owns the GL resources; retain it for the entire capture session.
            captureLoader = new Loader();
            crystalModel = GamePanel.loadTexturedModel("/res/models/i287_crystal.ply", "/res/textures/i287.png", 1, captureLoader);
            float[] opacities = {1f, .5f, .25f};
            for (int i = 0; i < crystals.length; i++) {
                float x = 190f + (i - 1) * 6f;
                float y = scene.getTerrain().getHeightOfTerrain(x, 186f);
                crystals[i] = new Entity(crystalModel, new Vector3f(x, y + .8f, 186f), 0f, 0f, 0f, 4f);
                crystals[i].setTransparency(opacities[i]);
                scene.addEntity(crystals[i]);
            }
            TexturedModel rock = captureLoader.loadTexturedModel("/res/models/sball.ply", "/res/textures/sball.png", 1);
            occluder = new Entity(rock, new Vector3f(196f, 19.4f, 182f), 0f, 0f, 0f, 4f);
        }
        float floor = scene.getTerrain().getHeightOfTerrain(190f, 190f);
        player.getPosition().set(190f, floor, 190f);
        player.setScale(1.5f);
        if (crystalBackgroundActor != null) {
            crystalBackgroundActor.getPosition().set(196f, floor, 190f);
            crystalBackgroundActor.setScale(1.5f);
        }
        scene.getCamera().setLookatTarget(player);
        scene.getCamera().setPitch(26f);
        scene.getCamera().setDistanceFromTarget(21f);
        scene.getCamera().setAngleAroundTarget(0f);
        if (view == 2 && frame % 4 == 0) scene.addEntity(occluder);
    }

    /** A visual load scene, including the old >2000-instance failure and mixed states. */
    private void prepareParticles(Scene scene, int view) {
        if (frame % 4 != 0) return;
        if (frame == 0) savedParticleBudget = ParticleMaster.getMaxParticles();
        EffectMaster.cleanUp();
        ParticleMaster.clear();
        System.out.println("PARTICLE_CAPTURE cleared: live=" + ParticleMaster.getActiveCount()
                + " batches=" + ParticleMaster.getParticles().size() + " pool=" + ParticleMaster.getPooledCount());
        ParticleMaster.setMaxParticles(view == 2 ? 2500 : savedParticleBudget);
        float floor = scene.getTerrain().getHeightOfTerrain(190f, 186f);
        Emitter sparks = particleEmitter("particle_whiteball.png", true, true,
                184f, floor + 3f, 186f, .13f, new Vector4f(1f, .55f, .12f, .65f));
        sparks.locationError.set(2f, 2f, 1f);
        sparks.min = 2400;
        sparks.terminate();
        // Same image: ordinary alpha, additive, and overlay must remain different batches.
        Emitter smoke = particleEmitter("particle_whiteball.png", false, true,
                190f, floor + 3f, 186f, 5f, new Vector4f(.1f, .5f, 1f, .6f));
        smoke.min = 1;
        smoke.terminate();
        Emitter smoke2 = particleEmitter("particle_redball.png", false, true,
                190.5f, floor + 3f, 184f, 4f, new Vector4f(1f, .3f, .2f, .6f));
        smoke2.min = 1;
        smoke2.terminate();
        Emitter overlay = particleEmitter("particle_whiteball.png", true, false,
                196f, floor + 3f, 185f, 1f, new Vector4f(.1f, 1f, .5f, .8f));
        overlay.min = 1;
        overlay.terminate();
        // Also exercise the same image with another atlas row count.
        Emitter atlas = particleEmitter("particle_whiteball.png", true, true,
                194f, floor + 4f, 185f, .5f, new Vector4f(1f, 1f, 1f, .6f));
        atlas.setImg(atlas.getImg(), 2, true, true);
        atlas.fps = 12;
        atlas.min = 1;
        atlas.terminate();
        expiredEmitter = particleEmitter("particle_00.png", true, true,
                190f, floor + 3f, 186f, 1f, new Vector4f(1f, 1f, 1f, 1f));
        expiredEmitter.particleLife = .001f;
        expiredEmitter.min = 2;
        expiredEmitter.terminate();
        limitedEmitter = particleEmitter("particleStar.png", true, true,
                196f, floor + 3f, 186f, .2f, new Vector4f(.2f, 1f, .6f, .8f));
        limitedEmitter.locationError.set(1f, 1f, 1f);
        limitedEmitter.pps = 100000f;
        limitedEmitter.maxAlive = view == 2 ? 500 : 64;
        Effect effect = new Effect(); // A valid effect with no controllers.
        effect.emitters.add(limitedEmitter);
        EffectMaster.add(effect);
        System.out.println("PARTICLE_CAPTURE burst=" + sparks.getAliveCount()
                + " budget=" + ParticleMaster.getMaxParticles());
    }

    private Emitter particleEmitter(String image, boolean additive, boolean depth,
                                    float x, float y, float z, float scale, Vector4f color) {
        Emitter emitter = new Emitter();
        emitter.setImg(GToolkit.getCachedImageFromJar("/res/textures/" + image), 1, additive, depth);
        emitter.location = new Vector3f(x, y, z);
        emitter.scale = scale;
        emitter.particleLife = 1000f;
        emitter.color.set(color);
        emitter.startup();
        return emitter;
    }

    private void preparePlatform(Scene scene, int view) {
        // The flat fixture floor would otherwise sit below the demo's large water plane.
        scene.getWaters().clear();
        Entity player = scene.getCamera().getLookatTarget();
        if (frame == 0) {
            originalX = player.getPosition().x;
            originalZ = player.getPosition().z;
        }
        float z = view == 2 ? originalZ - 12f : originalZ;
        player.getPosition().set(originalX, scene.getTerrain().getHeightOfTerrain(originalX, z), z);
        scene.getCamera().setLookatTarget(player);
        scene.getCamera().setPitch(38f);
        scene.getCamera().setAngleAroundTarget(view == 1 ? 28f : 0f);
        scene.getCamera().setDistanceFromTarget(32f);
        // Characters spread beside the player, outside a player-only reveal hole.
        int index = 0;
        float[] offsets = {-10f, -6f, -3f, 3f, 6f, 10f};
        for (Iterator<AnimatedModel> it = scene.getAnimatedModelsIterator(); it.hasNext() && index < offsets.length;) {
            AnimatedModel model = it.next();
            if (model == player) continue;
            float x = originalX + offsets[index];
            float enemyZ = originalZ + (index % 2 == 0 ? 1f : 4f);
            model.getPosition().set(x, scene.getTerrain().getHeightOfTerrain(x, enemyZ), enemyZ);
            model.setRotY(0f);
            index++;
        }
    }

    void capture(MainFrameBuffer fbo) {
        int renderError = glGetError();
        if (renderError != GL_NO_ERROR) {
            System.out.println("SCENE_CAPTURE render GL error at frame " + frame + ": " + renderError);
            throw new RuntimeException("Render GL error: " + renderError);
        }
        frame++;
        if (swingBench) {
            if (frame == 4) {
                SwingBenchmark.run(fbo, benchmarkScene);
                System.exit(0);
            }
            return;
        }
        if (hit != null && hit.benchmark) {
            if (frame == 4) {
                hit.run(fbo);
                System.exit(0);
            }
            return;
        }
        boolean sequence = swing || (hit != null && hit.film);
        if (!sequence && frame % 4 != 0) return;
        if (flightBench) {
            FlightBenchmark.run(fbo, benchmarkScene);
            System.exit(0);
            return;
        }
        int view = frame / 4 - 1;
        if (particles) {
            System.out.println("PARTICLE_CAPTURE view=" + view + " live=" + ParticleMaster.getActiveCount()
                    + " emitterLive=" + limitedEmitter.getAliveCount()
                    + " expiredLive=" + expiredEmitter.getAliveCount()
                    + " batches=" + ParticleMaster.getParticles().size()
                    + " pool=" + ParticleMaster.getPooledCount());
        }
        int width = fbo.getTexWidth(), height = fbo.getTexHeight();
        byte[] pixels = new byte[width * height * 4];
        fbo.begin();
        try {
            glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels, 0);
            int error = glGetError();
            if (error != GL_NO_ERROR) throw new RuntimeException("Capture GL error: " + error);
        } finally {
            fbo.end();
        }
        // Uncompressed BGRA TGA, bottom-left origin, matching OpenGL readback.
        for (int i = 0; i < pixels.length; i += 4) {
            byte red = pixels[i];
            pixels[i] = pixels[i + 2];
            pixels[i + 2] = red;
        }
        byte[] header = new byte[18];
        header[2] = 2;
        header[12] = (byte) width;
        header[13] = (byte) (width >> 8);
        header[14] = (byte) height;
        header[15] = (byte) (height >> 8);
        header[16] = 32;
        header[17] = 8;
        String[] names = lighting ? LIGHT_VIEWS : characters ? CHARACTER_VIEWS : objects ? OBJECT_VIEWS : brdf ? BRDF_VIEWS : terrain ? TERRAIN_VIEWS : particles ? PARTICLE_VIEWS : glow ? GLOW_VIEWS : platform ? PLATFORM_VIEWS : VIEWS;
        if (flight) names = FLIGHT_VIEWS;
        if (hit != null) names = HitDemo.VIEWS;
        File output = new File(directory, (sequence ? String.valueOf(frame-1) : names[view]) + ".tga");
        try (FileOutputStream stream = new FileOutputStream(output)) {
            stream.write(header);
            stream.write(pixels);
            System.out.println("SCENE_CAPTURE " + output.getAbsolutePath());
        } catch (Exception ex) {
            throw new RuntimeException("Cannot write scene capture", ex);
        }
        if (hit != null && hit.film) {
            if (frame >= HitDemo.FRAMES) System.exit(0);
            return;
        }
        if (swing) {
            swingFrame += swingIndex == 5 ? 2 : 1;
            if (swingFrame >= LENGTHS[swingIndex] + 7) {
                swingFrame = 0;
                if (++swingIndex == LENGTHS.length) System.exit(0);
            }
            return;
        }
        if (view == names.length - 1) {
            if (particles) {
                EffectMaster.cleanUp();
                ParticleMaster.clear();
                ParticleMaster.setMaxParticles(savedParticleBudget);
                System.out.println("PARTICLE_CAPTURE final cleanup: live=" + ParticleMaster.getActiveCount()
                        + " batches=" + ParticleMaster.getParticles().size()
                        + " emitterLive=" + limitedEmitter.getAliveCount());
            }
            System.exit(0);
        }
    }
}
