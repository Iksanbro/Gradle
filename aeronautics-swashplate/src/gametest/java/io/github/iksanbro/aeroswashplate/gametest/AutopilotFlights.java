package io.github.iksanbro.aeroswashplate.gametest;

import ace.flight.block.FlightControlComputerBlockEntity;
import ace.flight.block.NavigationTerminalBlockEntity;
import ace.flight.navigation.NavigationBroadcastSource;
import ace.flight.navigation.NavigationProfileDefinition;
import ace.flight.navigation.NavigationProfileDraft;
import ace.flight.navigation.NavigationTaskPhase;
import ace.flight.navigation.trajectory.NavigationTrajectoryInput;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static io.github.iksanbro.aeroswashplate.gametest.FlightGameTests.leg;

/**
 * What {@link AutopilotGameTests} does. Only touched if the mod Create: Flight Control is there.
 */
final class AutopilotFlights {
    private AutopilotFlights() {
    }

    /**
     * How a craft got along on one route, and how it should have.
     */
    static final class Way {
        final String name;
        final List<Vector3d> points = new ArrayList<>();
        private int clock;
        /** when the terminal was content with where the craft is [ticks], and how often it was not any more after that */
        private int arrived = -1;
        private int lost;
        /** how far it got from the straight line between the points, and past the last of them [m] */
        private double beside;
        private double past;
        /** its height above the highest and below the lowest of the points of the way [m] */
        private double above;
        private double below;
        /** how far it got from the curve that the terminal draws [m] */
        private double strays;
        /** on the whole way [deg, m/s] */
        private double leans;
        private double fastest;
        /** later than 5 s after it had arrived [m/s, rad/s, deg] */
        private double moves;
        private double turns;
        private double sways;
        /** at last: how far from its goal it is, how fast [m, m/s], how far it leans, and where its nose points, from north to the east [deg] */
        private double off;
        private double speed;
        private double lean;
        private double heading;
        private boolean content;
        private final Vector3d before = new Vector3d();

        /** no later than that [s] */
        double within = Double.NaN;
        // (how it touches the ground while its rotors start makes half a block of difference)
        double besideMost = 3.5;
        double aboveMost = 2.0;
        double straysMost = 1.0;
        double turnsMost = 0.02;
        double swaysMost = 1.0;
        double pointsTo = Double.NaN;
        double besideThat = 3.0;
        /** it comes down onto the ground on its way */
        boolean lands;
        /** the terminal waits for the nose to come up before it is content. No rotor holds a craft in its place like that */
        boolean waits;

        Way(final String name) {
            this.name = name;
        }

        void tick(final Vector3d at, final double lean, final double heading, final Vector3d rate, final NavigationTerminalBlockEntity terminal) {
            if (this.clock == 0) {
                this.points.addFirst(new Vector3d(at));
                this.before.set(at);
            }
            this.clock++;
            final NavigationTaskPhase phase = terminal.getTaskSnapshot().phase();
            final boolean now = phase == NavigationTaskPhase.HOLDING || phase == NavigationTaskPhase.COMPLETED;
            if (now && this.arrived < 0) {
                this.arrived = this.clock;
            } else if (!now && this.content) {
                this.lost++;
            }
            this.content = now;
            final Vector3d goal = this.points.getLast();
            final Vector3d from = this.points.get(this.points.size() - 2);
            this.speed = at.distance(this.before) * 20.0;
            this.before.set(at);
            this.off = at.distance(goal);
            this.lean = lean;
            this.heading = heading;
            if (now || terminal.displayWaypointIndex() == this.points.size() - 2) {
                this.past = Math.max(this.past, new Vector3d(at).sub(goal).dot(new Vector3d(goal).sub(from).normalize()));
            }
            double beside = Double.POSITIVE_INFINITY;
            for (int i = 1; i < this.points.size(); i++) {
                beside = Math.min(beside, distance(at, this.points.get(i - 1), this.points.get(i)));
            }
            this.beside = Math.max(this.beside, beside);
            this.above = Math.max(this.above, at.y - this.points.stream().mapToDouble(p -> p.y).max().orElse(at.y));
            this.below = Math.max(this.below, this.points.stream().mapToDouble(p -> p.y).min().orElse(at.y) - at.y);
            this.strays = Math.max(this.strays, strays(terminal));
            this.leans = Math.max(this.leans, lean);
            this.fastest = Math.max(this.fastest, this.speed);
            if (this.arrived >= 0 && this.clock > this.arrived + 100) {
                this.moves = Math.max(this.moves, this.speed);
                this.turns = Math.max(this.turns, rate.length());
                this.sways = Math.max(this.sways, lean);
            }
        }

        /**
         * @return how far the craft is from the nearest point of the curve the terminal has it fly along, 0 if it is none [m]
         */
        private static double strays(final NavigationTerminalBlockEntity terminal) {
            final NavigationTrajectoryInput drawn = terminal.captureDisplayTrajectory(0L, System.nanoTime());
            if (drawn == null || drawn.mode() != NavigationTrajectoryInput.Mode.SMOOTH_DIRECT || drawn.sections().size() < 2
                    || drawn.sections().getLast().source() != NavigationTrajectoryInput.Source.ADOPTED_PLAN) {
                // on its way to the height of the curve it has only a sketch of it
                return 0.0;
            }
            final NavigationTrajectoryInput.Position from = drawn.sections().getFirst().curve().start();
            final NavigationTrajectoryInput.Position to = drawn.sections().getLast().curve().start();
            return new Vector3d(from.x(), from.y(), from.z()).distance(to.x(), to.y(), to.z());
        }

        private static double distance(final Vector3d at, final Vector3d from, final Vector3d to) {
            final Vector3d way = new Vector3d(to).sub(from);
            final double length = way.lengthSquared();
            final double part = length > 0.0 ? Math.max(0.0, Math.min(1.0, new Vector3d(at).sub(from).dot(way) / length)) : 0.0;
            return at.distance(new Vector3d(from).fma(part, way));
        }

