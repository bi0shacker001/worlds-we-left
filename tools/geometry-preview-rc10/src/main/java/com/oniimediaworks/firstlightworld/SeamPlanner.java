package com.oniimediaworks.firstlightworld;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Read-only integer surface planner. Does not inspect or mutate Minecraft blocks. */
final class SeamPlanner {
    private static final int WORLD_LIMIT = 30_000_000;

    record Point(int x, int z) {
        Point {
            if (x < -WORLD_LIMIT || x > WORLD_LIMIT || z < -WORLD_LIMIT || z > WORLD_LIMIT)
                throw new IllegalArgumentException("seam coordinate outside world");
        }
    }

    record Settings(int width, int maxCorrection, int maxAnchorSpread, int minY, int maxY) {
        Settings {
            if (width < 1 || width > 128 || maxCorrection < 1 || maxCorrection > 64
                || maxAnchorSpread < 0 || maxAnchorSpread > 64
                || minY < -2048 || maxY > 2047 || minY >= maxY) {
                throw new IllegalArgumentException("invalid seam limits");
            }
        }
    }

    // Protected anchors are exterior-facing, approved, surveyed surface coordinates.
    record Anchor(Point point, int surfaceY) {}

    enum Safety {
        VERIFIED_SIMPLE_SURFACE, UNKNOWN, STRUCTURE, BLOCK_ENTITY, FLUID_OR_VOID
    }

    // Safety is an adapter-provided assertion about the COMPLETE affected band in the
    // exact clean donor AND the target, not an inference from the material at the top.
    record Column(Point point, int donorY, boolean protectedChunk, Safety safety) {}

    record Change(Point point, int donorY, int targetY) {}
    record Plan(long worldSeed, Settings settings, List<Anchor> anchors, List<Column> columns, List<Change> changes) {
        Plan {
            anchors = List.copyOf(anchors);
            columns = List.copyOf(columns);
            changes = List.copyOf(changes);
        }

        /** The caller must revalidate external provenance and all inputs before any apply. */
        boolean sameInputs(long nextWorldSeed, long nextDonorSeed, Settings next, List<Anchor> sampled, List<Column> candidates) {
            return worldSeed == nextWorldSeed && worldSeed == nextDonorSeed && settings.equals(next) && anchors.equals(sortedAnchors(sampled)) && columns.equals(sortedColumns(candidates));
        }
    }

    private static final Comparator<Point> ORDER = Comparator.comparingInt(Point::x).thenComparingInt(Point::z);

    private static List<Anchor> sortedAnchors(List<Anchor> anchors) {
        return anchors.stream().sorted(Comparator.comparing(Anchor::point, ORDER)).toList();
    }

    private static List<Column> sortedColumns(List<Column> columns) {
        return columns.stream().sorted(Comparator.comparing(Column::point, ORDER)).toList();
    }

    static Plan plan(long worldSeed, long donorSeed, Settings settings, List<Anchor> supplied, List<Column> candidates) {
        // A clean donor must be the same seeded world, not an independent noise source.
        if (worldSeed != donorSeed) throw new IllegalArgumentException("donor seed differs from target world");
        // Bound per-operation inputs. Larger boundaries can be partitioned with complete pinning halos.
        if (supplied.size() > 16_384 || candidates.size() > 16_384)
            throw new IllegalArgumentException("seam operation exceeds input cap");
        List<Anchor> anchors = sortedAnchors(supplied);
        List<Column> columns = sortedColumns(candidates);
        Map<Tile, List<Anchor>> tiles = new HashMap<>();
        Set<Point> anchorPoints = new HashSet<>();
        for (Anchor anchor : anchors) {
            bounds(settings, anchor.surfaceY);
            if (!anchorPoints.add(anchor.point)) throw new IllegalArgumentException("duplicate protected anchor: " + anchor.point);
            tiles.computeIfAbsent(tile(anchor.point, settings.width), ignored -> new ArrayList<>()).add(anchor);
        }

        List<Change> result = new ArrayList<>();
        Point previous = null;
        for (Column column : columns) {
            if (column.point.equals(previous)) throw new IllegalArgumentException("duplicate candidate: " + column.point);
            previous = column.point;
            if (column.protectedChunk) continue;
            if (anchorPoints.contains(column.point)) throw new IllegalArgumentException("candidate labels a protected anchor as exterior");
            Tile t = tile(column.point, settings.width);
            int nearest = settings.width + 1;
            int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE, count = 0;
            long sum = 0;
            for (int tx = t.x - 1; tx <= t.x + 1; ++tx) {
                for (int tz = t.z - 1; tz <= t.z + 1; ++tz) {
                    for (Anchor anchor : tiles.getOrDefault(new Tile(tx,tz), List.of())) {
                        int distance = Math.abs(column.point.x - anchor.point.x) + Math.abs(column.point.z - anchor.point.z);
                        if (distance > settings.width || distance > nearest) continue;
                        if (distance < nearest) {
                            nearest = distance;
                            low = high = anchor.surfaceY;
                            count = 0;
                            sum = 0;
                        }
                        low = Math.min(low, anchor.surfaceY);
                        high = Math.max(high, anchor.surfaceY);
                        sum += anchor.surfaceY;
                        ++count;
                    }
                }
            }
            if (count == 0) continue;
            bounds(settings, column.donorY);
            if (high - low > settings.maxAnchorSpread)
                throw new IllegalArgumentException("conflicting equidistant protected anchors at " + column.point);
            // Edge weight = 1 at distance 1, fading to zero immediately beyond width.
            // Round the resulting signed rational once; half steps round toward positive Y.
            long denominator = (long) count * settings.width;
            long numerator = (sum - (long) count * column.donorY) * (settings.width + 1 - nearest);
            int correction = Math.toIntExact(Math.floorDiv(numerator + denominator / 2, denominator));
            if (correction == 0) continue;
            if (column.safety != Safety.VERIFIED_SIMPLE_SURFACE || Math.abs(correction) > settings.maxCorrection)
                throw new IllegalArgumentException("unsafe or excessive seam correction at " + column.point + ": " + column.safety);
            int target = column.donorY + correction;
            bounds(settings, target);
            result.add(new Change(column.point, column.donorY, target));
        }
        return new Plan(worldSeed,settings, anchors, columns, result);
    }

    // Tile coordinate must not use world bounds: its one-tile search halo can extend past the world border.
    private record Tile(int x, int z) {}
    private static Tile tile(Point point, int width) {
        return new Tile(Math.floorDiv(point.x, width), Math.floorDiv(point.z, width));
    }

    private static void bounds(Settings settings, int y) {
        if (y < settings.minY || y > settings.maxY) throw new IllegalArgumentException("surface outside build bounds");
    }
}
