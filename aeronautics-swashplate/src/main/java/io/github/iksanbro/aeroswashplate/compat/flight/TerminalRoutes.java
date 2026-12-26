package io.github.iksanbro.aeroswashplate.compat.flight;

import ace.flight.block.NavigationTerminalBlockEntity;
import ace.flight.navigation.NavigationProfileDefinition;
import ace.flight.navigation.NavigationTaskPhase;
import ace.flight.navigation.trajectory.NavigationTrajectoryInput;
import io.github.iksanbro.aeroswashplate.content.rotor.Trail;
import io.github.iksanbro.aeroswashplate.content.swashplate.FlightComputers.Round;
import io.github.iksanbro.aeroswashplate.content.swashplate.FlightComputers.Way;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Where the navigation terminals of Create: Flight Control have their crafts fly. The computer only gets a speed from them; a craft that has
 * to lean before it can brake needs to know how far it is.
 * <p>
 * A terminal does not tell this to anybody, only draws it on a display. So this is apart from the {@link FlightControlBridge}: with a version of
 * that mod that draws in another way the rest still works.
 */
final class TerminalRoutes {
    /**
     * A goal is good for this long [ticks]
     */
    private static final long KEEPS = 3;
    /**
     * It is watched for so long to see how fast it moves by itself [ticks], and it does not if it leaps further than this in one [m]
     */
    private static final int WATCHES = 6;
    private static final double LEAPS = 2.0;
    /**
     * A terminal that follows something has its craft join the trail of that first: this close to where it begins [m]
     */
    private static final double JOINS = 0.6;
    /**
     * A craft that points where it flies does not go round a circle faster than with this part of the speed it can turn with: it has to catch up
     */
    private static final double TURNS = 0.85;

    /**
     * Where a navigation terminal has its craft fly now.
     *
     * @param gameTime when it said so
     * @param turns    if it flies round the goal, how much of the speed it may turn with it uses there, for a craft that points where it flies; 0 if
     *                 it need not
     */
    private record Goal(long gameTime, Way way, double turns) {
        /**
         * @param turning how fast the computer turns the craft about its mast [rad/s]
         */
        Way way(final double turning) {
            final Round round = this.way.round();
            return round == null || !(this.turns > 0.0) || !(turning > 0.0) ? this.way : new Way(this.way.goal(), this.way.passes(), this.way.next(),
                    new Round(round.axis(), round.radius(), Math.min(round.speed(), TURNS * this.turns * turning * round.radius())), this.way.moves(),
                    this.way.behind());
        }
    }

    /**
     * What a terminal said last. (It finds that out once per tick, and it takes it a moment.)
     */
    private static final class Route {
        private long asked = Long.MIN_VALUE;
        private @Nullable Goal goal;
        /**
         * Where the point was that the terminal has its craft fly to, in the last ticks
         */
        private final ArrayDeque<Vector3dc> places = new ArrayDeque<>();
        private int index;
        private long seen;
        /**
         * Whether the craft has been on the trail of what it follows
         */
        private boolean joined;

        /**
         * @param index the number of the point on the route
         * @return how fast it moves, because it belongs to something that does [m/s]
         */
        private Vector3dc watch(final Vector3dc place, final int index, final long gameTime) {
            if (gameTime != this.seen + 1 || index != this.index || !this.places.isEmpty() && this.places.getLast().distance(place) > LEAPS) {
                this.places.clear();
                this.joined = false;
            }
            this.seen = gameTime;
            this.index = index;
            this.places.add(new Vector3d(place));
            if (this.places.size() > WATCHES + 1) {
                this.places.removeFirst();
            }
            final int ticks = this.places.size() - 1;
            return ticks > 0 ? place.sub(this.places.getFirst(), new Vector3d()).mul(20.0 / ticks) : new Vector3d();
        }
    }

    private final Map<NavigationTerminalBlockEntity, Route> routes = new WeakHashMap<>();

    /**
     * @param turning how fast the computer turns the craft about its mast [rad/s], 0 if nothing says so
     * @return where a terminal has its craft fly, null if that is no point
     */
    @Nullable Way way(final NavigationTerminalBlockEntity terminal, final long gameTime, final double turning) {
        final Route route = this.routes.computeIfAbsent(terminal, key -> new Route());
        if (route.asked != gameTime) {
            route.asked = gameTime;
            final Goal found = ask(terminal, route, gameTime);
            if (found != null) {
                route.goal = found;
            }
        }
        final Goal goal = route.goal;
        return goal != null && gameTime - goal.gameTime <= KEEPS && gameTime >= goal.gameTime ? goal.way(turning) : null;
    }

