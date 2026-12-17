package com.chessboard.client.renderer;

import java.util.ArrayList;
import java.util.List;

/** V7 棋石。坐标为方块单位，UV 为图内比例。环间共用顶点，无相交的斜条。 */
final class GomokuMesh {
    record Point(float x, float y, float z) {}
    record Corner(Point point, float u, float v) {}
    record Face(Corner a, Corner b, Corner c, Corner d) {}
    static final List<Face> FACES = build();

    private static List<Face> build() {
        double[] radius = {1.96, 2.46, 2.46, 2.12, 1.45};
        double[] height = {0, .21, .55, .82, 1.08};
        Point[][] rings = new Point[5][8];
        for (int row = 0; row < rings.length; row++) {
            double r = radius[row] / Math.cos(Math.PI / 8);
            for (int i = 0; i < 8; i++) {
                double t = (i + .5) * Math.PI / 4;
                rings[row][i] = new Point((float)((2.5 + r * Math.cos(t))/16), (float)(height[row]/16),
                        (float)((2.5 - r * Math.sin(t))/16));
            }
        }
        List<Face> faces = new ArrayList<>(40);
        for (int row = 0; row < 4; row++) {
            for (int i = 0; i < 8; i++) {
                int j = (i+1)%8;
                boolean wall = row < 2;
                faces.add(new Face(corner(rings[row][i],wall,false), corner(rings[row][j],wall,true),
                        corner(rings[row+1][j],wall,true), corner(rings[row+1][i],wall,false)));
            }
        }
        for (int row : new int[]{0,4}) {
            Point center = new Point(2.5f/16, rings[row][0].y(), 2.5f/16);
            for (int i = 0; i < 8; i += 2) {
                Corner a = top(rings[row][i]), b = top(rings[row][i+1]), c = top(rings[row][(i+2)%8]), d = top(center);
                faces.add(row == 0 ? new Face(d,c,b,a) : new Face(a,b,c,d));
            }
        }
        return List.copyOf(faces);
    }

    private static Corner corner(Point p, boolean wall, boolean right) {
        return wall ? new Corner(p, right ? .68f : .32f, 1f-(.086f+p.y()*16*.055f)) : top(p);
    }

    private static Corner top(Point p) {
        return new Corner(p, .5f+(p.x()*16-2.5f)*.137f, .5f+(p.z()*16-2.5f)*.137f);
    }
}
