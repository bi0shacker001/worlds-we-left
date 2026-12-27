package com.oniimediaworks.wwlboundary;

import java.util.Set;
import java.util.function.IntFunction;

/** Loader-independent admission of exact local terrain edges. Grades are
 * solid block Y coordinates, not air standing height. Native visible surface
 * is evidence only; it cannot authorize an authored cliff or flooding. */
public final class NativeEdgeAdmission {
    private NativeEdgeAdmission() {}

    public static final int NO_RETAINED_WET = Integer.MIN_VALUE;
    private static final Set<String> WET_SURFACE = Set.of(
        "water", "flowing_water", "lava", "flowing_lava", "kelp",
        "kelp_plant", "seagrass", "tall_seagrass", "ice", "frosted_ice");

    public record Column(int nativeSurface, int finalSurface,
                         boolean authoredDry, int retainedWetSurface) {}

    public static boolean surfaceWet(String state) {
        if (state == null || !state.startsWith("minecraft:"))
            throw new IllegalArgumentException("unqualified native surface state");
        int properties = state.indexOf('[');
        String base = state.substring("minecraft:".length(),
            properties < 0 ? state.length() : properties);
        return WET_SURFACE.contains(base) || state.contains("waterlogged=true");
    }

    public static Column nativeColumn(int nativeSurface, String surfaceState) {
        return new Column(nativeSurface, nativeSurface, false,
            surfaceWet(surfaceState) ? nativeSurface : NO_RETAINED_WET);
    }

    /** A native bluff can contain an exposed fluid pocket below its visible
     * top. A new cut opens the entire vertical boundary above its dry grade.
     * Scan a bounded stock column, retaining the highest actual vanilla wet
     * voxel even when the upper surface itself is dry. Frozen lakes at the
     * exterior surface are also conservatively treated as wet. */
    public static Column nativeColumn(int nativeSurface, int minY, IntFunction<String> stateAt) {
        if (minY < -64 || nativeSurface > 319 || nativeSurface < minY)
            throw new IllegalArgumentException("invalid native column bounds");
        var top = nativeColumn(nativeSurface, stateAt.apply(nativeSurface));
        if (top.retainedWetSurface() != NO_RETAINED_WET) return top;
        for (int y = nativeSurface - 1; y >= minY; y--) {
            String state = stateAt.apply(y);
            // Stable ice within a geological column is not a flowing pocket.
            // The stock native runtime already rejects foreign upper states.
            if ((state.startsWith("minecraft:") && surfaceWet(state)
                    && !state.startsWith("minecraft:ice") && !state.startsWith("minecraft:frosted_ice"))
                    || state.contains("waterlogged=true"))
                return new Column(nativeSurface, nativeSurface, false, y);
        }
        return top;
    }

    public static Column dryColumn(int nativeSurface, int grade) {
        return new Column(nativeSurface, grade, true, NO_RETAINED_WET);
    }

    /** Reflect the same no-op/submerged vs dry case selected by the exact
     * virtual terrain writer. A submerged fill may not masquerade as dry. */
    public static Column projectApron(int nativeGround, int target, Column retained) {
        int top = retained.nativeSurface();
        return target == nativeGround || top > nativeGround && target < top
            ? retained : dryColumn(top, target);
    }

    // The frozen planner permits one-block steps between fixed grades.
    // This check deliberately takes no native terrain argument.
    public static void verifyFixed(int a, int b, String edge) {
        require(delta(a, b) <= 1, "fixed authored grade discontinuity", edge);
    }

    // An exact apron may introduce a two-block grade step where it joins
    // untouched land. Never inherit an old cliff between two authored dry
    // columns. A retained wet surface higher than adjacent authored dry
    // ground would allow lateral flooding even if the old edge was steeper.
    public static void verify(Column a, Column b, String edge) {
        if (a.authoredDry() && b.retainedWetSurface() != NO_RETAINED_WET)
            require(a.finalSurface() >= b.retainedWetSurface(),
                    "authored dry terrain below retained native wet surface", edge);
        if (b.authoredDry() && a.retainedWetSurface() != NO_RETAINED_WET)
            require(b.finalSurface() >= a.retainedWetSurface(),
                    "authored dry terrain below retained native wet surface", edge);
        long limit = a.authoredDry() && b.authoredDry() ? 2
            : Math.max(2, delta(a.nativeSurface(), b.nativeSurface()));
        require(delta(a.finalSurface(), b.finalSurface()) <= limit,
                "coarse local boundary would add or preserve an authored cliff", edge);
    }

    private static long delta(int a, int b) {
        return Math.abs((long) a - b);
    }

    private static void require(boolean admitted, String reason, String edge) {
        if (!admitted) throw new IllegalArgumentException(reason + " at " + edge);
    }
}
