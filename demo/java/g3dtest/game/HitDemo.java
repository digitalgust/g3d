package g3dtest.game;

import org.mini.g3d.animation.AnimatedModel;
import org.mini.g3d.animation.AnimatedModelRenderer;
import org.mini.g3d.animation.HitFlash;
import org.mini.g3d.animation.HitFlash.Profile;
import org.mini.g3d.animation.gltf2.ExportJointsKeyFrameMatrics;
import org.mini.g3d.animation.gltf2.loader.GLTFImporter;
import org.mini.g3d.animation.gltf2.loader.data.GLTF;
import org.mini.g3d.core.*;
import org.mini.g3d.core.vector.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.mini.gl.GL.*;

/** Deterministic capture and stress test. capture.scene=hit, hit-film or hit-bench. */
final class HitDemo {
    static final String[] VIEWS = {"base", "normal", "critical", "fade", "rest", "legacy",
            "boss", "focus", "burst", "grid", "night"};
    static final int FRAMES = 180;
    final boolean film, benchmark;
    private final List<AnimatedModel> models = new ArrayList<>();
    private Scene scene;
    private GLTF monster;
    private int layout = -1, time, view;

    static HitDemo create(String mode) {
        if ("hit".equals(mode) || "hit-bench".equals(mode) || "hit-film".equals(mode)) return new HitDemo(mode);
        return null;
    }

    private HitDemo(String mode) {
        film = "hit-film".equals(mode);
        benchmark = "hit-bench".equals(mode);
    }

    boolean night(int frame) { return !film && frame / 4 == 10; }

    private void add(AnimatedModel model, float x, float z, float angle, float scale) {
        model.getPosition().set(190+x, scene.getTerrain().getHeightOfTerrain(190+x, 190+z), 190+z);
        model.setRotY(angle);
        model.setScale(scale);
        model.getShadowNode().setScale(scale);
        model.setAnimationTimeScale(0);
        models.add(model);
        scene.addAnimatedModel(model);
    }

    private AnimatedModel actor(GLTF gltf) {
        AnimatedModel anchor = (AnimatedModel) scene.getCamera().getLookatTarget();
        return new Player(gltf, new Vector3f(), 0, 0, 0, 1, anchor.getShadowNode().getModel());
    }

    private AnimatedModel target(Profile profile) {
        AnimatedModel m = actor(monster);
        m.setHitFlash(new HitFlash(profile));
        return m;
    }

    // 0 single, 1 boss, 2 raid, 3 same-mesh instancing grid
    private void arrange(int kind) {
        boolean grid = kind == 3, raid = kind == 2;
        Camera camera = scene.getCamera();
        camera.setOffsetToTarget(0, grid ? .7f : raid ? .65f : kind == 1 ? 1.8f : 1.1f, 0);
        camera.setHeightOfLand(0);
        camera.setAngleAroundTarget(0);
        camera.setPitch(grid ? 56 : raid ? 37 : 13);
        camera.setDistanceFromTarget(grid ? 28f : raid ? 9.5f : kind == 1 ? 6.5f : 4.2f);
        if (kind == layout) return;
        layout = kind;
        scene.clearAnimatedModels();
        models.clear();
        if (grid) {
            for (int i = 0; i < 100; i++)
                add(target(Profile.NORMAL), (i%10-4.5f)*1.8f, (i/10-4.5f)*1.8f, 160, .55f);
            return;
        }
        add(target(kind == 0 ? Profile.NORMAL : Profile.BOSS), 0, 0, 160, kind == 0 ? .65f : 1.2f);
        if (!raid) return;
        GLTF attacker = ((AnimatedModel) camera.getLookatTarget()).getGltf();
        GLTF sword = GLTFImporter.loadFile("/res/ani/swing/1.gltf");
        for (int i = 0; i < 20; i++) {
            AnimatedModel actor = actor(attacker);
            actor.setSubstitute("WuQi_.*", sword);
            float angle = (i * 7 % 20 + .5f) * 18;
            double radians = Math.toRadians(angle);
            float radius = i%2 == 0 ? 2.75f : 3.65f;
            add(actor, radius*(float)Math.sin(radians), radius*(float)Math.cos(radians), angle+180, .76f);
        }
    }

    void prepare(Scene scene, int frame) {
        if (frame == 0) {
            this.scene = scene;
            String path = "/res/ani/hit/monster119";
            monster = GLTFImporter.loadFile(path+".gltf");
            if (monster.getAniGroup() == null)
                ExportJointsKeyFrameMatrics.export(monster, GLTFImporter.loadAniGroup(path+"_ani.json"));
            scene.setNearbyDetailedShadowCount(0);
            scene.getCamera().setPositionSmoothingEnabled(false);
            scene.setVolumetricFog(false);
        }
        view = film ? (frame < 60 ? 0 : frame < 120 ? 7 : 8) : frame / 4;
        time = film ? frame%60 * 1000 / 30 : 0;
        scene.setPbrEnabled(view != 5);
        scene.getSun().setPosition(-200, 500, -280);
        arrange(view == 9 ? 3 : view == 7 || view == 8 ? 2 : view == 6 || view == 10 ? 1 : 0);
    }

