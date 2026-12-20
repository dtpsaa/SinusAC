package ru.dtpsaa.sinusac.model;

/**
 * One rotation sample. yaw/pitch are the only fields the original model reads.
 * The optional fields below are extra context for models trained later; they are
 * null (and therefore omitted from the JSON by Gson) when extras are disabled.
 */
public class Frame {

    public final float yaw;
    public final float pitch;

    /** Server tick of the sample. */
    public final Integer tk;
    /** Aim error to the best-aimed nearby player: yaw/pitch degrees (target - look), distance in blocks. */
    public final Float ey;
    public final Float ep;
    public final Float d;
    /** Arm swings / attack attempts seen since the previous sample. */
    public final Integer sw;
    public final Integer at;
    public final Integer tid;
    public Integer strike;

    public Frame(float yaw, float pitch) {
        this(yaw, pitch, null, null, null, null, null, null, null);
    }

    public Frame(float yaw, float pitch, Integer tk, Float ey, Float ep, Float d, Integer sw, Integer at, Integer tid) {
        this.tid = tid;
        this.yaw = yaw;
        this.pitch = pitch;
        this.tk = tk;
        this.ey = ey;
        this.ep = ep;
        this.d = d;
        this.sw = sw;
        this.at = at;
    }
}
