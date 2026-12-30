package org.mini.g3d.particles;

import org.mini.g3d.core.vector.Vector3f;

/** Visual only. Timing does not schedule damage or any other gameplay event. */
public final class FlightEffect implements RibbonEffect {
    public enum Style {
        SHOT(0xffcc64, 34, .065f), BLADE(0xff5920, 30, .14f),
        SPELL(0x735aff, 24, .105f), HEAL(0x27ff99, 19, .10f),
        BUFF(0xffb925, 21, .075f), CURSE(0xc033fa, 22, .095f);

        final int rgb;
        final float speed, width;
        Style(int color, float speed, float width) {
            this.rgb = color;
            this.speed = speed;
            this.width = width;
        }
    }

    private static final int[] SAMPLES = {0,5,8,12,16};
    private static final int[] MOTES = {0,0,3,6,10};
    private static final int[] BURST = {0,3,6,10,16};
    private final Style style;
    private final MutableLocation target;
    private final Vector3f origin = new Vector3f(), end = new Vector3f(), head = new Vector3f();
    private final float[] line = new float[48];
    private final float duration, arc, tail, impactLife;
    private float age, sideX, sideZ;

    public FlightEffect(Vector3f start, MutableLocation target, Style style) {
        this.style = style;
        this.target = target;
        origin.set(start.x, start.y + 1.15f, start.z);
        track(target.getPosition());
        float length = Vector3f.sub(end, origin, head).length();
        boolean near = length < (style == Style.SHOT || style == Style.BLADE ? 2.6f : .6f);
        duration = near ? 0 : Math.max(.14f, Math.min(.78f, length / style.speed));
        tail = Math.min(.86f, 4.5f / Math.max(1f, length));
        arc = style == Style.HEAL ? Math.min(2.4f, length * .22f)
                : style == Style.BUFF ? Math.min(1.2f, length * .1f) : 0;
        impactLife = style == Style.HEAL || style == Style.BUFF ? .46f : .24f;
        if (near) head.set(end);
        else head.set(origin);
    }

    public float getDuration() { return duration; }

    private void track(Vector3f position) {
        end.set(position.x, position.y + 1.05f, position.z);
        float x = end.x - origin.x, z = end.z - origin.z;
        float length = (float)Math.sqrt(x*x + z*z);
        sideX = length < .001f ? 1 : -z / length;
        sideZ = length < .001f ? 0 : x / length;
    }

    public boolean update(float dt) {
        if (age < duration || style == Style.HEAL || style == Style.BUFF) {
            Vector3f pos = target.getPosition();
            if (pos == null || Math.abs(pos.x-end.x) + Math.abs(pos.z-end.z) > 12f) return false;
            track(pos);
        }
        age += Math.max(0, dt);
        if (age >= duration + impactLife) return false;
        if (age >= duration) head.set(end);
        else {
            sample(age/duration, 0, 0);
            head.set(line[0], line[1], line[2]);
        }
        return true;
    }

    // Sample analytically between the launch point and the moving target. This also
    // fills the gaps between frames on devices running at 20-30 fps.
    private void sample(float t, int strand, int i) {
        float lateral = 0, lift = 4 * t * (1-t) * arc;
        if (strand != 0) {
            float phase = t * 14f - age * 5f;
            float radius = strand * .17f * Math.min(1f, 8*t*(1-t))
                    * Math.min(1f, Math.max(0, age/duration-t)*8);
            lateral = radius * (float)Math.cos(phase);
            lift += radius * (float)Math.sin(phase);
        } else if (style == Style.CURSE) {
            lateral = .14f * (float)Math.sin(19*t) * 4*t*(1-t);
        }
        line[i] = origin.x + t*(end.x-origin.x) + sideX*lateral;
        line[i+1] = origin.y + t*(end.y-origin.y) + lift;
        line[i+2] = origin.z + t*(end.z-origin.z) + sideZ*lateral;
    }

