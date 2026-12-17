// jshell --class-path build/classes/java/main -q tools/check_piece_motion.jsh -
import com.chessboard.client.renderer.PieceMotion;

void check(boolean condition, String label) {
    if (!condition) throw new AssertionError(label);
}

void point(PieceMotion m, long now, float x, float y, float z) {
    check(m.x(now) == x && m.y(now) == y && m.z(now) == z, "point at " + now);
}

void testMotion() {
    var m = PieceMotion.between(1000, 1000, 0, 1, 4, 8, 3, -4, 2);
    point(m, 999, 0, 1, 4);
    point(m, 1000, 0, 1, 4);
    point(m, 1500, 4, 4, 0);
    point(m, 2000, 8, 3, -4);
    point(m, 3000, 8, 3, -4);
    check(!m.done(1999) && m.done(2000), "settled boundary");
    check(m.progress(999) == 0 && m.progress(1250) == .25f && m.progress(2001) == 1, "linear time");
    check(m.x(1250) == .828125f && m.z(1250) == 3.171875f, "quintic horizontal");
    for (long t = 1001; t <= 2000; t++) {
        float dx = m.x(t) - m.x(t-1), dz = m.z(t) - m.z(t-1);
        check(dx >= 0 && dx < .016f && dz <= 0 && dz > -.016f, "horizontal continuity");
        check(Math.abs(m.y(t) - m.y(t-1)) < .02f, "arc continuity");
    }
    check(Math.abs(m.y(1001)-1) < 1e-6 && Math.abs(m.y(1999)-3) < 1e-6, "soft vertical endpoints");
    check(m.x(1001) < 1e-6 && 8-m.x(1999) < 1e-6, "soft horizontal endpoints");
    var rise = PieceMotion.between(20, 200, 2, 0, 3, 2, 1, 3, 0);
    point(rise, 70, 2, .103515625f, 3);
    point(rise, 120, 2, .5f, 3);
    var lower = PieceMotion.between(120, 200, 2, rise.y(120), 3, 2, 0, 3, 0);
    point(lower, 120, 2, .5f, 3);
    point(lower, 220, 2, .25f, 3);
    point(lower, 320, 2, 0, 3);
    long cut = 1371;
    var redirected = PieceMotion.between(cut, 450, m.x(cut), m.y(cut), m.z(cut), -3, .125f, 7, .3f);
    point(redirected, cut, m.x(cut), m.y(cut), m.z(cut));
    point(redirected, cut+450, -3, .125f, 7);
    check(Math.abs(redirected.y(cut+1)-m.y(cut)) < 1e-5, "redirect continuity");
    var instant = PieceMotion.between(42, 0, 1, 2, 3, 4, 5, 6, 9);
    point(instant, 41, 1, 2, 3);
    point(instant, 42, 4, 5, 6);
    check(!instant.done(41) && instant.done(42) && instant.progress(42) == 1, "instant");
}

String result;
try {
    testMotion();
    result = "PASS";
} catch (Throwable t) {
    result = "FAIL: " + t;
}
java.nio.file.Files.writeString(java.nio.file.Path.of("build/piece_motion_result.txt"), result + "\n");
System.out.println(result);
