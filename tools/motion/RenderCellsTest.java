package com.chessboard.client.renderer;
import java.util.Arrays;
import java.util.Random;

public class RenderCellsTest {
    public static void main(String[] args) {
        Random r = new Random(1214);
        for (int n : new int[]{9,49,64,81,90,121,225}) {
            long[] wanted = new long[n];
            boolean[] current = new boolean[n], prev = new boolean[n];
            if (RenderCells.collect(wanted,null,null).length != 0) throw new AssertionError();
            for (int round=0; round<100; round++) {
                int[] ref=new int[n]; int len=0;
                for(int i=0;i<n;i++) {
                    wanted[i]=r.nextInt(8)==0?Long.MAX_VALUE:0;
                    current[i]=r.nextBoolean(); prev[i]=r.nextBoolean();
                    if (wanted[i]!=0 || current[i] || prev[i]) ref[len++]=i;
                }
                int[] got=RenderCells.collect(wanted,current,prev);
                if(!Arrays.equals(got,Arrays.copyOf(ref,len))) throw new AssertionError();
                int[] wi=RenderCells.winIndex(n,got);
                for(int i=0;i<n;i++) if(wi[i] != Math.max(-1,Arrays.binarySearch(got,i))) throw new AssertionError();
            }
        }
        System.out.println("PASS RenderCells: 700 layouts");
    }
}