    public void draw(RibbonRenderer batch, int quality) {
        float after = age - duration;
        if (!batch.visible(head, after < .09f ? 7 : 2)) return;
        if (after >= 0) {
            impact(batch, quality, (age-duration)/impactLife);
            if (duration == 0 || after >= .09f) return;
        }
        int count = SAMPLES[quality];
        float t = Math.min(1f, age/duration);
        float fade = 1 - Math.max(0f, after)/.09f;
        float span = Math.min(t, tail)*fade;
        boolean braid = style == Style.BUFF && quality > 1;
        int strands = braid && quality >= 3 ? 2 : 1;
        for (int s = 0; s < strands; s++) {
            for (int i = 0; i < count; i++)
                sample(t - span*i/(count-1), braid ? (s == 0 ? 1 : -1) : 0, 3*i);
            batch.trail(line, count, style.width, style.rgb, .96f*fade);
        }
        if (after >= 0) return;
        if (quality >= 3) batch.glow(head.x, head.y, head.z, .41f, style.rgb, .32f);
        batch.glow(head.x, head.y, head.z, style == Style.SHOT ? .115f : .175f, style.rgb, 1);
        int sparks = MOTES[quality];
        for (int i = 0; i < sparks; i++) {
            float f = (i + .5f) / sparks;
            float phase = 2.4f*i + age*13f;
            float r = style == Style.SPELL ? .20f : .04f + .12f*f;
            float side = r * (float)Math.cos(phase);
            float lift = r * (float)Math.sin(phase);
            if (style == Style.HEAL) lift += .25f*f;
            sample(t-span*f, 0, 0);
            batch.glow(line[0]+sideX*side, line[1]+lift, line[2]+sideZ*side,
                    style == Style.CURSE ? .15f : .045f, style.rgb, .9f*(1-f));
        }
    }

    private void impact(RibbonRenderer batch, int quality, float t) {
        float x = end.x, y = end.y, z = end.z;
        float fade = 1-t;
        batch.glow(x, y, z, .26f + .55f*t, style.rgb, fade*fade);
        int count = BURST[quality];
        if (quality > 1 && (style == Style.SPELL || style == Style.BUFF)) {
            int steps = SAMPLES[quality];
            float r = style == Style.BUFF ? .55f : 1.12f*t;
            for (int i = 0; i < steps; i++) {
                float a = (float)(2*Math.PI*i/(steps-1)) + 6*t;
                line[3*i] = x + r*(float)Math.cos(a);
                line[3*i+1] = y + (style == Style.BUFF ? 1.6f*t-.7f : 0);
                line[3*i+2] = z + r*(float)Math.sin(a);
            }
            batch.trail(line, steps, .07f, style.rgb, fade);
        }
        for (int i = 0; i < count; i++) {
            float angle = (float)(2*Math.PI*i/count);
            float radius = .14f + t*(.47f + .12f*(i%3));
            float dy = (i%5-2)*.34f*t;
            if (style == Style.HEAL) {
                radius = .42f;
                dy = -.88f + (1.4f + .23f*(i%4))*t;
            } else if (style == Style.BUFF) {
                angle += 6*t;
                radius = .55f;
                dy = -.7f + 1.6f*t;
            } else if (style == Style.CURSE) {
                radius = .95f*fade;
                dy *= fade;
            } else if (style == Style.SPELL) {
                dy = 0;
                radius = 1.12f*t;
            }
            float dx = radius*(float)Math.cos(angle), dz = radius*(float)Math.sin(angle);
            batch.glow(x+dx, y+dy, z+dz, .095f + .05f*fade, style.rgb, fade);
            if (style == Style.BLADE || style == Style.SHOT) {
                line[0]=x+dx; line[1]=y+dy; line[2]=z+dz;
                line[3]=x+dx*.4f; line[4]=y+dy*.4f; line[5]=z+dz*.4f;
                batch.trail(line, 2, .04f, style.rgb, fade);
            }
        }
    }
}
