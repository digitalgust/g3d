package org.mini.g3d.core;

import org.mini.g3d.terrain.Terrain;
import org.mini.util.SysLog;

/** Static irradiance and brightness-weighted incoming direction, in X/Z/Y texture order. */
final class LightVolume {
    static final int MAX_LIGHTS = 10;
    final float[] positions = new float[4 * MAX_LIGHTS]; // xyz, radius
    final float[] colors = new float[4 * MAX_LIGHTS]; // linear rgb, halo
    int count, glowCount;
    int width, depth, height;
    float minX, minZ, minY, sizeX, sizeZ, sizeY;
    byte[] radiance, direction;

    LightVolume(MapLighting.Lamp[] lamps, Terrain terrain) {
        float scale = terrain.getMapScale();
        float maxX = -Float.MAX_VALUE, maxY = maxX, maxZ = maxX;
        minX = minY = minZ = Float.MAX_VALUE;
        for (MapLighting.Lamp lamp : lamps) {
            if (count == MAX_LIGHTS) {
                SysLog.warn("G3D|Using the first " + MAX_LIGHTS + " map lights");
                break;
            }
            if (lamp == null || lamp.color == null || lamp.color.length < 3 || !(lamp.radius > 0)
                    || !(lamp.intensity > 0) || !(lamp.x >= 0 && lamp.x < terrain.getCols())
                    || !(lamp.z >= 0 && lamp.z < terrain.getRows())) continue;
            int i = count * 4;
            float x = lamp.x * scale, z = lamp.z * scale;
            float y = terrain.getHeightOfTerrain(x, z) + lamp.height;
            float r = lamp.radius;
            positions[i] = x;
            positions[i+1] = y;
            positions[i+2] = z;
            positions[i+3] = r;
            for (int c = 0; c < 3; c++) {
                float v = Math.max(0, Math.min(1, lamp.color[c]));
                colors[i+c] = v * v * lamp.intensity;
            }
            colors[i+3] = Math.max(0, lamp.glow);
            minX = Math.min(minX, x - r);
            minY = Math.min(minY, y - r);
            minZ = Math.min(minZ, z - r);
            maxX = Math.max(maxX, x + r);
            maxY = Math.max(maxY, y + r);
            maxZ = Math.max(maxZ, z + r);
            count++;
        }
        if (count == 0) return;
        // Fit only the lit region, with an empty border. Never exceed 2 MiB for both maps.
        sizeX = maxX - minX;
        sizeY = maxY - minY;
        sizeZ = maxZ - minZ;
        width = Math.min(128, Math.max(16, (int) Math.ceil(sizeX * 2)));
        depth = Math.min(128, Math.max(16, (int) Math.ceil(sizeZ * 2)));
        height = 16;
        float sx = sizeX / (width - 2), sz = sizeZ / (depth - 2), sy = sizeY / (height - 2);
        minX -= sx;
        minZ -= sz;
        minY -= sy;
        sizeX = sx * width;
        sizeZ = sz * depth;
        sizeY = sy * height;
        radiance = new byte[width * depth * height * 4];
        direction = new byte[radiance.length];
        // Bake every light in order. Only visible halos need instances in the later draw.
        for (int i = 0; i < count * 4; i += 4) {
            addLamp(i, sx, sz, sy);
            if (colors[i+3] <= 0) continue;
            int dst = glowCount++ * 4;
            if (dst != i) {
                System.arraycopy(positions, i, positions, dst, 4);
                System.arraycopy(colors, i, colors, dst, 4);
            }
        }
    }

    private void addLamp(int i, float sx, float sz, float sy) {
        float x = positions[i] - minX, y = positions[i+1] - minY, z = positions[i+2] - minZ;
        float r = positions[i+3], r2 = r * r;
        float peak = Math.max(colors[i], Math.max(colors[i+1], colors[i+2]));
        if (peak <= 0) return;
        // Visit only texels inside this light's bounding box. Byte zero is unlit in both maps.
        for (int h = (int)((y-r)/sy); h < height && h*sy < y+r; h++) {
            float dy = y - (h+0.5f)*sy;
            for (int j = (int)((z-r)/sz); j < depth && j*sz < z+r; j++) {
                float dz = z - (j+0.5f)*sz;
                float yz = dy*dy + dz*dz;
                if (yz >= r2) continue;
                for (int k = (int)((x-r)/sx); k < width && k*sx < x+r; k++) {
                    float dx = x - (k+0.5f)*sx;
                    float d2 = dx*dx + yz;
                    if (d2 >= r2) continue;
                    float edge = 1f - d2/r2;
                    float falloff = edge*edge / (1f + 2.25f*d2/r2);
                    int p = ((h*depth + j)*width + k)*4;
                    // 0..2 linear intensity per channel. Add colours, preserve direction at overlaps.
                    for (int c = 0; c < 3; c++) {
                        int value = (radiance[p+c] & 255) + (int)(127.5f * colors[i+c] * falloff + 0.5f);
                        radiance[p+c] = (byte)Math.min(255, value);
                    }
                    float weight = peak * falloff;
                    int old = direction[p+3] & 255;
                    float next = 127.5f * weight;
                    float scale = Math.min(1f, 255f / (old + next));
                    float inv = 1f / (float)Math.sqrt(d2 + 0.0001f);
                    direction[p] = blend(direction[p], dx*inv, next, scale);
                    direction[p+1] = blend(direction[p+1], dy*inv, next, scale);
                    direction[p+2] = blend(direction[p+2], dz*inv, next, scale);
                    direction[p+3] = (byte)Math.min(255, (int)(old + next + 0.5f));
                }
            }
        }
    }

    // Premultiply by weight so filtering across the edge of a lamp does not tilt its direction.
    private static byte blend(byte old, float component, float weight, float scale) {
        return (byte)Math.min(255, (int)(((old & 255) + (0.5f + 0.5f*component)*weight)*scale + 0.5f));
    }
}
