package g3dtest.game;

import org.mini.g3d.core.MainFrameBuffer;
import org.mini.g3d.core.Scene;
import org.mini.g3d.core.vector.Vector3f;
import org.mini.g3d.particles.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static org.mini.gl.GL.*;

/** Opt-in capture.scene=flight-bench. Runs separately from the normal game loop. */
final class FlightBenchmark {
    static void run(MainFrameBuffer fbo, Scene scene) {
        RibbonRenderer batch = new RibbonRenderer();
        Vector3f origin = scene.getCamera().getLookatTarget().getPosition();
        FlightEffect.Style[] styles = FlightEffect.Style.values();
        List<RibbonEffect> shots = new ArrayList<>();
        long[] cpu = new long[40], total = new long[40];
        fbo.begin();
        try {
            for (int level = 1; level <= 4; level++) {
                for (int count = 16; count <= (32 << (level-1)); count *= 2) {
                    for (int phase = 0; phase < 2; phase++) {
                        shots.clear();
                        for (int i = 0; i < count; i++) {
                            float z = origin.z + ((i*7)%13 - 6)*.23f;
                            Vector3f a = new Vector3f(origin.x, origin.y, z);
                            Vector3f b = new Vector3f(a.x + 7, a.y, z);
                            FlightEffect shot = new FlightEffect(a, () -> b, styles[i%styles.length]);
                            shot.update(shot.getDuration() * (phase == 0 ? .2f + (i%11)*.04f : 1f));
                            shots.add(shot);
                        }
                        for (int frame = -10; frame < cpu.length; frame++) {
                            glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
                            glFinish();
                            long start = System.nanoTime();
                            for (int i = 0; i < count; i++) {
                                if (!shots.get(i).update(.0015f)) throw new IllegalStateException("expired");
                            }
                            batch.render(scene.getCamera(), shots, level);
                            long submitted = System.nanoTime();
                            glFinish();
                            long done = System.nanoTime();
                            if (frame >= 0) {
                                cpu[frame] = submitted-start;
                                total[frame] = done-start;
                            }
                        }
                        Arrays.sort(cpu);
                        Arrays.sort(total);
                        System.out.println("FLIGHT_PERF level=" + level + " count=" + count + " phase=" + phase
                                + " draws=" + batch.getDrawCalls() + " cpu_ns=" + cpu[20]
                                + " p95_ns=" + cpu[37] + " sync_ns=" + total[20]);
                    }
                }
            }
            if (glGetError() != GL_NO_ERROR) throw new IllegalStateException("Flight render error");
        } finally {
            batch.cleanUp();
            fbo.end();
        }
    }
}
