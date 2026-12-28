package io.github.iksanbro.aeroswashplate.compat.flight;

import ace.flight.block.NavigationTerminalBlockEntity;
import ace.flight.block.VelocityCouplerBlockEntity;
import ace.flight.navigation.NavigationProfileDefinition;
import ace.flight.navigation.NavigationTaskPhase;
import ace.flight.navigation.trajectory.NavigationTrajectoryInput;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.iksanbro.aeroswashplate.content.rotor.CourseGuide.Onwards;
import io.github.iksanbro.aeroswashplate.content.rotor.Curve;
import io.github.iksanbro.aeroswashplate.content.rotor.Trail;
import io.github.iksanbro.aeroswashplate.content.swashplate.FlightComputers.Later;
import io.github.iksanbro.aeroswashplate.content.swashplate.FlightComputers.Next;
import io.github.iksanbro.aeroswashplate.content.swashplate.FlightComputers.Round;
import io.github.iksanbro.aeroswashplate.content.swashplate.FlightComputers.Way;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.stream.Stream;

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
     * A point that is no further than this from where the craft is at any time is where it is [m]
     */
    private static final double HERE = 0.01;
    /**
     * A point that moves faster than this moves [m/s]
     */
    private static final double MOVES = 0.05;
    /**
     * A craft that points where it flies does not go round a circle faster than with this part of the speed it can turn with: it has to catch up
     */
    private static final double TURNS = 0.85;
    /**
     * A craft on its way to the height of its curve is as fast as if it had to be there after this [s]
     */
    private static final double LEVELS = 0.75;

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
            return round == null || !(this.turns > 0.0) || !(turning > 0.0) ? this.way : circle(this.way.goal(),
                    new Round(round.axis(), round.radius(), Math.min(round.speed(), TURNS * this.turns * turning * round.radius())), this.way.moves());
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
         * Where the craft was when the terminal had it fly to that point first
         */
        private final Vector3d from = new Vector3d();
        /**
         * Whether the craft has been on the trail of what it follows
         */
        private boolean joined;
        /**
         * The curve the terminal has laid for the craft, all of it, and what it draws it through
         */
        private List<NavigationTrajectoryInput.Position> line = List.of();
        private @Nullable Curve curve;

        /**
         * @param index the number of the point on the route the craft flies to
         * @param at    where the craft is
         */
        private void begin(final int index, final Vector3dc at, final long gameTime) {
            if (gameTime != this.seen + 1 || index != this.index) {
                this.places.clear();
                this.joined = false;
                this.from.set(at);
            }
        }

        /**
         * @param index the number of the point on the route
         * @return how fast it moves, because it belongs to something that does [m/s]
         */
        private Vector3dc watch(final Vector3dc place, final int index, final long gameTime) {
            if (!this.places.isEmpty() && this.places.getLast().distance(place) > LEAPS) {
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

        /**
         * A terminal draws the curve it has laid only from where the craft is on. The rest of it tells how it goes on there, too, so that is kept.
         *
         * @param drawn how the way is drawn last
         * @return the curve, null if there is none yet: on its way to the height of the curve there is only a sketch of it
         */
        private @Nullable Curve curve(final NavigationTrajectoryInput.Section drawn) {
            if (drawn.source() != NavigationTrajectoryInput.Source.ADOPTED_PLAN || !(drawn.curve() instanceof final NavigationTrajectoryInput.Polyline whole)) {
                this.line = List.of();
                this.curve = null;
                return null;
            }
            // (the first of its points is only where the craft is)
            final List<NavigationTrajectoryInput.Position> points = whole.points();
            final List<NavigationTrajectoryInput.Position> ahead = points.subList(1, points.size());
            final int behind = this.line.size() - ahead.size();
            if (behind < 1 || !this.line.subList(behind, this.line.size()).equals(ahead)) {
                this.line = points;
                this.curve = Curve.through(points.stream().map(TerminalRoutes::vector).toList());
            }
            if (this.curve == null) {
                return null;
            }
            double left = 0.0;
            for (int i = 1; i < points.size(); i++) {
                left += points.get(i - 1).distance(points.get(i));
            }
            return this.curve.ahead(left);
        }
    }

    private final Map<NavigationTerminalBlockEntity, Route> routes = new WeakHashMap<>();

    /**
     * @param up      against gravity, in the frame of the craft
     * @param turning how fast the computer turns the craft about its mast [rad/s], 0 if nothing says so
     * @return where a terminal has its craft fly, null if that is no point
     */
    @Nullable Way way(final NavigationTerminalBlockEntity terminal, final VelocityCouplerBlockEntity coupler, final Vector3dc up, final long gameTime,
                      final double turning) {
        final Route route = this.routes.computeIfAbsent(terminal, key -> new Route());
        if (route.asked != gameTime) {
            route.asked = gameTime;
            final Goal found = Sable.HELPER.getContaining(terminal) instanceof final ServerSubLevel craft
                    ? ask(terminal, coupler, route, craft.logicalPose(), up, gameTime) : null;
            if (found != null) {
                route.goal = found;
            }
        }
        final Goal goal = route.goal;
        return goal != null && gameTime - goal.gameTime <= KEEPS && gameTime >= goal.gameTime ? goal.way(turning) : null;
    }

    private static @Nullable Goal ask(final NavigationTerminalBlockEntity terminal, final VelocityCouplerBlockEntity coupler, final Route watched, final Pose3d craft,
                                      final Vector3dc up, final long gameTime) {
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
            watched.begin(index, craft.position(), gameTime);
            if (drawn.mode() == NavigationTrajectoryInput.Mode.ORBIT) {
                if (!last.loop() || !(last.curve() instanceof final NavigationTrajectoryInput.Arc circle)) {
                    return null;
                }
                final Vector3d middle = goal(vector(circle.center()), path, watched.from, craft, up);
                return middle == null ? null : round(gameTime, circle, middle, last.referenceSpeed().orElse(Double.NaN), path, moves(watched, middle, path, index, gameTime));
            }
            final Vector3d at = vector(last.curve().end());
            if (drawn.mode() == NavigationTrajectoryInput.Mode.FOLLOW) {
                final Vector3dc moves = watched.watch(at, index, gameTime);
                // the way that something went
                final List<Vector3dc> points = points(drawn);
                watched.joined |= points.getFirst().distance(points.get(Math.min(1, points.size() - 1))) < JOINS;
                final Trail trail = Trail.along(points, watched.joined);
                final Vector3dc speed = waits(path) ? fastest(coupler, trail.goal().sub(craft.position(), new Vector3d()), Double.MAX_VALUE, path, craft) : null;
                return new Goal(gameTime, new Way(trail.goal(), !trail.ends(), trail.next() != null ? new Next(trail.next(), Onwards.STRAIGHT, trail.goal(), null) : null,
                        null, null, null, moves, true, speed), 0.0);
            }
            if (drawn.mode() != NavigationTrajectoryInput.Mode.DIRECT && drawn.mode() != NavigationTrajectoryInput.Mode.SMOOTH_DIRECT) {
                return null;
            }
            boolean passes = false;
            Next next = null;
            if (terminal.getTaskSnapshot().phase() != NavigationTaskPhase.HOLDING && path != null) {
                final boolean ends = index == route.paths().size() - 1;
                passes = !ends || route.flyThroughFinalWaypoint();
                // (points that move with something else are not where the route says)
                final Vector3d here = point(path);
                if (!ends && here != null && here.distance(at) < HERE) {
                    next = onwards(route.paths().get(index + 1), here, nose(coupler, craft));
                }
            }
            final Vector3d goal = goal(at, path, watched.from, craft, up);
            if (goal == null) {
                return null;
            }
            final Vector3dc moves = moves(watched, goal, path, index, gameTime);
            final boolean smooth = drawn.mode() == NavigationTrajectoryInput.Mode.SMOOTH_DIRECT;
            // (to a point that moves it lays a new one all the time)
            final boolean stays = smooth && goal.distance(at) < HERE && moves.length() < MOVES;
            final Curve curve = stays ? watched.curve(last) : null;
            final Later later = stays && curve == null ? later(drawn.sections().getFirst(), last) : null;
            // (the terminal has the craft fly to a point that swings with it)
            final boolean swings = path != null && path.selfOffsetFrame() && !smooth;
            final Vector3dc speed = smooth && waits(path) ? onTheWay(coupler, drawn.sections().getFirst(), curve, goal, path, craft) : null;
            return new Goal(gameTime, new Way(goal, passes, next, null, curve, later, moves, swings, speed), 0.0);
        } catch (final RuntimeException e) {
            // (it checks what it draws)
            return null;
        }
    }

    /**
     * With a flight terminal a craft on a curve, or after something, is to point where it flies, also upwards. The more it does not, the slower it is
     * told to go. One with rotors stays level and would wait in the air for ever: it does not need to point anywhere to go there.
     */
    private static boolean waits(final NavigationProfileDefinition.@Nullable PathEntry path) {
        return path != null && path.attitudeControl() == NavigationProfileDefinition.AttitudeControl.FOLLOW_FLIGHT_TERMINAL;
    }

    /**
     * @param drawn what the terminal draws first of the way
     * @param curve the one it has laid, null as long as the craft is on its way to the height of that
     * @return as fast as the craft may fly now [m/s]
     */
    private static Vector3dc onTheWay(final VelocityCouplerBlockEntity coupler, final NavigationTrajectoryInput.Section drawn, @Nullable final Curve curve,
                                      final Vector3dc goal, final NavigationProfileDefinition.PathEntry path, final Pose3d craft) {
        if (curve != null) {
            return fastest(coupler, curve.way(curve.nearest(craft.position())), Double.MAX_VALUE, path, craft);
        }
        if (drawn.phase() == NavigationTrajectoryInput.Phase.CLIMB) {
            final Vector3d climbs = vector(drawn.curve().end()).sub(vector(drawn.curve().start()));
            return fastest(coupler, climbs, climbs.length() / LEVELS, path, craft);
        }
        return fastest(coupler, goal.sub(craft.position(), new Vector3d()), Double.MAX_VALUE, path, craft);
    }

    /**
     * @param way  which way, any length
     * @param most no faster than this [m/s]
     * @return as fast as the regulator lets the craft fly that way [m/s]
     */
    private static Vector3dc fastest(final VelocityCouplerBlockEntity coupler, final Vector3dc way, final double most, final NavigationProfileDefinition.PathEntry path,
                                     final Pose3d craft) {
        final double far = way.length();
        if (!(far > 1.0e-6)) {
            return new Vector3d();
        }
        final Vector3d along = craft.transformNormalInverse(new Vector3d(way).div(far));
        final double throttle = path.linearVelocityThrottle() / 15.0;
        final double fast = Math.min(most, throttle * Math.min(reaches(along.x, coupler.maxVxPos, coupler.maxVxNeg),
                Math.min(reaches(along.y, coupler.maxVyPos, coupler.maxVyNeg), reaches(along.z, coupler.maxVzPos, coupler.maxVzNeg))));
        return Double.isFinite(fast) ? new Vector3d(way).mul(fast / far) : new Vector3d();
    }

    /**
     * @return how fast a craft may be if it may be so fast along one of its axes, and that is so much of the way
     */
    private static double reaches(final double along, final double forwards, final double backwards) {
        return Math.abs(along) > 1.0e-9 ? Math.max(0.0, along > 0.0 ? forwards : backwards) / Math.abs(along) : Double.MAX_VALUE;
    }

    /**
     * Points may be told from where the craft is, and along its own axes. That is meant for one that does not lean: with one that does, what is
     * ahead of it goes down into the ground as it leans forwards to get there. And what is always ahead is never reached.
     *
     * @param point where the terminal has the craft fly
     * @param from  where the craft was when it began to
     * @param craft how it is turned now
     * @param up    against gravity, in its frame
     * @return where that is for a craft that points the same way and stands level, null if it flies away before the craft
     */
    private static @Nullable Vector3d goal(final Vector3dc point, final NavigationProfileDefinition.@Nullable PathEntry path, final Vector3dc from,
                                           final Pose3d craft, final Vector3dc up) {
        final Vector3d goal = new Vector3d(point);
        if (path == null) {
            return goal;
        }
        final Vector3d away = new Vector3d(path.waypoint().x(), path.waypoint().y(), path.waypoint().z());
        if (path.selfOffsetFrame()) {
            goal.sub(craft.transformNormal(new Vector3d(away)));
            craft.transformNormal(new Quaterniond().rotationTo(new Vector3d(0.0, 1.0, 0.0), up).transform(away));
            goal.add(away);
        }
        final List<Optional<NavigationProfileDefinition.CoordinateVariableReference>> references = List.of(path.xReference(), path.yReference(), path.zReference());
        for (int i = 0; i < 3; i++) {
            if (references.get(i).orElse(null) instanceof NavigationProfileDefinition.SelfVariableReference) {
                if (Math.abs(away.get(i)) > HERE) {
                    return null;
                }
                // it is to go nowhere that way
                goal.setComponent(i, from.get(i));
            }
        }
        return goal;
    }

    /**
     * @return how fast a point moves by itself [m/s]. One that is told along the axes of the craft swings with it: that is no way of its own.
     */
    private static Vector3dc moves(final Route watched, final Vector3dc goal, final NavigationProfileDefinition.@Nullable PathEntry path, final int index,
                                   final long gameTime) {
        final Vector3dc moves = watched.watch(goal, index, gameTime);
        return path != null && path.selfOffsetFrame() && Stream.of(path.xReference(), path.yReference(), path.zReference()).flatMap(Optional::stream)
                .allMatch(reference -> reference instanceof NavigationProfileDefinition.SelfStaticVariableReference
                        || reference instanceof NavigationProfileDefinition.SelfVariableReference) ? new Vector3d() : moves;
    }

    /**
     * @param speed how fast it may fly there
     * @param path  the part of the route it belongs to
     * @param moves how its middle moves
     */
    private static @Nullable Goal round(final long gameTime, final NavigationTrajectoryInput.Arc circle, final Vector3dc middle, final double speed,
                                        @Nullable final NavigationProfileDefinition.PathEntry path, final Vector3dc moves) {
        final double radius = circle.radial().length();
        if (!(speed > 0.0) || !(radius > 0.0)) {
            return null;
        }
        final Vector3d axis = vector(circle.normal()).mul(Math.signum(circle.sweepRadians()));
        final boolean points = path == null || path.attitudeControl() == NavigationProfileDefinition.AttitudeControl.FOLLOW_FLIGHT_TERMINAL
                || path.yaw() == NavigationProfileDefinition.VelocityDirection.INSTANCE;
        return new Goal(gameTime, circle(middle, new Round(axis, radius, speed), moves), points ? path != null ? path.angularVelocityThrottle() / 15.0 : 1.0 : 0.0);
    }

    private static Way circle(final Vector3dc middle, final Round round, final Vector3dc moves) {
        return new Way(middle, false, null, round, null, null, moves, false, null);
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
     * @param first what the terminal draws first of the way
     * @param last  and last
     * @return the curve it draws for the time when the craft is in the height of that, null if it does not
     */
    private static @Nullable Later later(final NavigationTrajectoryInput.Section first, final NavigationTrajectoryInput.Section last) {
        if (first.phase() != NavigationTrajectoryInput.Phase.CLIMB || !(last.curve() instanceof final NavigationTrajectoryInput.Polyline line)) {
            return null;
        }
        final Curve curve = Curve.through(line.points().stream().map(TerminalRoutes::vector).toList());
        return curve != null ? new Later(curve, Math.abs(first.curve().end().y() - first.curve().start().y())) : null;
    }

    /**
     * @return where the nose of the craft points across the ground, of length one; null if nobody knows
     */
    private static @Nullable Vector3d nose(final VelocityCouplerBlockEntity coupler, final Pose3d craft) {
        if (coupler.getBodyForwardFacing() == null) {
            return null;
        }
        final Vector3d nose = craft.transformNormal(FlightControlBridge.forward(coupler.getBodyForwardFacing()));
        nose.y = 0.0;
        return nose.length() > 1.0e-3 ? nose.normalize() : null;
    }

    /**
     * @param path the part of a route that begins at {@code from}
     * @param nose where the nose of the craft points, null if nobody knows
     * @return how it goes there, null if nobody knows
     */
    private static @Nullable Next onwards(final NavigationProfileDefinition.PathEntry path, final Vector3dc from, @Nullable final Vector3dc nose) {
        final Vector3d point = point(path);
        if (point == null) {
            return null;
        }
        if (path.flightPreset() instanceof final NavigationProfileDefinition.OrbitFlightPreset circle) {
            // to the nearest point of the circle
            final Vector3d axis = new Vector3d(circle.normalX(), circle.normalY(), circle.normalZ());
            final Vector3d out = from.sub(point, new Vector3d());
            out.fma(-out.dot(axis), axis);
            return out.length() > 1.0e-6 ? new Next(point.add(out.normalize(circle.radius())), Onwards.STRAIGHT, from, null) : null;
        }
        if (path.flightPreset() instanceof final NavigationProfileDefinition.SmoothDirectFlightPreset smooth) {
            final Onwards onwards = waits(path) ? Onwards.WIDE_CURVE : Onwards.CURVE;
            if (smooth.cruiseAltitude().isEmpty()) {
                return new Next(point, onwards, from, null);
            }
            // the way its nose points, up or down to that height, and then in a curve that begins that way, too
            final double height = smooth.cruiseAltitude().get();
            return nose == null ? null : new Next(point, onwards, new Vector3d(from).fma(Math.abs(height - from.y()), nose).setComponent(1, height), nose);
        }
        return path.flightPreset() instanceof NavigationProfileDefinition.DirectFlightPreset ? new Next(point, Onwards.STRAIGHT, from, null) : null;
    }
}
