package io.github.iksanbro.aeroswashplate.content.rotor;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.List;

/**
 * The way that something went, for a craft that is to go the same way behind it: how far it can fly straight on, and where to from there.
 * <p>
 * Has no Minecraft dependencies so it can be unit tested.
 *
 * @param goal where to, straight on
 * @param ends whether the trail ends there
 * @param next where to from there, null if the trail does not go on, or straight on for as long as matters now
 */
public record Trail(Vector3dc goal, boolean ends, @Nullable Vector3dc next) {
    /**
     * No further from the trail than this [m]. A craft that has left it for not more than the second comes back to it as it flies on.
     */
    private static final double BESIDE = 0.5;
    private static final double LEFT = 3.5;
    /**
     * What is further ahead does not matter yet, and points closer to each other than this do not either [m]
     */
    private static final double AHEAD = 16.0;
    private static final double STEP = 0.4;

    /**
     * @param points from where the craft is, to the trail, and to its end
     * @param joined whether it has been on the trail before
     */
    public static Trail along(final List<? extends Vector3dc> points, final boolean joined) {
        final Vector3dc end = points.getLast();
        final List<Vector3dc> near = new ArrayList<>();
        near.add(points.getFirst());
        double length = 0.0;
        boolean whole = true;
        for (int i = 1; i < points.size(); i++) {
            final Vector3dc point = points.get(i);
            final double step = point.distance(near.getLast());
            if (step >= STEP || i == points.size() - 1) {
                near.add(point);
                length += step;
                if (length > AHEAD && i < points.size() - 1) {
                    whole = false;
                    break;
                }
            }
        }
        final double left = points.getFirst().distance(points.get(Math.min(1, points.size() - 1)));
        final int goal = straight(near, 0, joined && left < LEFT ? left + BESIDE : BESIDE);
        if (goal == near.size() - 1) {
            return new Trail(whole ? end : near.get(goal), whole, null);
        }
        return new Trail(near.get(goal), false, near.get(straight(near, goal, BESIDE)));
    }

    /**
     * @return the last of the points that can be reached from this one no further from the trail than that
     */
    private static int straight(final List<Vector3dc> points, final int from, final double most) {
        int last = Math.min(from + 1, points.size() - 1);
        for (int to = last + 1; to < points.size(); to++) {
            for (int i = from + 1; i < to; i++) {
                if (beside(points.get(i), points.get(from), points.get(to)) > most) {
                    return last;
                }
            }
            last = to;
        }
        return last;
    }

    /**
     * @return how far a point is from a straight way
     */
    private static double beside(final Vector3dc point, final Vector3dc from, final Vector3dc to) {
        final Vector3d way = to.sub(from, new Vector3d());
        final double length = way.lengthSquared();
        final double part = length > 0.0 ? Math.max(0.0, Math.min(1.0, point.sub(from, new Vector3d()).dot(way) / length)) : 0.0;
        return way.mul(part).add(from).distance(point);
    }
}
