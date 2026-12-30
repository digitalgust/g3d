package org.mini.g3d.particles;

import org.mini.g3d.core.ICamera;
import org.mini.g3d.core.ShaderProgram;
import org.mini.g3d.core.util.Loader;
import org.mini.g3d.core.vector.Vector3f;
import java.util.List;
import static org.mini.gl.GL.*;

/** Streams camera-facing ribbons and soft sparks into a single additive strip. */
public final class RibbonRenderer extends ShaderProgram {
    private static final int STRIDE = 9;
    private final float[] data = new float[8192 * STRIDE];
    private final Loader loader = new Loader();
    private final int[] vao = new int[1], mask = new int[1];
    private final ParticleView frustum = new ParticleView();
    private final int buffer;
    private float[] view;
    private int projection, used;
    private int drawCalls;
    private float red, green, blue;

    public RibbonRenderer() {
        super("/org/mini/g3d/res/shader/ribbonVertex.glsl", "/org/mini/g3d/res/shader/ribbonFragment.glsl");
        buffer = loader.createEmptyFloatVbo(data.length);
        glGenVertexArrays(1, vao, 0);
        glBindVertexArray(vao[0]);
        glBindBuffer(GL_ARRAY_BUFFER, buffer);
        attribute(0, 3, 0);
        attribute(1, 2, 3);
        attribute(2, 4, 5);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindVertexArray(0);
    }

    private void attribute(int id, int size, int offset) {
        glVertexAttribPointer(id, size, GL_FLOAT, GL_FALSE, STRIDE * 4, null, offset * 4);
        glEnableVertexAttribArray(id);
    }

    protected void bindAttributes() {
        bindAttribute(0, "eyePosition");
        bindAttribute(1, "edge");
        bindAttribute(2, "tint");
    }

    protected void getAllUniformLocations() {
        projection = getUniformLocation("projectionMatrix");
    }

