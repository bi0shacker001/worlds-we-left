package com.oniimediaworks.wwlboundary;

import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntBinaryOperator;

/** Fail-closed check of final authored fences against the prepared terrain.
 * The terrain snapshot is before architecture/ecology: neighboring fences
 * and walls are not mistaken for naturally raised terrain. */
public final class NativeFenceAdmission {
    private NativeFenceAdmission() {}
    private static final int MIN_Y = -64, MAX_Y = 319, CELLS = 98_304;
    private static final int[][] SIDES = {{1,0},{-1,0},{0,1},{0,-1}};

    public static boolean isFence(String state) {
        if (state == null || !state.startsWith("minecraft:")) return false;
        int i = state.indexOf('[');
        String base = state.substring(0, i < 0 ? state.length() : i);
        return base.endsWith("_fence") || base.endsWith("_fence_gate");
    }

    private static boolean air(String state) {
        return "minecraft:air".equals(state) || "minecraft:cave_air".equals(state)
            || "minecraft:void_air".equals(state);
    }

    private static int index(int x, int y, int z) {
        return (y - MIN_Y) * 256 + z * 16 + x;
    }

    /** Only candidate voxels named by authored fence operations. The final
     * output state is checked later; a replaced fence has no barrier to prove. */
    public static void markFence(BitSet candidates, int x, int y, int z,
                                 int X, int Y, int Z, String state) {
        if (!isFence(state)) return;
        require(x >= 0 && x <= X && X < 16 && z >= 0 && z <= Z && Z < 16
                && y >= MIN_Y && y <= Y && Y <= MAX_Y, "fence operation outside chunk");
        for (int yy = y; yy <= Y; yy++)
            for (int zz = z; zz <= Z; zz++)
                for (int xx = x; xx <= X; xx++)
                    candidates.set(index(xx, yy, zz));
    }

    /** Exact pre-structure column top, including snow and wet obstructions.
     * Do not substitute native geological bed by silently skipping covering
     * terrain that could permit a jump over a barrier. */
    public static int terrainTop(List<String> blocks, int x, int z) {
        require(blocks.size() == CELLS && x >= 0 && x < 16 && z >= 0 && z < 16,
                "incomplete fence terrain column");
        for (int y = MAX_Y; y >= MIN_Y; y--)
            if (!air(blocks.get(index(x, y, z)))) return y;
        throw new IllegalArgumentException("missing fence terrain column");
    }

    /** External callback returns the prepared fixed grade or exact retained
     * terrain top. It samples only cross-boundary neighboring columns and
     * must not recursively admit or write a neighboring chunk. */
    public static void verifyFences(int cx, int cz, List<String> terrain,
                                    List<String> output, BitSet candidates,
                                    IntBinaryOperator exteriorTop) {
        if (candidates.isEmpty()) return;
        require(terrain.size() == CELLS && output.size() == CELLS
                && candidates.length() <= CELLS, "incomplete fence witness");
        int ox = Math.multiplyExact(cx, 16), oz = Math.multiplyExact(cz, 16);
        Map<Long,Integer> tops = new HashMap<>();
        IntBinaryOperator top = (x,z) -> tops.computeIfAbsent(columnKey(x,z), ignored -> {
            int lx = x - ox, lz = z - oz;
            int n = lx >= 0 && lx < 16 && lz >= 0 && lz < 16
                ? terrainTop(terrain, lx, lz) : exteriorTop.applyAsInt(x,z);
            require(n >= MIN_Y && n <= MAX_Y, "invalid retained fence terrain top");
            return n;
        });
        for (int i = candidates.nextSetBit(0); i >= 0; i = candidates.nextSetBit(i + 1)) {
            if (!isFence(output.get(i))) continue;
            int x = ox + i % 16, z = oz + (i / 16) % 16, y = MIN_Y + i / 256;
            require(top.applyAsInt(x,z) < y, "authored fence buried in prepared terrain at "+x+","+y+","+z);
            for (int[] side : SIDES) {
                int nx = x + side[0], nz = z + side[1], neighbor = top.applyAsInt(nx,nz);
                require(neighbor < y, "terrain defeats authored fence at "+x+","+y+","+z
                        +" beside "+nx+","+nz+" terrain_y="+neighbor);
            }
        }
    }

    private static long columnKey(int x, int z) {
        return ((long)x << 32) | (z & 0xffffffffL);
    }

    private static void require(boolean admitted, String reason) {
        if (!admitted) throw new IllegalArgumentException(reason);
    }
}