    void pose() {
        // Set the pulse just before renderScene refreshes the display clock.
        long now = System.currentTimeMillis();
        HitFlash flash = models.get(0).getHitFlash();
        flash.clear();
        if (layout == 3) {
            for (int i = 0; i < models.size(); i++) {
                HitFlash f = models.get(i).getHitFlash();
                f.clear();
                if (i%3 != 0) f.trigger(now, i%3 == 2);
            }
        } else if (layout == 2) {
            // Replay event timestamps against the current display clock, independent of readback speed.
            for (int t = 0; t <= time; t += 25) {
                if (view == 7) flash.trigger(now-time+t, t/25%7 == 3);
                else if (t%500 == 0)
                    for (int i = 0; i < 20; i++) flash.trigger(now-time+t, i == 19);
            }
        } else if (film) {
            if (time >= 400) flash.trigger(now-time+400, false);
            if (time >= 1200) flash.trigger(now-time+1200, true);
        } else if (view != 0) {
            flash.trigger(now-(view == 3 ? 100 : view == 4 ? 210 : 0), view != 1);
        }
        if (layout != 2) return;
        boolean burst = view == 8;
        models.get(0).setCurKeyFrame(90 + (time * 30 / 1000)%34);
        for (int i = 0; i < 20; i++) {
            int phase = (time + 750 - (burst ? 0 : i*25))%500;
            models.get(i+1).setCurKeyFrame(230 + phase*30/500);
        }
    }

    private static void stress(Profile profile, int simultaneous, boolean allCritical) {
        HitFlash flash = new HitFlash(profile);
        int events = 0, pulses = 0, peak = 0, last = -1000, longest = 0, streak = 0;
        for (int t = 0; t < 10000; t++) {
            if (t % (25*simultaneous) == 0) {
                for (int i = 0; i < simultaneous; i++) {
                    boolean critical = allCritical || events%7 == 3;
                    if (flash.trigger(t, critical)) {
                        if (profile == Profile.BOSS && t-last < 280) throw new AssertionError("Boss cooldown");
                        last = t;
                        pulses++;
                    }
                    events++;
                }
            }
            int value = Math.abs(flash.sample(t));
            peak = Math.max(peak, value);
            streak = value == 0 ? 0 : streak+1;
            longest = Math.max(longest, streak);
            if (t-last >= 200 && value != 0) throw new AssertionError("Pulse prolonged");
        }
        if (events != 400 || longest > 200 || peak == 0 || (profile == Profile.BOSS &&
                (peak > 400 || pulses != (simultaneous == 20 ? 20 : 34)))) throw new AssertionError("Pulse budget");
        System.out.println("HIT_EVENTS profile="+profile+" burst="+simultaneous+" allCrit="+allCritical
                +" hits="+events+" pulses="+pulses+" longest_ms="+longest+" peak="+peak);
    }

    void run(MainFrameBuffer fbo) {
        stress(Profile.NORMAL, 1, true);
        stress(Profile.ELITE, 1, false);
        stress(Profile.BOSS, 1, false);
        stress(Profile.BOSS, 1, true);
        stress(Profile.BOSS, 20, false);
        HitFlash flash = new HitFlash(Profile.BOSS);
        flash.trigger(0, false);
        flash.trigger(45, true);
        if (flash.sample(45) >= 0 || flash.sample(200) != 0 || flash.trigger(279, true)
                || !flash.trigger(280, false)) throw new AssertionError("Critical upgrade");
        long[] burstNs = new long[1000];
        for (int i = -1000; i < burstNs.length; i++) {
            flash.clear();
            long start = System.nanoTime();
            for (int player = 0; player < 20; player++) flash.trigger(player == 19);
            long elapsed = System.nanoTime()-start;
            if (i >= 0) burstNs[i] = elapsed;
        }
        Arrays.sort(burstNs);
        System.out.println("HIT_MERGE events=20 median_ns="+burstNs[500]+" p95_ns="+burstNs[949]);
        System.out.println("HIT_FBO "+fbo.getTexWidth()+"x"+fbo.getTexHeight());
        AnimatedModelRenderer renderer = new AnimatedModelRenderer();
        fbo.begin();
        try {
            for (int kind = 1; kind <= 3; kind++) {
                arrange(kind);
                scene.getCamera().update();
                for (AnimatedModel actor : models) actor.update();
                view = 7;
                pose();
                int batches = 0;
                long[][] cpu = new long[2][120], sync = new long[2][120];
                for (int iteration = -80; iteration < 120; iteration++) {
                    // Paired samples, reverse order every other pair.
                    for (int pass = 0; pass < 2; pass++) {
                        int on = pass ^ (iteration & 1);
                        for (AnimatedModel actor : models) {
                            HitFlash hit = actor.getHitFlash();
                            if (hit == null) continue;
                            hit.clear();
                            if (on == 1) hit.trigger(DisplayManager.getCurrentTime(), true);
                        }
                        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
                        glFinish();
                        long start = System.nanoTime();
                        renderer.render(scene.getCamera(), models.iterator(), scene);
                        long submitted = System.nanoTime();
                        glFinish();
                        long done = System.nanoTime();
                        if (iteration >= 0) {
                            cpu[on][iteration] = submitted-start;
                            sync[on][iteration] = done-start;
                        }
                        int count = renderer.getLastBatchCount();
                        if (count == 0 || (batches != 0 && count != batches)) throw new AssertionError("Batch mismatch");
                        batches = count;
                    }
                }
                if (glGetError() != GL_NO_ERROR) throw new IllegalStateException("Hit render error");
                for (int on = 0; on < 2; on++) {
                    Arrays.sort(cpu[on]);
                    Arrays.sort(sync[on]);
                    System.out.println("HIT_PERF models="+models.size()+" active="+on+" batches="+batches
                            +" cpu_ns="+cpu[on][60]+" p95_ns="+cpu[on][113]+" sync_ns="+sync[on][60]
                            +" sync95_ns="+sync[on][113]);
                }
            }
        } finally {
            fbo.end();
        }
    }
}