    public void render(ICamera camera, List<RibbonEffect> effects, int quality) {
        drawCalls = 0;
        if (effects.isEmpty()) return;
        view = camera.getViewMatrix().mat;
        frustum.update(camera);
        int cull = glIsEnabled(GL_CULL_FACE), depth = glIsEnabled(GL_DEPTH_TEST), blend = glIsEnabled(GL_BLEND);
        glGetBooleanv(GL_DEPTH_WRITEMASK, mask, 0);
        start();
        glBindVertexArray(vao[0]);
        glDisable(GL_CULL_FACE);
        glEnable(GL_DEPTH_TEST);
        glDepthMask(GL_FALSE);
        glEnable(GL_BLEND);
        glBlendEquation(GL_FUNC_ADD);
        glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE, GL_ZERO, GL_ONE);
        try {
            loadMatrix(projection, camera.getProjectionMatrix());
            for (int i = 0; i < effects.size(); i++) effects.get(i).draw(this, quality);
            flush();
        } finally {
            used = 0;
            glBindVertexArray(0);
            stop();
            if (cull == GL_TRUE) glEnable(GL_CULL_FACE);
            if (depth != GL_TRUE) glDisable(GL_DEPTH_TEST);
            glDepthMask(mask[0] != 0 ? GL_TRUE : GL_FALSE);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
            if (blend != GL_TRUE) glDisable(GL_BLEND);
        }
    }

    private void flush() {
        if (used == 0) return;
        loader.updateVbo(buffer, data, used);
        glDrawArrays(GL_TRIANGLE_STRIP, 0, used / STRIDE);
        drawCalls++;
        used = 0;
    }

    public int getDrawCalls() { return drawCalls; }

    public boolean visible(Vector3f center, float radius) {
        return frustum.visible(center, radius);
    }

    // Join strips with two degenerate vertices, duplicating the last and first endpoints.
    private int begin(int vertices, int rgb) {
        if (used + (vertices + 2) * STRIDE > data.length) flush();
        red = ((rgb >> 16) & 255) / 255f;
        green = ((rgb >> 8) & 255) / 255f;
        blue = (rgb & 255) / 255f;
        if (used != 0) {
            System.arraycopy(data, used - STRIDE, data, used, STRIDE);
            used += STRIDE * 2;
        }
        return used;
    }

    private void vertex(float x, float y, float z, float u, float v, float a) {
        data[used++] = x; data[used++] = y; data[used++] = z;
        data[used++] = u; data[used++] = v;
        data[used++] = red; data[used++] = green; data[used++] = blue; data[used++] = a;
    }

    private float eye(int i, float x, float y, float z) {
        return view[i]*x + view[i+4]*y + view[i+8]*z + view[i+12];
    }

    public void glow(float x, float y, float z, float radius, int rgb, float opacity) {
        if (opacity <= 0 || radius <= 0) return;
        int first = begin(4, rgb);
        float a = eye(0,x,y,z), b = eye(1,x,y,z), c = eye(2,x,y,z);
        vertex(a-radius,b-radius,c,-1,-1,opacity);
        vertex(a+radius,b-radius,c, 1,-1,opacity);
        vertex(a-radius,b+radius,c,-1, 1,opacity);
        vertex(a+radius,b+radius,c, 1, 1,opacity);
        if (first > 0) System.arraycopy(data, first, data, first-STRIDE, STRIDE);
    }

    /** Interleaved world XYZ points, newest first. Radius and opacity taper to zero. */
    public void trail(float[] points, int count, float radius, int rgb, float opacity) {
        if (count < 2 || opacity <= 0) return;
        if (count > data.length / (2 * STRIDE) || count > points.length / 3)
            throw new IllegalArgumentException("Invalid ribbon length");
        int first = begin(2 * count, rgb);
        float nx = 0, ny = 1;
        for (int i = 0; i < count; i++) {
            int j = 3*i, prev = Math.max(0, j-3), next = Math.min(j+3, 3*count-3);
            float dx = points[next]-points[prev], dy = points[next+1]-points[prev+1], dz = points[next+2]-points[prev+2];
            float tx = view[0]*dx + view[4]*dy + view[8]*dz;
            float ty = view[1]*dx + view[5]*dy + view[9]*dz;
            float len = tx*tx + ty*ty;
            if (len > 1e-9f) {
                float inv = 1f / (float)Math.sqrt(len);
                if (i > 0 && tx*ny - ty*nx < 0) inv = -inv;
                nx = -ty*inv; ny = tx*inv;
            }
            float x = points[j], y = points[j+1], z = points[j+2];
            float a = eye(0,x,y,z), b = eye(1,x,y,z), c = eye(2,x,y,z);
            float f = 1f - (float)i / (count-1);
            float r = radius * f;
            vertex(a + nx*r, b + ny*r, c, -1, 0, opacity*f);
            vertex(a - nx*r, b - ny*r, c,  1, 0, opacity*f);
        }
        if (first > 0) System.arraycopy(data, first, data, first-STRIDE, STRIDE);
    }

    // Width follows the actual blade instead of the camera. Fade toward the hilt.
    void blade(float[] roots, float[] tips, int count, int rgb, float opacity) {
        int first = begin(2 * count, rgb);
        for (int i = 0; i < count; i++) {
            float fade = 1f - (float)i / (count - 1);
            int j = i * 3;
            bladeVertex(roots, j, .98f, 0f);
            bladeVertex(tips, j, .28f, opacity * fade);
        }
        if (first > 0) System.arraycopy(data, first, data, first-STRIDE, STRIDE);
    }

    private void bladeVertex(float[] points, int j, float u, float alpha) {
        float x = points[j], y = points[j+1], z = points[j+2];
        vertex(eye(0,x,y,z), eye(1,x,y,z), eye(2,x,y,z), u, 0, alpha);
    }

    public void cleanUp() {
        if (vao[0] == 0) return;
        glDeleteVertexArrays(1, vao, 0);
        vao[0] = 0;
        loader.cleanUp();
        super.cleanUp();
    }
}
