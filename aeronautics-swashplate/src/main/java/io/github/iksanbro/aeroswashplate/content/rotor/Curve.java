package io.github.iksanbro.aeroswashplate.content.rotor;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.Arrays;
import java.util.List;

/**
 * A smooth way through the air, for a craft that is to stay on it: where its nearest point is, where to it goes from there, and how it bends.
 * <p>
 * It is told as points, and the straight lines between them make corners it does not have. So its directions and bends are those of parabolas, each
 * laid as close as possible along a few meters of it.
 * <p>
 * Has no Minecraft dependencies so it can be unit tested.
 */
public final class Curve {
    /**
     * A parabola lies along at least so much of it to both sides [m], and along so many of the lines between its points. Each side is looked at in so
     * many steps.
     */
    private static final double SIDE = 1.5;
    private static final double LINES = 3.0;
    private static final int STEPS = 6;
    /**
     * A curve that is shorter than this has no directions [m], and of a very long one no more places than that are looked at
     */
    private static final double SHORTEST = 0.5;
    private static final int MOST = 20000;
    /**
     * A craft is not further along it than this, or back, since somebody told where it is [m]
     */
    private static final double SINCE = 4.0;
    private static final double BACK = 1.0;

    /**
     * Places on it, an even step from each to the next [m], where to it goes there, of length one, and how fast that changes, across it [1/m]
     */
    private final Vector3d[] places;
    private final Vector3d[] ways;
    private final Vector3d[] bends;
    private final double step;
    /**
     * How far along it the craft is, about [m]
     */
    private final double craft;

    private Curve(final Vector3d[] places, final Vector3d[] ways, final Vector3d[] bends, final double step, final double craft) {
        this.places = places;
        this.ways = ways;
        this.bends = bends;
        this.step = step;
        this.craft = craft;
    }

    /**
     * @param points what it goes through. The craft is where it begins.
     * @return null if it is too short to have a direction
     */
    public static @Nullable Curve through(final List<? extends Vector3dc> points) {
        if (points.size() < 2) {
            return null;
        }
        final double[] lines = new double[points.size() - 1];
        double length = 0.0;
        for (int i = 0; i < lines.length; i++) {
            lines[i] = points.get(i).distance(points.get(i + 1));
            length += lines[i];
        }
        if (!(length > SHORTEST) || !(length < Double.MAX_VALUE)) {
            return null;
        }
        // (straight parts may be a single line, however long they are)
        final double[] sorted = lines.clone();
        Arrays.sort(sorted);
        final double side = Math.min(Math.max(SIDE, LINES * sorted[sorted.length / 2]), 0.5 * length);
        final int count = Math.max(2 * STEPS, (int) Math.min(MOST, Math.ceil(length / side * STEPS)));
        final double step = length / count;

        final Vector3d[] places = new Vector3d[count + 1];
        int line = 0;
        double before = 0.0;
        for (int i = 0; i < places.length; i++) {
            while (line < lines.length - 1 && before + lines[line] < i * step) {
                before += lines[line++];
            }
            final double part = lines[line] > 0.0 ? Math.max(0.0, Math.min(1.0, (i * step - before) / lines[line])) : 1.0;
            places[i] = points.get(line).lerp(points.get(line + 1), part, new Vector3d());
        }

        // the parabola a + b j + c (j^2 - mean) along the places j steps from the middle one, with the least squares
        final double squares = STEPS * (STEPS + 1) * (2 * STEPS + 1) / 3.0;
        final double mean = squares / (2 * STEPS + 1);
        double fourths = 0.0;
        for (int j = -STEPS; j <= STEPS; j++) {
            fourths += (j * j - mean) * (j * j - mean);
        }
        final Vector3d[] ways = new Vector3d[places.length];
        final Vector3d[] bends = new Vector3d[places.length];
        for (int i = 0; i < places.length; i++) {
            final int middle = Math.max(STEPS, Math.min(count - STEPS, i));
            final Vector3d first = new Vector3d();
            final Vector3d second = new Vector3d();
            for (int j = -STEPS; j <= STEPS; j++) {
                first.fma(j / squares, places[middle + j]);
                second.fma((j * j - mean) / fourths, places[middle + j]);
            }
            final Vector3d way = first.fma(2.0 * (i - middle), second);
            final double fast = way.length();
            ways[i] = fast > 1.0e-9 ? way.div(fast) : new Vector3d(points.getLast()).sub(points.getFirst()).normalize();
            final Vector3d bend = second.mul(2.0 / (step * step));
            bends[i] = bend.fma(-bend.dot(ways[i]), ways[i]);
            if (!ways[i].isFinite() || !bends[i].isFinite()) {
                return null;
            }
        }
        return new Curve(places, ways, bends, step, 0.0);
    }

    /**
     * @param left how much of it is still ahead of the craft, about [m]
     */
    public Curve ahead(final double left) {
        return new Curve(this.places, this.ways, this.bends, this.step, this.length() - left);
    }

    public double length() {
        return this.step * (this.places.length - 1);
    }

    /**
     * @return how far apart the places are that it is looked at [m]
     */
    public double step() {
        return this.step;
    }

    /**
     * @return how far along it the point is that is nearest to the craft [m]. Another part of the curve may come close to it, too: that one does not
     * count.
     */
    public double nearest(final Vector3dc craft) {
        final int first = this.place(this.craft - BACK);
        final int last = Math.min(this.places.length - 2, this.place(this.craft + SINCE));
        double least = Double.POSITIVE_INFINITY;
        double nearest = 0.0;
        final Vector3d line = new Vector3d();
        final Vector3d there = new Vector3d();
        for (int i = first; i <= last; i++) {
            this.places[i + 1].sub(this.places[i], line);
            final double part = Math.max(0.0, Math.min(1.0, craft.sub(this.places[i], there).dot(line) / Math.max(1.0e-12, line.lengthSquared())));
            final double far = there.fma(-part, line).lengthSquared();
            if (far < least) {
                least = far;
                nearest = (i + part) * this.step;
            }
        }
        return nearest;
    }

    private int place(final double along) {
        return Math.max(0, Math.min(this.places.length - 2, (int) Math.floor(along / this.step)));
    }

    private Vector3d between(final Vector3d[] values, final double along) {
        final int place = this.place(along);
        return values[place].lerp(values[place + 1], Math.max(0.0, Math.min(1.0, along / this.step - place)), new Vector3d());
    }

    /**
     * @param along how far along it [m]
     */
    public Vector3d at(final double along) {
        return this.between(this.places, along);
    }

    /**
     * @param along how far along it [m]
     * @return where to it goes there, of length one
     */
    public Vector3d way(final double along) {
        final Vector3d way = this.between(this.ways, along);
        return way.lengthSquared() > 1.0e-12 ? way.normalize() : new Vector3d(this.ways[this.place(along)]);
    }

    /**
     * @param along how far along it [m]
     * @return how fast that changes, and where to: the other way of the middle of a circle of this radius [1/m]
     */
    public Vector3d bend(final double along) {
        return this.between(this.bends, along);
    }
}