        void check(final GameTestHelper helper) {
            final boolean near = this.beside < this.besideMost && this.above < this.aboveMost && this.below < 0.5 && this.strays < this.straysMost;
            if (this.lands) {
                helper.assertTrue(near && this.speed < 0.1 && this.lean < 0.5, "the craft should have come down, " + this);
            } else if (this.waits) {
                helper.assertTrue(near && this.arrived < 0 && this.off < 0.3 && this.speed < 0.1 && this.lean < this.swaysMost, "the craft should stay where it was sent, " + this);
            } else if (!Double.isNaN(this.within)) {
                helper.assertTrue(this.arrived >= 0 && this.arrived / 20.0 <= this.within, "the craft should be there after " + this.within + " s, " + this);
                helper.assertTrue(near && this.past < 0.8, "the craft should stay close to its way, " + this);
                helper.assertTrue(this.lost == 0 && this.off < 0.3, "the craft should stay where it was sent, " + this);
                helper.assertTrue(this.moves < 0.1 && this.turns < this.turnsMost && this.sways < this.swaysMost, "the craft should come to rest there, " + this);
            }
            helper.assertTrue(Double.isNaN(this.pointsTo) || between(this.heading, this.pointsTo) < this.besideThat, "the craft should point to " + this.pointsTo + "°, " + this);
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "%s: there after %.1f s of %.1f, lost %d times, %.2f off, past it by %.2f, %.2f beside the way, %.2f above, %.2f below, %.2f off the curve, up to %.1f m/s, leant up to %.1f°; then moves %.3f m/s, turns %.3f rad/s, leans %.2f°; at last %.3f m/s, leans %.2f°, points to %.1f°",
                    this.name, this.arrived / 20.0, this.clock / 20.0, this.lost, this.off, this.past, this.beside, this.above, this.below, this.strays, this.fastest, this.leans, this.moves,
                    this.turns, this.sways, this.speed, this.lean, this.heading);
        }
    }

    /**
     * How a craft follows the view of its pilot, at the end of a stretch.
     */
    private static final class View {
        final String name;
        /** where the pilot looks, from north to the east and over the horizon [deg], and the height to hold [m] */
        final double heading;
        double up;
        final double height;
        /** how fast the craft is to be then [m/s], NaN: that does not matter */
        double speed = Double.NaN;
        private double isHeading;
        private double isUp;
        private double isHeight;
        private double isSpeed;

        View(final String name, final double heading, final double up, final double height) {
            this.name = name;
            this.heading = heading;
            this.up = up;
            this.height = height;
        }

        void check(final GameTestHelper helper) {
            helper.assertTrue(between(this.isHeading, this.heading) < 5.0 && Math.abs(this.isUp - this.up) < 3.0, "the craft should point where the pilot looks, " + this);
            helper.assertTrue(Math.abs(this.isHeight - this.height) < 0.3, "the craft should stay at its height, " + this);
            helper.assertTrue(Double.isNaN(this.speed) || Math.abs(this.isSpeed - this.speed) < 0.3, "the craft should fly as fast as it is told, " + this);
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "%s: points to %.1f° for %.1f°, %.1f° up for %.1f°, at a height of %.2f for %.2f, flies at %.2f m/s for %.2f", this.name,
                    this.isHeading, this.heading, this.isUp, this.up, this.isHeight, this.height, this.isSpeed, this.speed);
        }
    }

    /**
     * How a craft flies round a point.
     */
    private static final class Circle {
        final Vector3d middle;
        final double radius;
        private int on;
        /** how far from the circle and from its height, how fast, and how far its nose is from where it flies [m, m/s, deg] */
        private double off;
        private double high;
        private double slowest = Double.POSITIVE_INFINITY;
        private double fastest;
        private double nose;
        private double angle;
        private final Vector3d before = new Vector3d();

        Circle(final Vector3d middle, final double radius) {
            this.middle = middle;
            this.radius = radius;
        }

        void tick(final Vector3d at, final double heading) {
            final Vector3d from = new Vector3d(at).sub(this.middle);
            final Vector3d way = new Vector3d(at).sub(this.before);
            final double off = Math.abs(Math.hypot(from.x, from.z) - this.radius);
            // (from when it has got there, and its nose has come round)
            if (this.on > 0 || off < 0.2) {
                this.on++;
            }
            if (this.on > 200) {
                this.off = Math.max(this.off, off);
                this.high = Math.max(this.high, Math.abs(from.y));
                this.slowest = Math.min(this.slowest, way.length() * 20.0);
                this.fastest = Math.max(this.fastest, way.length() * 20.0);
                this.nose = Math.max(this.nose, between(heading, Math.toDegrees(Math.atan2(way.x, -way.z))));
                final Vector3d last = new Vector3d(this.before).sub(this.middle);
                this.angle += Math.toDegrees(Math.atan2(last.x * from.z - last.z * from.x, last.x * from.x + last.z * from.z));
            }
            this.before.set(at);
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "%.1f s on it, %.0f° round, %.2f off, %.2f above or below, at %.2f to %.2f m/s, its nose %.1f° beside the way", this.on / 20.0, this.angle, this.off,
                    this.high, this.slowest, this.fastest, this.nose);
        }
    }

    /**
     * Something on its way with a flight computer that tells where it is: fifteen meters along, round a corner, thirty more, and then it stands.
     */
    private static final class Cart {
        private static final double SPEED = 3.0;
        private static final int WAITS = 260;

        private ServerSubLevel body;
        private FlightControlComputerBlockEntity computer;
        private final Vector3d from = new Vector3d();
        private int clock;
        /** how far the craft was from its place: since the cart went, at the end of the straight way, and at last [m] */
        double furthest;
        double behind;
        double off;

        void come(final FlightGameTests.Flight flight, final Vector3d at) {
            final ServerLevel level = flight.heli.level;
            final BlockPos pos = BlockPos.containing(at.x, at.y, at.z);
            level.setBlock(pos, BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("create_flight_control", "flight_control_computer")).defaultBlockState(), 2);
            this.body = SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos), BoundingBox3i.from(List.of(pos)));
            flight.ours.add(this.body.getUniqueId());
            this.from.set(this.body.logicalPose().position());
            for (final PlotChunkHolder holder : this.body.getPlot().getLoadedChunks()) {
                for (final BlockEntity blockEntity : holder.getChunk().getBlockEntities().values()) {
                    this.computer = blockEntity instanceof final FlightControlComputerBlockEntity found ? found : this.computer;
                }
            }
            flight.heli.helper.assertTrue(this.computer.getAfnBroadcaster().applyBroadcastName(this.computer.getAfnBroadcaster().getAfnBroadcastConfigRevision(), "cart")
                    && this.computer.getAfnBroadcaster().applyAfnBroadcastEnabled(this.computer.getAfnBroadcaster().getAfnBroadcastConfigRevision(), true), "the cart should tell where it is");
        }

        NavigationBroadcastSource source() {
            return this.computer.getAfnBroadcaster().getNavigationBroadcastSource();
        }

        void tick(final Vector3d craft) {
            final double way = Math.max(0, this.clock++ - WAITS) * SPEED / 20.0;
            final Vector3d at = new Vector3d(this.from).add(Math.min(15.0, way), 0.0, -Math.min(30.0, Math.max(0.0, way - 15.0)));
            RigidBodyHandle.of(this.body).teleport(at, new Quaterniond());
            RigidBodyHandle.of(this.body).addLinearAndAngularVelocity(RigidBodyHandle.of(this.body).getLinearVelocity(new Vector3d()).negate(), new Vector3d());
            this.off = craft.distance(at.add(0.0, 4.0, 0.0));
            if (way > 0.0) {
                this.furthest = Math.max(this.furthest, this.off);
            }
            if (way > 38.0 && way < 44.9) {
                this.behind = Math.max(this.behind, this.off);
            }
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "after %.1f s at most %.2f from its place, %.2f at the end of the straight way, %.2f at last", this.clock / 20.0, this.furthest, this.behind, this.off);
        }
    }

    /**
     * @return how far two directions are from each other [deg]
     */
    static double between(final double a, final double b) {
        return Math.abs(Math.IEEEremainder(a - b, 360.0));
    }

    /**
     * @return where the nose of a craft points: from north to the east, and over the horizon [deg]
     */
    static Vector3d nose(final Helicopter heli) {
        return heli.craft.logicalPose().transformNormal(new Vector3d(0.0, 0.0, -1.0));
    }

    static double heading(final Vector3d nose) {
        return Math.toDegrees(Math.atan2(nose.x, -nose.z));
    }

    /**
     * A flight on the autopilot.
     */
    static final class Trip {
        final FlightGameTests.Plan plan;
        final List<Way> ways = new ArrayList<>();
        final List<View> views = new ArrayList<>();
        FlightControlRig rig;
        FlightGameTests.Flight flight;

        Trip(final String name, final int id) {
            this.plan = new FlightGameTests.Plan(name, id);
            this.plan.raft = true;
            this.plan.hold = 0;
            this.plan.cyclic = 10;
            this.plan.cargo = FlightControlRig::loadRaft;
        }

        /**
         * On the ground: everything is linked, and the rotors get going.
         */
        Trip start(final int rpm) {
            this.plan.add(leg("spin up", 40 + rpm / 4).thrust(0).rpm(rpm).touching().first(flight -> {
                this.flight = flight;
                this.rig = new FlightControlRig(flight.heli);
                this.rig.pointForward(this.rig.speed, this.rig.turning, this.rig.pilot);
                this.rig.link(flight.heli.mounts.getLast().getBlockPos());
                this.rig.start(this.rig.attitude, this.rig.altitude, this.rig.speed, this.rig.turning, this.rig.pilot, this.rig.terminal);
                this.rig.hold(Double.NaN);
                this.rig.level(false, false);
            }));
            return this;
        }

        /**
         * A route.
         *
         * @param within when it has to be at the end of it [s]
         * @param paths  from above the place where the craft stood on the ground
         */
        Trip route(final String name, final int ticks, final double within, final NavigationProfileDraft.EndBehavior end,
                   final NavigationProfileDraft.PathDraft... paths) {
            final Way way = new Way(name);
            way.within = within;
            return this.add(leg(name, ticks).thrust(0).first(flight -> this.rig.fly(end, moved(paths, flight.heli.ground, way))), way);
        }

        Trip add(final FlightGameTests.Leg leg, final Way way) {
            this.ways.add(way);
            this.plan.add(leg);
            return this.every(() -> {
                if (!way.points.isEmpty()) {
                    final Helicopter heli = this.flight.heli;
                    way.tick(heli.position(), heli.lean().length(), heading(nose(heli)), heli.rate(), this.rig.terminal);
                }
            });
        }

        /**
         * What is different about the last route.
         */
        Trip but(final Consumer<Way> change) {
            change.accept(this.ways.getLast());
            return this;
        }

        /**
         * The craft may touch the ground on the last stretch.
         */
        Trip touching() {
            this.plan.legs.getLast().touching();
            return this;
        }

        /**
         * The craft stands on the ground when the last stretch begins.
         */
        Trip standing() {
            this.plan.legs.getLast().standing();
            return this;
        }

        /**
         * A pilot looks there all the time.
         */
        Trip view(final String name, final int ticks, final double heading, final double up, final double height) {
            final View view = new View(name, heading, up, height);
            this.views.add(view);
            this.plan.add(leg(name, ticks).thrust(0).first(flight -> this.rig.hold(height)));
            return this.every(() -> {
                final Helicopter heli = this.flight.heli;
                this.rig.look(heading, up);
                final Vector3d nose = nose(heli);
                view.isHeading = heading(nose);
                view.isUp = Math.toDegrees(Math.asin(nose.y));
                view.isHeight = heli.position().y - heli.ground.getY();
                view.isSpeed = Math.hypot(heli.velocity().x, heli.velocity().z);
            });
        }

        /**
         * What is different about the last view.
         */
        Trip still(final Consumer<View> change) {
            change.accept(this.views.getLast());
            return this;
        }

        /**
         * Done as the last stretch begins, after all that belongs to it.
         */
        Trip first(final Runnable action) {
            final FlightGameTests.Leg leg = this.plan.legs.getLast();
            leg.first(leg.first == null ? flight -> action.run() : leg.first.andThen(flight -> action.run()));
            return this;
        }

        /**
         * Done in every tick of the last stretch.
         */
        Trip every(final Runnable action) {
            final FlightGameTests.Leg leg = this.plan.legs.getLast();
            leg.every(leg.every == null ? l -> action.run() : leg.every.andThen(l -> action.run()));
            return this;
        }

        void fly(final GameTestHelper helper) {
            this.fly(helper, null);
        }

        void fly(final GameTestHelper helper, @Nullable final Runnable check) {
            FlightGameTests.fly(helper, this.plan, flight -> {
                this.ways.forEach(way -> AeroSwashplate.LOGGER.info("[gametest] autopilot {}: {}", this.plan.name, way));
                this.views.forEach(view -> AeroSwashplate.LOGGER.info("[gametest] autopilot {}: {}", this.plan.name, view));
                FlightGameTests.whole(flight);
                this.ways.forEach(way -> way.check(helper));
                this.views.forEach(view -> view.check(helper));
                if (check != null) {
                    check.run();
                }
            });
        }
    }

    /**
     * Straight there, with the nose to the north.
     */
    static NavigationProfileDraft.PathDraft to(final double x, final double height, final double z) {
        return NavigationProfileDraft.PathDraft.fixed(x, height, z, 0.0, 0.0, 0.0);
    }

    /**
     * Straight there, with the nose ahead.
     */
    static NavigationProfileDraft.PathDraft ahead(final double x, final double height, final double z) {
        return new NavigationProfileDraft.PathDraft(x, height, z, NavigationProfileDraft.AxisDraft.fixedAngle(0.0), NavigationProfileDraft.AxisDraft.fixedAngle(0.0),
                NavigationProfileDraft.AxisDraft.velocityDirection());
    }

    /**
     * Straight there. How it stands meanwhile is told in a way that suits an airplane.
     */
    private static NavigationProfileDraft.PathDraft standing(final NavigationProfileDraft.AxisDraft pitch, final NavigationProfileDraft.AxisDraft yaw, final double x, final double height,
                                                             final double z) {
        return new NavigationProfileDraft.PathDraft(x, height, z, pitch, NavigationProfileDraft.AxisDraft.fixedAngle(0.0), yaw);
    }

    /**
     * @param preset how it flies there
     */
    static NavigationProfileDraft.PathDraft by(final NavigationProfileDefinition.FlightPreset preset, final double x, final double height, final double z) {
        return by(preset, ahead(x, height, z));
    }

    private static NavigationProfileDraft.PathDraft by(final NavigationProfileDefinition.FlightPreset preset, final NavigationProfileDraft.PathDraft to) {
        return new NavigationProfileDraft.PathDraft(to.x(), to.y(), to.z(), to.pitch(), to.roll(), to.yaw(), to.linearVelocityThrottle(), to.angularVelocityThrottle(),
                to.xReference(), to.yReference(), to.zReference(), preset);
    }

    /**
     * After something that tells where it is.
     *
     * @param above how high over it [m]
     * @param nose  what turns its nose
     */
    private static NavigationProfileDraft.PathDraft after(final NavigationBroadcastSource source, final double above, final NavigationProfileDefinition.AttitudeControl nose) {
        final NavigationProfileDraft.PathDraft to = by(new NavigationProfileDefinition.FollowFlightPreset(), 0.0, above, 0.0);
        return new NavigationProfileDraft.PathDraft(0.0, above, 0.0, to.pitch(), to.roll(), to.yaw(), to.linearVelocityThrottle(), to.angularVelocityThrottle(),
                Optional.of(new NavigationProfileDefinition.BroadcastVariableReference(source, NavigationProfileDefinition.BroadcastComponent.X)),
                Optional.of(new NavigationProfileDefinition.BroadcastVariableReference(source, NavigationProfileDefinition.BroadcastComponent.Y)),
                Optional.of(new NavigationProfileDefinition.BroadcastVariableReference(source, NavigationProfileDefinition.BroadcastComponent.Z)), to.flightPreset(), to.offsetFrame(), nose, false);
    }

    /**
     * Straight there, and the flight terminal turns the nose.
     */
    private static NavigationProfileDraft.PathDraft following(final double x, final double height, final double z) {
        return following(NavigationProfileDefinition.DirectFlightPreset.INSTANCE, x, height, z);
    }

    private static NavigationProfileDraft.PathDraft following(final NavigationProfileDefinition.FlightPreset preset, final double x, final double height, final double z) {
        final NavigationProfileDraft.PathDraft to = by(preset, x, height, z);
        return new NavigationProfileDraft.PathDraft(x, height, z, to.pitch(), to.roll(), to.yaw(), to.linearVelocityThrottle(), to.angularVelocityThrottle(),
                to.xReference(), to.yReference(), to.zReference(), to.flightPreset(), to.offsetFrame(), NavigationProfileDefinition.AttitudeControl.FOLLOW_FLIGHT_TERMINAL, false);
    }

    /**
     * @param paths from above the place where the craft stood on the ground
     * @param way   gets its points
     * @return the same in the world
     */
    static NavigationProfileDraft.PathDraft[] moved(final NavigationProfileDraft.PathDraft[] paths, final BlockPos ground, final Way way) {
        final List<NavigationProfileDraft.PathDraft> moved = new ArrayList<>();
        for (final NavigationProfileDraft.PathDraft path : paths) {
            final Vector3d to = above(ground, path.x(), path.y(), path.z());
            way.points.add(to);
            moved.add(new NavigationProfileDraft.PathDraft(to.x, to.y, to.z, path.pitch(), path.roll(), path.yaw(), path.linearVelocityThrottle(), path.angularVelocityThrottle(),
                    path.xReference(), path.yReference(), path.zReference(), path.flightPreset(), path.offsetFrame(), path.attitudeControl()));
        }
        return moved.toArray(NavigationProfileDraft.PathDraft[]::new);
    }

    static Vector3d above(final BlockPos ground, final double x, final double height, final double z) {
        return new Vector3d(ground.getX() + 0.5 + x, ground.getY() + height, ground.getZ() + 0.5 + z);
    }

    // ------------------------------------------------------------------------------------------------------------
    // the navigation terminal flies a coaxial helicopter

    static void autopilotFliesARoute(final GameTestHelper helper) {
        new Trip("route", 41).start(256).route("route", 700, 27.0, NavigationProfileDraft.EndBehavior.HOVER, to(0, 20, 0), to(0, 20, -60)).but(way -> way.pointsTo = 0.0).fly(helper);
    }

    static void autopilotFliesCorners(final GameTestHelper helper) {
        new Trip("corners", 42).start(256).route("corners", 1000, 46.0, NavigationProfileDraft.EndBehavior.HOLD_LAST_TARGET, ahead(0, 15, 0), ahead(25, 15, 0), ahead(25, 22, -25),
                ahead(0, 22, -25), ahead(0, 15, 0)).but(way -> {
            // (it does not come exactly along the line)
            way.pointsTo = 180.0;
            way.besideThat = 10.0;
        }).fly(helper);
    }

    static void autopilotMakesShortHops(final GameTestHelper helper) {
        new Trip("hops", 43).start(256)
                .route("up", 200, 8.0, NavigationProfileDraft.EndBehavior.HOVER, to(0, 8, 0))
                .route("one", 200, 4.0, NavigationProfileDraft.EndBehavior.HOVER, to(1, 8, 0))
                .route("two", 200, 6.0, NavigationProfileDraft.EndBehavior.HOVER, to(1, 8, -2))
                .route("five", 250, 8.5, NavigationProfileDraft.EndBehavior.HOVER, to(-4, 8, -2))
                .route("down", 200, 6.5, NavigationProfileDraft.EndBehavior.HOVER, to(-4, 5, -2))
                .route("ten and up", 300, 10.0, NavigationProfileDraft.EndBehavior.HOVER, to(4, 10, 4))
                .fly(helper);
    }

    /**
     * The terminal lets go of the craft when it is there: it stays all the same, the speed regulator still works.
     */
    static void autopilotReleasesTheCraft(final GameTestHelper helper) {
        new Trip("release", 44).start(256).route("release", 500, 14.0, NavigationProfileDraft.EndBehavior.RELEASE_CONTROL, to(10, 15, -20)).fly(helper);
    }

    /**
     * To a place as high as where it stands, and back down onto the ground.
     */
    static void autopilotTakesOffAndLands(final GameTestHelper helper) {
        new Trip("low", 49).start(256)
                .route("along the ground", 300, 12.0, NavigationProfileDraft.EndBehavior.HOVER, to(12, 2, 0))
                .route("up", 200, 10.0, NavigationProfileDraft.EndBehavior.HOVER, to(12, 8, -8))
                .route("down onto it", 300, Double.NaN, NavigationProfileDraft.EndBehavior.HOVER, to(4, 0.5, -8)).but(way -> way.lands = true).touching()
                .route("off it", 300, 11.0, NavigationProfileDraft.EndBehavior.HOVER, to(4, 6, 0)).standing()
                .fly(helper);
    }

    /**
     * Round a point, with the nose ahead.
     */
    static void autopilotFliesCircles(final GameTestHelper helper) {
        final Trip trip = new Trip("circle", 53).start(256);
        trip.route("circle", 900, Double.NaN, NavigationProfileDraft.EndBehavior.HOVER, ahead(0, 12, 0),
                by(new NavigationProfileDefinition.OrbitFlightPreset(12.0, NavigationProfileDefinition.OrbitDirection.CLOCKWISE, 0.0, 1.0, 0.0), 20, 12, 0));
        final Circle circle = new Circle(new Vector3d(), 12.0);
        trip.first(() -> circle.middle.set(above(trip.flight.heli.ground, 20, 12, 0))).every(() -> circle.tick(trip.flight.heli.position(), heading(nose(trip.flight.heli))));
        trip.fly(helper, () -> {
            AeroSwashplate.LOGGER.info("[gametest] autopilot circle: {}", circle);
            helper.assertTrue(circle.angle > 180.0 && circle.off < 0.2 && circle.high < 0.4 && circle.slowest > 1.5 && circle.fastest - circle.slowest < 0.2 && circle.nose < 5.0,
                    "the craft should fly round the point, " + circle);
        });
    }

    /**
     * After something with a flight computer that tells where it is: always four meters over it, also round a corner, and then it stands still.
     */
    static void autopilotFliesAfterSomethingThatMoves(final GameTestHelper helper) {
        flyAfter(helper, new Trip("after", 57), ahead(0, 12, 0), NavigationProfileDefinition.AttitudeControl.CUSTOM);
    }

    /**
     * The same with a flight terminal, that turns its nose there. The place over it is higher than the craft at first.
     */
    static void autopilotFliesAfterSomethingWithTheFlightTerminal(final GameTestHelper helper) {
        flyAfter(helper, new Trip("after with the terminal", 95), following(0, 6, 0), NavigationProfileDefinition.AttitudeControl.FOLLOW_FLIGHT_TERMINAL);
    }

    private static void flyAfter(final GameTestHelper helper, final Trip trip, final NavigationProfileDraft.PathDraft first, final NavigationProfileDefinition.AttitudeControl nose) {
        trip.start(256);
        final Cart cart = new Cart();
        // (it goes when the craft is over it)
        trip.add(leg("after", 1000).thrust(0).first(flight -> {
            cart.come(flight, above(flight.heli.ground, 15, 10, 0));
            trip.rig.fly(NavigationProfileDraft.EndBehavior.HOVER, moved(new NavigationProfileDraft.PathDraft[]{first}, flight.heli.ground, new Way(""))[0], after(cart.source(), 4.0, nose));
        }), new Way("after")).every(() -> cart.tick(trip.flight.heli.position()));
        trip.ways.clear();
        trip.fly(helper, () -> {
            AeroSwashplate.LOGGER.info("[gametest] autopilot {}: {}", trip.plan.name, cart);
            helper.assertTrue(cart.furthest < 5.5 && cart.behind < 0.5 && cart.off < 0.1, "the craft should stay over what it flies after, " + cart);
        });
    }

    /**
     * Along curves that begin the way it flies already: the first one upwards, because it has just come up.
     */
    static void autopilotFliesACurve(final GameTestHelper helper) {
        new Trip("curve", 54).start(256)
                .route("curve", 750, 31.0, NavigationProfileDraft.EndBehavior.HOLD_LAST_TARGET, ahead(0, 12, 0),
                        by(new NavigationProfileDefinition.SmoothDirectFlightPreset(Optional.empty()), 25, 12, 0),
                        by(new NavigationProfileDefinition.SmoothDirectFlightPreset(Optional.of((double) helper.absolutePos(FlightGameTests.PAD).getY() + 18.0)), 25, 14, 30))
                .but(way -> {
                    // (the terminal lays the second curve with a big bow, because the craft comes from the other side. It has to stay on it)
                    way.besideMost = 30.0;
                    way.aboveMost = 8.0;
                }).fly(helper);
    }

    /**
     * All of them in the height the craft has already, with the nose to the north: the terminal has every curve begin the way the nose points then, not the
     * way the craft flies.
     */
    static void autopilotFliesCurvesInOneHeight(final GameTestHelper helper) {
        final NavigationProfileDefinition.FlightPreset level = new NavigationProfileDefinition.SmoothDirectFlightPreset(
                Optional.of(helper.absolutePos(FlightGameTests.PAD).getY() + 15.0));
        new Trip("curves in one height", 104).start(256).route("curves in one height", 1200, 56.0, NavigationProfileDraft.EndBehavior.HOLD_LAST_TARGET, to(0, 15, 0),
                by(level, to(40, 15, 0)), by(level, to(40, 15, 40)), by(level, to(0, 15, 40))).but(way -> {
            way.besideMost = 30.0;
            way.pointsTo = 0.0;
        }).fly(helper);
    }

    /**
     * In curves one after the other, more than twice as fast: it has to be slower where they bend most.
     */
    static void autopilotFliesCurvesFast(final GameTestHelper helper) {
        final NavigationProfileDefinition.FlightPreset smooth = new NavigationProfileDefinition.SmoothDirectFlightPreset(Optional.empty());
        final Trip trip = new Trip("fast curves", 93);
        trip.start(256).route("fast curves", 1100, 50.0, NavigationProfileDraft.EndBehavior.HOLD_LAST_TARGET, ahead(0, 15, 0), by(smooth, 60, 20, 30), by(smooth, 60, 15, -60),
                by(smooth, -20, 25, -60)).first(() -> trip.rig.limit(12.0)).but(way -> {
            way.besideMost = 30.0;
            way.aboveMost = 12.0;
            // (it leans the other way within a second between two bends, at 40 km/h)
            way.straysMost = 1.4;
        }).fly(helper);
    }

    /**
     * With a flight terminal it lays wide ones, so that the nose of a craft can be turned along them. This one comes up first, and does not turn its nose
     * upwards for that.
     */
    static void autopilotFliesCurvesWithTheFlightTerminal(final GameTestHelper helper) {
        final NavigationProfileDefinition.FlightPreset smooth = new NavigationProfileDefinition.SmoothDirectFlightPreset(Optional.empty());
        new Trip("curves with the terminal", 94).start(256).route("curves with the terminal", 1600, 72.0, NavigationProfileDraft.EndBehavior.HOVER, following(0, 15, 0),
                following(smooth, 30, 20, -90), following(smooth, 140, 15, -60)).but(way -> {
            way.besideMost = 60.0;
            // (the terminal has the nose point to the goal even if that is only a centimetre away)
            way.turnsMost = 0.21;
        }).fly(helper);
    }

    /**
     * From the ground, without a point above it first: along the ground to begin with, then with the climb to a height first, both without and with a flight
     * terminal.
     */
    static void autopilotTakesOffInACurve(final GameTestHelper helper) {
        final double ground = helper.absolutePos(FlightGameTests.PAD).getY();
        final NavigationProfileDefinition.FlightPreset smooth = new NavigationProfileDefinition.SmoothDirectFlightPreset(Optional.empty());
        final NavigationProfileDefinition.FlightPreset high = new NavigationProfileDefinition.SmoothDirectFlightPreset(Optional.of(ground + 16.0));
        final Consumer<Way> wide = way -> {
            way.besideMost = 60.0;
            way.aboveMost = 8.0;
        };
        new Trip("up in a curve", 96).start(256)
                .route("off the ground", 400, 16.0, NavigationProfileDraft.EndBehavior.HOLD_LAST_TARGET, by(smooth, 10, 14, -40)).touching().but(wide).but(way -> {
                    // (it rises over the edge it leans on before it is in the air, or from where it stands after its start)
                    way.straysMost = 1.9;
                })
                .route("down again", 300, Double.NaN, NavigationProfileDraft.EndBehavior.HOLD_LAST_TARGET, to(10, 0, -40)).touching().but(way -> way.lands = true)
                .route("to a height first", 500, 21.0, NavigationProfileDraft.EndBehavior.HOLD_LAST_TARGET, by(high, 10, 12, -100)).touching().but(wide)
                .route("down once more", 300, Double.NaN, NavigationProfileDraft.EndBehavior.HOLD_LAST_TARGET, to(10, 0, -100)).touching().but(way -> way.lands = true)
                .route("with the terminal", 700, 31.0, NavigationProfileDraft.EndBehavior.HOVER, following(high, 40, 12, -200)).touching().but(wide)
                .fly(helper);
    }

    /**
     * The route has the nose point along the way, also upwards and downwards: straight up at first. The craft leans as it has to, not like that.
     */
    static void autopilotPointsAlongTheWay(final GameTestHelper helper) {
        final NavigationProfileDraft.AxisDraft along = NavigationProfileDraft.AxisDraft.velocityDirection();
        new Trip("along", 60).start(256).route("along", 700, Double.NaN, NavigationProfileDraft.EndBehavior.HOLD_LAST_TARGET, standing(along, along, 0, 14, 0), standing(along, along, 0, 22, -20),
                standing(along, along, 25, 12, -20)).but(way -> {
            way.waits = true;
            way.pointsTo = 90.0;
            way.besideThat = 10.0;
        }).fly(helper);
    }

    /**
     * It turns all the time while it is on its way, and it should have its nose down.
     */
    static void autopilotTurnsOnItsWay(final GameTestHelper helper) {
        final NavigationProfileDraft.AxisDraft down = NavigationProfileDraft.AxisDraft.fixedAngle(-20.0);
        final NavigationProfileDraft.AxisDraft turns = NavigationProfileDraft.AxisDraft.fixedAngularVelocity(0.15);
        final Trip trip = new Trip("turning", 61).start(256);
        final double[] turned = new double[2];
        trip.route("turning", 800, 23.0, NavigationProfileDraft.EndBehavior.HOVER, standing(down, turns, 0, 12, 0), standing(down, turns, 0, 12, -60)).but(way -> {
            way.pointsTo = 0.0;
            // (it turns its nose back to the north when it is there)
            way.turnsMost = 0.21;
        }).every(() -> {
            final double heading = heading(nose(trip.flight.heli));
            turned[0] += Math.abs(Math.IEEEremainder(heading - turned[1], 360.0));
            turned[1] = heading;
        }).fly(helper, () -> {
            AeroSwashplate.LOGGER.info("[gametest] autopilot turning: {}° in all", turned[0]);
            helper.assertTrue(turned[0] > 90.0, "the craft should have turned on its way, " + turned[0] + "°");
        });
    }

    /**
     * With the rings as they come, nobody has set anything on them, and with another side in front.
     */
    static void autopilotWithTheRingsAsTheyCome(final GameTestHelper helper) {
        final Trip trip = new Trip("unset", 56);
        trip.plan.unset = true;
        trip.plan.cargo = heli -> FlightControlRig.loadRaft(heli, Direction.EAST);
        trip.start(256).route("unset", 600, 23.0, NavigationProfileDraft.EndBehavior.HOVER, ahead(0, 12, 0), ahead(25, 12, 0), ahead(25, 18, -15)).but(way -> way.pointsTo = -90.0).fly(helper);
    }

    /**
     * With the tilt ring set to hold angles, as it was told to somebody who flies by redstone.
     */
    static void autopilotWithARingThatHoldsAngles(final GameTestHelper helper) {
        final Trip trip = new Trip("holding", 45);
        trip.plan.hold = 20;
        trip.start(128).route("holding", 500, 16.0, NavigationProfileDraft.EndBehavior.HOVER, to(-20, 12, 20)).fly(helper);
    }

    static void autopilotWithALoadOnOneSide(final GameTestHelper helper) {
        final Trip trip = new Trip("load", 46);
        trip.plan.cargo = heli -> {
            FlightControlRig.loadRaft(heli);
            heli.put(2, 1, 0, Blocks.IRON_BLOCK.defaultBlockState());
            heli.put(2, 1, 1, Blocks.IRON_BLOCK.defaultBlockState());
        };
        trip.start(256).route("load", 500, 15.0, NavigationProfileDraft.EndBehavior.HOVER, to(0, 15, -30)).fly(helper);
    }

    static void autopilotWithSlowRotors(final GameTestHelper helper) {
        final Trip trip = new Trip("slow", 47);
        trip.plan.collective = 10;
        trip.start(64).route("slow", 700, 20.0, NavigationProfileDraft.EndBehavior.HOVER, to(30, 15, 0)).but(way -> way.swaysMost = 3.0).fly(helper);
    }

    /**
     * With the speed regulator set to three times the speed it has when it is placed.
     */
    static void autopilotFliesFast(final GameTestHelper helper) {
        final Trip trip = new Trip("fast", 58);
        trip.start(256).route("fast", 1000, 45.0, NavigationProfileDraft.EndBehavior.HOLD_LAST_TARGET, ahead(0, 15, 0), ahead(0, 15, -200), ahead(100, 25, -200)).first(() -> trip.rig.limit(15.0)).fly(helper);
    }

    /**
     * With so much on board that the rotors lift hardly more than it weighs.
     */
    static void autopilotWithAHeavyLoad(final GameTestHelper helper) {
        final Trip trip = new Trip("heavy", 59);
        trip.plan.cargo = heli -> {
            FlightControlRig.loadRaft(heli);
            for (int x = -1; x <= 1; x++) {
                for (int z = -2; z <= 2; z++) {
                    heli.put(x, 0, z, Blocks.IRON_BLOCK.defaultBlockState());
                }
            }
        };
        trip.start(72).route("heavy", 1000, 45.0, NavigationProfileDraft.EndBehavior.HOVER, to(0, 12, 0), to(0, 12, -40)).fly(helper);
    }

    /**
     * Nobody is near any more while the craft is on its way: it flies on when somebody comes back.
     */
    static void autopilotFliesOnAfterUnloading(final GameTestHelper helper) {
        final Trip trip = new Trip("away", 48);
        trip.start(256).route("there", 300, Double.NaN, NavigationProfileDraft.EndBehavior.HOVER, to(0, 20, -600));
        trip.plan.add(leg("far away", 60).thrust(0).first(flight -> flight.shift(0.0, 0.0, -480.0)), leg("nobody there", 20).thrust(0).first(FlightGameTests.Flight::leave));
        final Way way = new Way("back");
        way.within = 14.0;
        trip.add(leg("back", 500).thrust(0).first(flight -> {
            trip.rig.find(flight.heli.craft);
            way.points.add(above(flight.heli.ground, 0, 20, -600));
        }), way).fly(helper);
    }

    // ------------------------------------------------------------------------------------------------------------
    // the flight terminal, with a pilot in its seat

    /**
     * The speed regulator is on: the craft stays where it is and points where the pilot looks. The altitude stabilizer holds the height.
     */
    static void flightTerminalFollowsThePilot(final GameTestHelper helper) {
        final Trip trip = new Trip("pilot", 50).start(256);
        trip.first(() -> trip.rig.sit());
        trip.view("up", 160, 0.0, 0.0, 12.0).still(view -> view.speed = 0.0)
                .view("east", 300, 90.0, 0.0, 12.0).still(view -> view.speed = 0.0)
                // (it cannot stay there and lean)
                .view("ten down", 100, 90.0, -10.0, 12.0).still(view -> {
                    view.speed = 0.0;
                    view.up = 0.0;
                })
                .view("forwards", 160, 90.0, 0.0, 12.0).first(() -> trip.rig.go(15, 0, 0)).still(view -> {
                    view.speed = 5.0;
                    view.up = -5.0;
                })
                .view("stop", 160, 90.0, 0.0, 12.0).first(() -> trip.rig.go(0, 0, 0)).still(view -> view.speed = 0.0)
                .fly(helper);
    }

    /**
     * Without the speed regulator the craft flies where the pilot leans it: it goes forwards when they look down.
     */
    static void flightTerminalLeansTheCraft(final GameTestHelper helper) {
        final Trip trip = new Trip("leaning", 52).start(256);
        trip.first(() -> {
            trip.rig.sit();
            trip.rig.coast(true);
        });
        trip.view("up", 160, 0.0, 0.0, 12.0)
                .view("ten down", 160, 0.0, -10.0, 12.0)
                .view("ten up", 160, 0.0, 10.0, 12.0)
                .view("level", 160, 0.0, 0.0, 12.0)
                .view("to the right", 200, 60.0, -5.0, 12.0)
                .fly(helper);
    }

    /**
     * The same if the tilt ring would hold the craft level by itself: it does when nobody is there.
     */
    static void flightTerminalWithARingThatHoldsAngles(final GameTestHelper helper) {
        final Trip trip = new Trip("leaning ring", 55);
        trip.plan.hold = 20;
        trip.start(256).first(() -> {
            trip.rig.sit();
            trip.rig.coast(true);
        });
        trip.view("up", 160, 0.0, 0.0, 12.0)
                .view("ten down", 160, 0.0, -10.0, 12.0)
                .view("level", 100, 0.0, 0.0, 12.0)
                .view("nobody there", 160, 0.0, 0.0, 12.0).first(() -> trip.rig.pilot.applyRedstoneSignal("toggle_mouse_control", true, true, 15))
                .fly(helper);
    }

    /**
     * On a route the flight terminal turns the craft.
     */
    static void autopilotWithTheFlightTerminal(final GameTestHelper helper) {
        new Trip("following", 51).start(256).route("following", 600, 26.0, NavigationProfileDraft.EndBehavior.HOVER, following(0, 15, 0), following(20, 15, 0), following(20, 15, -30))
                .fly(helper);
    }

    // ------------------------------------------------------------------------------------------------------------
    // the navigation terminal flies other crafts

    /**
     * Four rotors, each with a thrust ring and nothing else.
     */
    static void autopilotFliesADrone(final GameTestHelper helper) {
        final Way way = new Way("drone");
        way.within = 28.0;
        way.pointsTo = 0.0;
        flyDrone(helper, way, 700, () -> Drone.quadcopter(helper, FlightGameTests.PAD, false), to(0, 12, 0), to(20, 12, -20));
    }

    /**
     * With a tilt ring under each of them it also points where it should.
     */
    static void autopilotFliesATiltingDrone(final GameTestHelper helper) {
        final Way way = new Way("tilting drone");
        way.within = 36.0;
        way.pointsTo = 0.0;
        way.turnsMost = 0.06;
        flyDrone(helper, way, 900, () -> Drone.quadcopter(helper, FlightGameTests.PAD, true), ahead(0, 12, 0), ahead(20, 12, 0), ahead(20, 16, -20));
    }

    /**
     * One rotor, and one at the end of the tail. That pushes the craft to a side, and it leans against it.
     */
    static void autopilotWithATailRotor(final GameTestHelper helper) {
        final Way way = new Way("tail rotor");
        way.within = 21.0;
        way.pointsTo = 0.0;
        way.swaysMost = 6.0;
        flyDrone(helper, way, 700, () -> Drone.helicopter(helper, FlightGameTests.PAD, true), to(0, 12, 0), to(0, 12, -30));
    }

    private static void flyDrone(final GameTestHelper helper, final Way way, final int ticks, final Supplier<Drone> build, final NavigationProfileDraft.PathDraft... paths) {
        final int rpm = 128;
        FlightGameTests.open(helper);
        final Drone drone = build.get();
        FlightControlRig.loadDrone(drone);
        final FlightControlRig[] rig = new FlightControlRig[1];
        final KeptChunks chunks = new KeptChunks(helper.getLevel());
        helper.onEachTick(() -> {
            if (!way.points.isEmpty()) {
                helper.assertTrue(!drone.craft.isRemoved(), "the craft is gone, " + way);
                chunks.follow(drone.craft.logicalPose().position());
                way.tick(new Vector3d(drone.craft.logicalPose().position()), drone.lean(), drone.heading(), drone.rate(), rig[0].terminal);
            }
        });
        helper.startSequence().thenExecuteAfter(3, drone::assemble).thenExecuteAfter(6, () -> {
            drone.find();
            rig[0] = new FlightControlRig(helper, drone.ground.getY(), drone.craft);
            for (final Drone.Head head : drone.heads) {
                rig[0].link(drone.on(head.mount()));
                drone.motor(head, rpm);
            }
            rig[0].pointForward(rig[0].speed, rig[0].turning);
            rig[0].start(rig[0].attitude, rig[0].altitude, rig[0].speed, rig[0].turning, rig[0].terminal);
            rig[0].hold(Double.NaN);
            rig[0].level(false, false);
        }).thenExecuteAfter(40 + rpm / 4, () -> rig[0].fly(NavigationProfileDraft.EndBehavior.HOVER, moved(paths, drone.ground, way))).thenExecuteAfter(ticks, () -> {
            AeroSwashplate.LOGGER.info("[gametest] autopilot {}", way);
            chunks.release();
            way.check(helper);
            drone.remove();
        }).thenSucceed();
    }
}
