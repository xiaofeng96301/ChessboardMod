package com.chessboard.client.renderer;

/** 不可变的点对点轨迹。以毫秒绝对时间采样，改向时用旧轨迹在同一时刻的坐标作新起点。 */
public final class PieceMotion {
    private enum Phase { START, MOVING, SETTLED }

    private final long since;
    private final int duration;
    private final float x0, y0, z0, x1, y1, z1, arc;

    private PieceMotion(long now, int duration, float x0, float y0, float z0,
                        float x1, float y1, float z1, float arc) {
        this.since = now;
        this.duration = Math.max(0, duration);
        this.x0 = x0;
        this.y0 = y0;
        this.z0 = z0;
        this.x1 = x1;
        this.y1 = y1;
        this.z1 = z1;
        this.arc = arc;
    }

    /** arc 为相对于两端高度插值的中点抬升量；非正时长在起始时刻直接落稳。 */
    public static PieceMotion between(long now, int duration, float x0, float y0, float z0,
                                      float x1, float y1, float z1, float arc) {
        return new PieceMotion(now, duration, x0, y0, z0, x1, y1, z1, arc);
    }

    private Phase phase(long now) {
        if (now < since) return Phase.START;
        if (Long.compareUnsigned(now - since, duration) >= 0) return Phase.SETTLED;
        return now == since ? Phase.START : Phase.MOVING;
    }

    public boolean done(long now) { return phase(now) == Phase.SETTLED; }

    /** 线性时间进度；仅位置采样使用缓动。 */
    public float progress(long now) { return (float) fraction(now); }

    private double fraction(long now) {
        return switch (phase(now)) {
            case START -> 0.0;
            case MOVING -> (now - since) / (double) duration;
            case SETTLED -> 1.0;
        };
    }

    // quintic smootherstep：端点速度、加速度均为零。
    private static double smooth(double t) {
        return t * t * t * (10.0 + t * (6.0 * t - 15.0));
    }

    private static float coordinate(float a, float b, double t, float arc) {
        if (t <= 0.0) return a;
        if (t >= 1.0) return b;
        double s = smooth(t);
        // 归一化抛物线以缓动后的进度为参数，拱顶在中点，起落速度为零。
        return (float) (a + ((double) b - a) * s + 4.0 * arc * s * (1.0 - s));
    }

    public float x(long now) { return coordinate(x0, x1, fraction(now), 0f); }
    public float y(long now) { return coordinate(y0, y1, fraction(now), arc); }
    public float z(long now) { return coordinate(z0, z1, fraction(now), 0f); }
}
