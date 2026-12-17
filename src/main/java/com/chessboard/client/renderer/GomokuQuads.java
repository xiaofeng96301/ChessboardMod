package com.chessboard.client.renderer;

import com.chessboard.client.renderer.GomokuMesh.Corner;
import com.chessboard.client.renderer.GomokuMesh.Point;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import org.joml.Vector3f;

import java.util.List;

/** 仅复用 JSON 已烘焙材质，皮肤替换和 AO 继续由两条路径共用的 putQuad 处理。 */
final class GomokuQuads {
    private record Cache(BakedQuad.MaterialInfo material, List<BakedQuad> quads) {}
    private static final ThreadLocal<Cache[]> LOCAL = ThreadLocal.withInitial(() -> new Cache[3]);

    static List<BakedQuad> forMaterial(int slot, BakedQuad.MaterialInfo material) {
        Cache[] entries = LOCAL.get();
        Cache cached = entries[slot];
        if (cached == null || cached.material() != material) {
            cached = new Cache(material, GomokuMesh.FACES.stream().map(f -> bake(f,material)).toList());
            entries[slot] = cached;
        }
        return cached.quads();
    }

    private static Vector3f point(Point p) { return new Vector3f(p.x(),p.y(),p.z()); }
    private static long uv(Corner p, TextureAtlasSprite sprite) {
        return UVPair.pack(sprite.getU0() + p.u() * (sprite.getU1()-sprite.getU0()),
                sprite.getV0() + p.v() * (sprite.getV1()-sprite.getV0()));
    }
    private static BakedQuad bake(GomokuMesh.Face face, BakedQuad.MaterialInfo mi) {
        var a = point(face.a().point()); var b = point(face.b().point());
        var c = point(face.c().point()); var d = point(face.d().point());
        var n = new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a));
        Direction dir;
        if (Math.abs(n.y) >= Math.max(Math.abs(n.x),Math.abs(n.z))) dir = n.y > 0 ? Direction.UP : Direction.DOWN;
        else if (Math.abs(n.x) > Math.abs(n.z)) dir = n.x > 0 ? Direction.EAST : Direction.WEST;
        else dir = n.z > 0 ? Direction.SOUTH : Direction.NORTH;
        var sprite = mi.sprite();
        return new BakedQuad(a,b,c,d,uv(face.a(),sprite),uv(face.b(),sprite),uv(face.c(),sprite),uv(face.d(),sprite),dir,mi);
    }
}
