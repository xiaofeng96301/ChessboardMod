import com.chessboard.client.compat.MaterialInfoAdapter;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

/** 用两个版本的材质结构替身测试反射契约，不需要 MC。启动时传 -ea。 */
public final class MaterialInfoAdapterTest {
    public record Sprite(String name) {}
    public record Old(Sprite sprite, String layer, String itemRenderType, int tintIndex,
                      boolean shade, int lightEmission, boolean ambientOcclusion) {
        // 同参数数量、不同签名，必须避开。
        public Old(Sprite s, Object l, Object i, int t, boolean shade, int light, boolean ao) {
            this(s, "wrong", "wrong", -1, true, -1, true);
        }
    }
    public record New(Sprite sprite, String layer, String itemRenderType, String itemGlintRenderType,
                      String itemGlintSpecialRenderType, int tintIndex, String shadeDirectionOverride,
                      int lightEmission) {
        public New { if (sprite == null) throw new IllegalArgumentException("missing sprite"); }
    }
    public record Swapped(Sprite sprite, String itemRenderType, String layer, int tintIndex,
                          boolean shade, int lightEmission, boolean ambientOcclusion) {}

    public static void main(String[] args) {
        var count = new AtomicInteger();
        var a = new Sprite("original");
        var b = new Sprite("replacement");
        var old = new MaterialInfoAdapter<>(Old.class, Sprite.class, s -> count.incrementAndGet());
        var before = new Old(a, "layer", "item", -1, false, 5, false);
        assert old.withSprite(before,b).equals(new Old(b,"layer","item",-1,false,5,false));
        assert !old.ambientOcclusion(before);
        var modern = new MaterialInfoAdapter<>(New.class, Sprite.class, s -> count.incrementAndGet());
        var after = new New(a,"l","r","glint",null,2,"down",7);
        assert modern.withSprite(after,b).equals(new New(b,"l","r","glint",null,2,"down",7));
        assert modern.ambientOcclusion(after) && count.get()==0;
        IntStream.range(0,100).parallel().forEach(i -> { assert modern.withSprite(after,null)==null; });
        assert count.get()==1;
        assert modern.withSprite(after,b).sprite()==b;
        var unknown = new MaterialInfoAdapter<>(Swapped.class, Sprite.class, s -> count.incrementAndGet());
        for (int i=0;i<10;i++) {
            assert unknown.withSprite(null,b)==null && unknown.ambientOcclusion(null);
        }
        assert count.get()==2;
        System.out.println("PASS 7/8 signatures, overload, AO, null glint, rejected order, one warning");
    }
}