    private static @Nullable Goal ask(final NavigationTerminalBlockEntity terminal, final Route watched, final long gameTime) {
        try {
            // what it gives to a display that draws the way of the craft
            final NavigationTrajectoryInput drawn = terminal.captureDisplayTrajectory(0L, System.nanoTime());
            if (drawn == null || drawn.sections().isEmpty()) {
                return null;
            }
            final NavigationProfileDefinition profile = terminal.getProfileSlotSnapshot().definition().orElse(null);
            final NavigationProfileDefinition.WaypointRoute route = profile != null ? profile.waypointRoute() : null;
            final int index = terminal.displayWaypointIndex();
            final NavigationProfileDefinition.PathEntry path = route != null && index >= 0 && index < route.paths().size() ? route.paths().get(index) : null;
            final NavigationTrajectoryInput.Section last = drawn.sections().getLast();
            if (drawn.mode() == NavigationTrajectoryInput.Mode.ORBIT) {
                return last.loop() && last.curve() instanceof final NavigationTrajectoryInput.Arc circle
                        ? round(gameTime, circle, last.referenceSpeed().orElse(Double.NaN), path, watched.watch(vector(circle.center()), index, gameTime)) : null;
            }
            final Vector3d at = vector(last.curve().end());
            final Vector3dc moves = watched.watch(at, index, gameTime);
            if (drawn.mode() == NavigationTrajectoryInput.Mode.FOLLOW) {
                // the way that something went
                final List<Vector3dc> points = points(drawn);
                watched.joined |= points.getFirst().distance(points.get(Math.min(1, points.size() - 1))) < JOINS;
                final Trail trail = Trail.along(points, watched.joined);
                return new Goal(gameTime, new Way(trail.goal(), !trail.ends(), trail.next(), null, moves, true), 0.0);
            }
            if (drawn.mode() != NavigationTrajectoryInput.Mode.DIRECT && drawn.mode() != NavigationTrajectoryInput.Mode.SMOOTH_DIRECT) {
                return null;
            }
            boolean passes = false;
            Vector3dc next = null;
            if (terminal.getTaskSnapshot().phase() != NavigationTaskPhase.HOLDING && path != null) {
                final boolean ends = index == route.paths().size() - 1;
                passes = !ends || route.flyThroughFinalWaypoint();
                // (points that move with something else are not where the route says)
                final Vector3d here = point(path);
                if (!ends && path.flightPreset() instanceof NavigationProfileDefinition.DirectFlightPreset && here != null && here.distance(at) < 0.01) {
                    next = onwards(route.paths().get(index + 1), here);
                }
            }
            return new Goal(gameTime, new Way(at, passes, next, null, moves, false), 0.0);
        } catch (final RuntimeException e) {
            // (it checks what it draws)
            return null;
        }
    }

    /**
     * @param speed how fast it may fly there
     * @param path  the part of the route it belongs to
     * @param moves how its middle moves
     */
    private static @Nullable Goal round(final long gameTime, final NavigationTrajectoryInput.Arc circle, final double speed,
                                        @Nullable final NavigationProfileDefinition.PathEntry path, final Vector3dc moves) {
        final double radius = circle.radial().length();
        if (!(speed > 0.0) || !(radius > 0.0)) {
            return null;
        }
        final Vector3d axis = vector(circle.normal()).mul(Math.signum(circle.sweepRadians()));
        final boolean points = path == null || path.attitudeControl() == NavigationProfileDefinition.AttitudeControl.FOLLOW_FLIGHT_TERMINAL
                || path.yaw() == NavigationProfileDefinition.VelocityDirection.INSTANCE;
        return new Goal(gameTime, new Way(vector(circle.center()), false, null, new Round(axis, radius, speed), moves, false),
                points ? path != null ? path.angularVelocityThrottle() / 15.0 : 1.0 : 0.0);
    }

    private static Vector3d vector(final NavigationTrajectoryInput.Position position) {
        return new Vector3d(position.x(), position.y(), position.z());
    }

    /**
     * @return what the drawn way goes through, from the craft on
     */
    private static List<Vector3dc> points(final NavigationTrajectoryInput drawn) {
        final List<Vector3dc> points = new ArrayList<>();
        for (final NavigationTrajectoryInput.Section section : drawn.sections()) {
            if (section.curve() instanceof final NavigationTrajectoryInput.Polyline line) {
                line.points().forEach(point -> points.add(vector(point)));
            } else {
                points.add(vector(section.curve().start()));
                points.add(vector(section.curve().end()));
            }
        }
        return points;
    }

    /**
     * @return where a part of a route ends, null if that is not a point in the world
     */
    private static @Nullable Vector3d point(final NavigationProfileDefinition.PathEntry path) {
        if (path.offsetFrame().isPresent() || path.selfOffsetFrame() || path.xReference().isPresent() || path.yReference().isPresent()
                || path.zReference().isPresent()) {
            return null;
        }
        final Vector3d point = new Vector3d(path.waypoint().x(), path.waypoint().y(), path.waypoint().z());
        return point.isFinite() ? point : null;
    }

    /**
     * @param path the part of a route that begins at {@code from}
     * @return where it goes first, straight on, null if it does not
     */
    private static @Nullable Vector3d onwards(final NavigationProfileDefinition.PathEntry path, final Vector3dc from) {
        final Vector3d point = point(path);
        if (point != null && path.flightPreset() instanceof final NavigationProfileDefinition.OrbitFlightPreset circle) {
            // to the nearest point of the circle
            final Vector3d axis = new Vector3d(circle.normalX(), circle.normalY(), circle.normalZ());
            final Vector3d out = from.sub(point, new Vector3d());
            out.fma(-out.dot(axis), axis);
            return out.length() > 1.0e-6 ? point.add(out.normalize(circle.radius())) : null;
        }
        return path.flightPreset() instanceof NavigationProfileDefinition.DirectFlightPreset ? point : null;
    }
}
