package g3dtest.game;

import org.mini.g3d.animation.AnimatedModel;
import org.mini.g3d.core.MainFrameBuffer;
import org.mini.g3d.core.Scene;
import org.mini.g3d.particles.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.mini.gl.GL.*;

/** Isolate trail sampling, tessellation, submission and fill on a shared real sword pose. */
final class SwingBenchmark {
    static void run(MainFrameBuffer fbo, Scene scene) {
        AnimatedModel actor = (AnimatedModel) scene.getCamera().getLookatTarget();
        RibbonRenderer batch = new RibbonRenderer();
        List<RibbonEffect> effects = new ArrayList<>();
        long[] cpu = new long[60], sync = new long[60];
        fbo.begin();
        try {
            // Warm miniJVM's JIT before measuring the first (low quality) group.
            for (int i = 0; i < 96; i++) effects.add(actor.weaponTrail("WuQi_.*", 0xffb45a, true));
            for (int frame = 0; frame < 120; frame++) {
                actor.setCurKeyFrame(230 + Math.abs(frame%58 - 29));
                glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
                for (int i = 0; i < effects.size(); i++) effects.get(i).update(1f/30);
                batch.render(scene.getCamera(), effects, 4);
            }
            for (int level = 1; level <= 4; level++) {
                for (int count = 1; count <= (32 << (level-1)); count = count == 1 ? 16 : count*2) {
                    effects.clear();
                    for (int i = 0; i < count; i++) effects.add(actor.weaponTrail("WuQi_.*", 0xffb45a, true));
                    int drawn = 0, maxDraws = 0;
                    for (int frame = -15; frame < cpu.length; frame++) {
                        // Ping-pong the same clip without jumping across the loop boundary.
                        actor.setCurKeyFrame(230 + Math.abs((frame+58)%58 - 29));
                        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
                        glFinish();
                        long start = System.nanoTime();
                        for (int i = 0; i < count; i++) effects.get(i).update(1f/30);
                        batch.render(scene.getCamera(), effects, level);
                        long submitted = System.nanoTime();
                        glFinish();
                        long done = System.nanoTime();
                        if (frame >= 0) {
                            cpu[frame] = submitted-start;
                            sync[frame] = done-start;
                            if (batch.getDrawCalls() > 0) drawn++;
                            maxDraws = Math.max(maxDraws, batch.getDrawCalls());
                        }
                    }
                    Arrays.sort(cpu);
                    Arrays.sort(sync);
                    System.out.println("SWING_PERF level="+level+" count="+count+" active="+drawn+" draws="+maxDraws
                            +" cpu_ns="+cpu[30]+" p95_ns="+cpu[56]+" sync_ns="+sync[30]);
                    if (drawn == 0 || glGetError() != GL_NO_ERROR) throw new IllegalStateException("Swing render error");
                }
            }
        } finally {
            batch.cleanUp();
            fbo.end();
        }
    }
}
