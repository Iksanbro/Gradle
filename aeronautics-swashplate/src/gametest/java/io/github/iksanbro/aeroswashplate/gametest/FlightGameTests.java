package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.api.sublevel.KinematicContraption;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.mount.BladeHinge;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;

/**
 * Stress test of a whole coaxial helicopter ({@link Helicopter}): built from blocks, assembled by its physics assembler
 * and flown from the ground up by remote control, by hand and on the angle hold.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FlightGameTests {
    private static final String FIELD = "field";
    static final BlockPos PAD = new BlockPos(12, 0, 12);

    private FlightGameTests() {
    }

    /**
     * A stretch of a flight: where the signals stand. Unless told otherwise the pilot works the thrust so that the craft
     * keeps its height.
     */
    static final class Leg {
        final String name;
        final int ticks;
        /** speed to climb with [m/s], or NaN for {@code thrust} as it is */
        double climb;
        int thrust;
        int north;
        int east;
        int south;
        int west;
        int differential;
        /** speed of the motor from here on, null: as it was */
        Integer rpm;
        Consumer<Flight> first;
        Consumer<Leg> every;
        /** something may touch the craft in this stretch */
        boolean touching;
        /** it stands on the ground when this stretch begins, but for that nothing touches it */
        boolean standing;

        private Leg(final String name, final int ticks) {
            this.name = name;
            this.ticks = ticks;
        }

        Leg climb(final double speed) {
            this.climb = speed;
            return this;
        }

        Leg thrust(final int signal) {
            this.climb = Double.NaN;
            this.thrust = signal;
            return this;
        }

        Leg tilt(final int north, final int east, final int south, final int west) {
            this.north = north;
            this.east = east;
            this.south = south;
            this.west = west;
            return this;
        }

        Leg differential(final int signal) {
            this.differential = signal;
            return this;
        }

        Leg rpm(final int speed) {
            this.rpm = speed;
            return this;
        }

        /** the ground or another craft may touch this one: nobody can tell then what else has turned it */
        Leg touching() {
            this.touching = true;
            return this;
        }

        /** it takes off from the ground: what holds it there turns it as well until it is up */
        Leg standing() {
            this.standing = true;
            return this;
        }

        /** done as this stretch begins */
        Leg first(final Consumer<Flight> action) {
            this.first = action;
            return this;
        }

        /** done every tick, before the signals go out */
        Leg every(final Consumer<Leg> action) {
            this.every = action;
            return this;
        }
    }

    static Leg leg(final String name, final int ticks) {
        return new Leg(name, ticks);
    }

    static final class Flown {
        final Leg leg;
        double yaw;
        double yawRate;
        /** the fastest it turned about its mast because of torques nobody made [deg/s] */
        double ghost;
        /** the fastest it turned at all [deg/s] */
        double fastest;
        /** on the angle hold */
        boolean held;
        double most;
        double off;
        double wander;
        /** when it last was more than a degree off the angle of the signals [s] */
        double there;
        double lean;
        double rate;
        double height;
        double climb;
        double speed;
        double signal;
        /** speed of the rotors [RPM] */
        double rpm;

        Flown(final Leg leg) {
            this.leg = leg;
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "%s: yaw %.2f° (%.2f°/s at the end, %.2f from nowhere), leans %.1f° (at most %.1f°, off %.2f°, last second %.2f°, there after %.1f s), turning %.3f rad/s, height %.1f, climbs %.2f, speed %.1f m/s, thrust signal %.0f, %.0f rpm",
                    this.leg.name, this.yaw, this.yawRate, this.ghost, this.lean, this.most, this.off, this.wander, this.there, this.rate, this.height, this.climb, this.speed, this.signal, this.rpm);
        }
    }

    static final class Plan {
        final String name;
        int id = 1;
        int blades = 4;
        boolean tail = true;
        boolean deck;
        boolean gearshift;
        boolean raft;
        BlockPos pad = PAD;
        /** range of the thrust ring [deg] */
        int collective = 5;
        /** the tilt ring holds the angle, with this range [deg]; 0: by hand */
        int hold = 20;
        /** range of the tilt ring by hand [deg] */
        int cyclic = 3;
        /** nobody sets the rings: they are as they come */
        boolean unset;
        /** the craft is left where it is after the flight */
        boolean stays;
        /** what else goes into the cabin before the craft is assembled */
        @Nullable Consumer<Helicopter> cargo;
        final List<Leg> legs = new ArrayList<>();

        Plan(final String name, final int id) {
            this.name = name;
            this.id = id;
        }

        Plan add(final Leg... more) {
            this.legs.addAll(List.of(more));
            return this;
        }

        /** on the ground until the rotors turn, then up to about ten blocks */
        Plan takeOff(final int rpm) {
            return this.add(leg("spin up", 40 + rpm / 4).thrust(0).rpm(rpm).touching(), leg("take off", 80).climb(3.0).touching(), leg("hover", 40));
        }
    }

    static void fly(final GameTestHelper helper, final Plan plan, final Consumer<Flight> check) {
        flyTogether(helper, List.of(plan), flights -> check.accept(flights.get(0)));
    }

    static void flyTogether(final GameTestHelper helper, final List<Plan> plans, final Consumer<List<Flight>> check) {
        open(helper);
        final List<Flight> flights = new ArrayList<>();
        final Set<UUID> ours = new HashSet<>();
        for (final Plan plan : plans) {
            final Helicopter heli = new Helicopter(helper, plan.pad, plan.blades, plan.tail);
            heli.deck = plan.deck;
            heli.gearshift = plan.gearshift;
            heli.raft = plan.raft;
            heli.build();
            if (plan.cargo != null) {
                plan.cargo.accept(heli);
            }
            flights.add(new Flight(heli, plan, ours));
        }
        final boolean[] state = new boolean[2];
        helper.onEachTick(() -> {
            if (!state[0] || state[1]) {
                return;
            }
            flights.forEach(Flight::tick);
            flights.forEach(Flight::sweep);
            if (flights.stream().allMatch(Flight::done)) {
                state[1] = true;
                flights.forEach(Flight::land);
                flights.forEach(flight -> AeroSwashplate.LOGGER.info("[gametest] flight {}", flight));
                AeroSwashplate.LOGGER.info("[gametest] a tick with {} crafts took {} ms", flights.size(),
                        String.format(Locale.ROOT, "%.2f", helper.getLevel().getServer().getAverageTickTimeNanos() / 1.0e6));
                check.accept(flights);
                // (nothing may be in the way of the next one)
                flights.stream().filter(flight -> !flight.plan.stays).forEach(flight -> flight.heli.remove());
                helper.succeed();
            }
        });
        helper.startSequence()
                .thenExecuteAfter(2, () -> flights.forEach(flight -> flight.heli.assemble()))
                .thenExecuteAfter(4, () -> {
                    for (final Flight flight : flights) {
                        flight.heli.find().tune(flight.plan.id);
                        flight.prepare();
                    }
                    state[0] = true;
                });
    }

    /**
     * Takes the walls and the roof around the test away, and everything other tests have left in the world, crafts,
     * buildings and items: a flight is alone in its batch, and it goes far beyond its own field.
     */
    static void open(final GameTestHelper helper) {
        final ServerLevel level = helper.getLevel();
        final SubLevelContainer container = SubLevelContainer.getContainer(level);
        final BitSet plots = (BitSet) container.getOccupancy().clone();
        for (final SubLevel left : List.copyOf(container.getAllSubLevels())) {
            if (!left.isRemoved()) {
                container.removeSubLevel(left, SubLevelRemovalReason.REMOVED);
            }
        }
        // a craft that has only just been loaded gets its glue from the disk a moment later, even when it is gone by then: no
        // other craft may stand in its place
        container.getOccupancy().or(plots);
        final BlockPos corner = helper.absolutePos(BlockPos.ZERO);
        for (int x = -2; x <= 26; x++) {
            for (int z = -2; z <= 26; z++) {
                for (int y = -1; y <= 18; y++) {
                    final BlockPos pos = corner.offset(x, y, z);
                    if (level.getBlockState(pos).is(Blocks.BARRIER)) {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                    }
                }
            }
        }

        // the tests stand in rows from the origin on, 8 in a row, and this one is the last so far
        final AABB field = helper.getBounds();
        final int ground = corner.getY() - 1;
        for (int chunkX = -2; chunkX <= 20; chunkX++) {
            for (int chunkZ = -2; chunkZ <= (corner.getZ() >> 4) + 6; chunkZ++) {
                final LevelChunk chunk = level.getChunk(chunkX, chunkZ);
                for (int section = level.getSectionIndex(ground); section < level.getSectionsCount(); section++) {
                    if (chunk.getSection(section).hasOnlyAir()) {
                        continue;
                    }
                    final int bottom = SectionPos.sectionToBlockCoord(level.getSectionYFromSectionIndex(section));
                    for (final BlockPos pos : BlockPos.betweenClosed(chunk.getPos().getMinBlockX(), Math.max(ground, bottom), chunk.getPos().getMinBlockZ(),
                            chunk.getPos().getMaxBlockX(), bottom + 15, chunk.getPos().getMaxBlockZ())) {
                        if (!chunk.getBlockState(pos).isAir() && !field.contains(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)) {
                            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2 | 16);
                        }
                    }
                }
            }
        }
        // what is put next to the field has to be in chunks that are awake, or Sable puts it away at once
        if (around != null) {
            around.release();
        }
        around = new KeptChunks(level);
        around.keep(new ChunkPos(BlockPos.containing(field.getCenter())));
        // (the links of connectors that went just now, too)
        Dropped.begin(level);
    }

    private static @Nullable KeptChunks around;

    static final class Flight {
        final Helicopter heli;
        final Plan plan;
        final List<Flown> flown = new ArrayList<>();
        Helicopter.Watch watch;
        Momentum momentum;
        int leg;
        int inLeg;
        double trim;
        private double yawBefore;
        private double heightBefore;
        private int clock;
        private final KeptChunks chunks;
        /** the crafts of this test and everything that belongs to them */
        final Set<UUID> ours;
        private @Nullable UUID away;
        private boolean gone;
        private int awayTicks;

        Flight(final Helicopter heli, final Plan plan) {
            this(heli, plan, new HashSet<>());
        }

        Flight(final Helicopter heli, final Plan plan, final Set<UUID> ours) {
            this.heli = heli;
            this.plan = plan;
            this.ours = ours;
            this.chunks = new KeptChunks(heli.level);
        }

        /**
         * Crafts of other tests that had been unloaded come back with the chunks this one flies over: out of its way with
         * them.
         */
        private void sweep() {
            final SubLevelContainer container = SubLevelContainer.getContainer(this.heli.level);
            for (final SubLevel other : List.copyOf(container.getAllSubLevels())) {
                if (!other.isRemoved() && !this.ours.contains(other.getUniqueId())) {
                    container.removeSubLevel(other, SubLevelRemovalReason.REMOVED);
                }
            }
        }

        void prepare() {
            if (!this.plan.unset) {
                this.heli.thrustRing.setPitchRange(this.plan.collective);
                this.hold(this.plan.hold);
            }
            this.join();
        }

        /**
         * Hands the tilt ring to the angle hold with a range [deg], or back to the pilot: 0.
         */
        void hold(final int range) {
            this.plan.hold = range;
            this.heli.tiltRing.setMixing(range > 0 ? SwashplateBlockEntity.MixingMode.HOLD_ANGLE : SwashplateBlockEntity.MixingMode.CYCLIC_ONLY);
            this.heli.tiltRing.setPitchRange(range > 0 ? range : this.plan.cyclic);
        }

        boolean done() {
            return this.leg >= this.plan.legs.size();
        }

        /**
         * Something hits the craft: it turns all of a sudden.
         *
         * @param rate change of the rate, in its own frame [rad/s]
         */
        void blow(final double x, final double y, final double z) {
            final Vector3d rate = this.heli.craft.logicalPose().transformNormal(new Vector3d(x, y, z));
            RigidBodyHandle.of(this.heli.craft).addLinearAndAngularVelocity(new Vector3d(), rate);
            // the rotors with it: they are bolted to it
            for (final ServerSubLevel rotor : this.heli.bodies()) {
                if (rotor != this.heli.craft) {
                    final Vector3d arm = new Vector3d(rotor.logicalPose().position()).sub(this.heli.craft.logicalPose().position());
                    RigidBodyHandle.of(rotor).addLinearAndAngularVelocity(new Vector3d(rate).cross(arm), rate);
                }
            }
            this.touched();
        }

        /**
         * Something throws the craft up, or down.
         *
         * @param speed how much faster it goes up all of a sudden [m/s]
         */
        void toss(final double speed) {
            for (final ServerSubLevel body : this.heli.bodies()) {
                RigidBodyHandle.of(body).addLinearAndAngularVelocity(new Vector3d(0.0, speed, 0.0), new Vector3d());
            }
            this.touched();
        }

        /**
         * Something else than the air has changed how the craft moves.
         */
        private void touched() {
            if (this.momentum != null) {
                this.momentum.clear();
            }
        }

        /**
         * Puts the craft somewhere else as it flies.
         */
        void shift(final double x, final double y, final double z) {
            final ChunkPos there = new ChunkPos(BlockPos.containing(this.heli.position().x + x, 0.0, this.heli.position().z + z));
            this.chunks.keep(there);
            this.heli.level.getChunk(there.x, there.z);
            AngleHoldGameTests.shift(this.heli.level, this.heli.craft, this.heli.mounts, new Vector3d(x, y, z));
            this.touched();
        }

        /**
         * Nobody is near any more: the chunks around the craft are unloaded, and the craft with them. Then somebody comes back.
         */
        void leave() {
            this.away = this.heli.craft.getUniqueId();
            this.awayTicks = 0;
            this.chunks.release();
        }

        /**
         * @return the craft is still away
         */
        private boolean away() {
            final SubLevelContainer container = SubLevelContainer.getContainer(this.heli.level);
            this.awayTicks++;
            this.heli.helper.assertTrue(this.awayTicks < 600, "the craft should be unloaded and loaded again, unloaded: " + this.gone);
            if (!this.gone) {
                this.gone = this.heli.craft.isRemoved();
                if (this.gone) {
                    AeroSwashplate.LOGGER.info("[gametest] flight {}: unloaded after {} ticks", this.plan.name, this.awayTicks);
                    this.awayTicks = 0;
                }
                return true;
            }
            if (this.awayTicks == 40) {
                this.follow();
            }
            if (!(container.getSubLevel(this.away) instanceof final ServerSubLevel back) || back.isRemoved()) {
                return true;
            }
            if (this.heli.craft != back) {
                this.heli.craft = back;
                this.awayTicks = 100;
            }
            // (the blocks of a craft begin to tick a moment after it is there)
            if (this.awayTicks < 105) {
                return true;
            }
            AeroSwashplate.LOGGER.info("[gametest] flight {}: loaded again", this.plan.name);
            this.heli.findParts();
            this.join();
            this.away = null;
            this.gone = false;
            return false;
        }

        /**
         * Begins to watch the craft.
         */
        void join() {
            this.watch = this.heli.new Watch();
            this.momentum = null;
            this.yawBefore = 0.0;
        }

        /**
         * @return where the signals of a stretch want the craft to lean, in its frame [deg]
         */
        private Vector3d target(final Leg now) {
            final Vector3d target = new Vector3d(now.east - now.west, 0.0, now.south - now.north).mul(this.plan.hold / 15.0);
            return target.length() > this.plan.hold && this.plan.hold > 0 ? target.normalize(this.plan.hold) : target;
        }

        void tick() {
            if (this.done()) {
                return;
            }
            final GameTestHelper helper = this.heli.helper;
            if (this.away != null && this.away()) {
                return;
            }
            helper.assertTrue(!this.heli.craft.isRemoved(), "the craft is gone, " + this);
            // (the rotors come together only when they begin to turn)
            this.heli.parts().forEach(part -> this.ours.add(part.getUniqueId()));
            if (this.clock++ % 10 == 0) {
                this.follow();
            }
            final Leg now = this.plan.legs.get(this.leg);
            if (this.inLeg == 0 && this.flown.size() == this.leg) {
                if (now.first != null) {
                    now.first.accept(this);
                }
                if (now.rpm != null) {
                    this.heli.motor(now.rpm);
                }
                this.flown.add(new Flown(now));
                this.yawBefore = this.watch.yaw;
                this.heightBefore = this.heli.position().y;
                if (this.away != null) {
                    return;
                }
            }
            if (now.every != null) {
                now.every.accept(now);
            }
            final Flown result = this.flown.get(this.leg);
            final Vector3d velocity = this.heli.velocity();
            int thrust = now.thrust;
            if (!Double.isNaN(now.climb) && this.heli.lean().length() > 75.0) {
                // the rotors would pull it down
                thrust = 0;
            } else if (!Double.isNaN(now.climb)) {
                final double error = now.climb - velocity.y;
                this.trim = Math.max(0.0, Math.min(15.0, this.trim + 0.05 * error));
                thrust = (int) Math.round(Math.max(0.0, Math.min(15.0, this.trim + error)));
            }
            this.heli.control(thrust, now.north, now.east, now.south, now.west, now.differential);
            this.watch.tick();

            final Vector3d lean = this.heli.lean();
            final Vector3d rate = this.heli.rate();
            result.signal = thrust;
            result.held = this.plan.hold > 0;
            result.yaw = this.watch.yaw - this.yawBefore;
            result.yawRate = Math.toDegrees(rate.y);
            result.rpm = this.heli.mounts.stream().mapToDouble(mount -> Math.abs(mount.getRotorRpm())).max().orElse(0.0);
            if (this.momentum == null && this.heli.mounts.stream().allMatch(RotorMountBlockEntity::isAssembled)) {
                this.momentum = Momentum.watch(this.heli.bodies());
            }
            if (this.momentum != null) {
                if (now.touching || now.standing && this.heli.position().y < this.heightBefore + 0.05) {
                    this.momentum.clear();
                }
                result.ghost = Math.max(result.ghost, Math.abs(this.momentum.yaw()));
            }
            result.fastest = Math.max(result.fastest, Math.toDegrees(rate.length()));
            result.lean = lean.length();
            result.most = Math.max(result.most, result.lean);
            result.off = lean.distance(this.target(now));
            if (result.off > 1.0) {
                result.there = (this.inLeg + 1) / 20.0;
            }
            if (this.inLeg >= now.ticks - 20) {
                result.wander = Math.max(result.wander, result.off);
            }
            result.rate = Math.hypot(rate.x, rate.z);
            result.height = this.heli.position().y - this.heli.ground.getY();
            result.climb = velocity.y;
            result.speed = velocity.length();
            if (++this.inLeg >= now.ticks) {
                this.inLeg = 0;
                this.leg++;
            }
        }

        /**
         * Keeps the chunks around the craft loaded, like the player who flies it would.
         */
        void follow() {
            this.chunks.follow(this.heli.position());
        }

        /**
         * Leaves the craft in the air for the next run of the server, see {@link #flyOn}. Its chunks stay loaded until the server stops.
         */
        void leaveTo(final Path file) {
            this.follow();
            final Vector3d at = this.heli.position();
            write(file, this.heli.craft.getUniqueId() + " " + at.x + " " + at.y + " " + at.z);
        }

        void land() {
            this.chunks.release();
            Momentum.forget(this.heli.craft);
        }

        Flown last() {
            return this.flown.get(this.flown.size() - 1);
        }

        @Override
        public String toString() {
            return this.plan.name + ": mass " + String.format(Locale.ROOT, "%.0f", this.heli.mass()) + ", " + this.heli.links() + " links, " + this.watch + " | "
                    + this.flown.stream().map(Flown::toString).collect(java.util.stream.Collectors.joining(" | "));
        }
    }

    // ------------------------------------------------------------------------------------------------------------
    // the angle hold

    /**
     * On its last second the craft is at the angle of the signals, and it never turned by itself.
     *
     * @param yaw how far it may turn about its mast on one stretch [deg]: a craft that is not as heavy one way as the other
     *            turns a little when it leans another way than before, like every body in space
     */
    private static void steady(final Flight flight, final double off, final double yaw) {
        final GameTestHelper helper = flight.heli.helper;
        whole(flight);
        boolean steered = false;
        for (final Flown stretch : flight.flown) {
            steered |= stretch.leg.differential != 0;
            if (stretch.leg.ticks >= 80 && stretch.held && !stretch.leg.touching) {
                // (while it turns the angle turns with it)
                helper.assertTrue(stretch.wander < off + (stretch.leg.differential != 0 ? 2.0 : 0.0) && stretch.rate < 0.06,
                        "the craft should be at the angle of its signals, " + stretch + ". All: " + flight);
            }
            helper.assertTrue(steered || Math.abs(stretch.yaw) < yaw, "the craft should not turn by itself, " + stretch + ". All: " + flight);
        }
    }

    /**
     * Nothing broke, and nothing turned the craft but its rotors.
     */
    static void whole(final Flight flight) {
        final GameTestHelper helper = flight.heli.helper;
        flight.watch.sound(flight.toString());
        for (final Flown stretch : flight.flown) {
            // (a hard blow turns it by several degrees in a single step of the physics)
            helper.assertTrue(stretch.ghost < 0.3 + 0.001 * stretch.fastest, "torques from nowhere should not turn the craft, " + stretch + ". All: " + flight);
        }
        helper.assertTrue(flight.heli.links() == 8, "every blade should keep its link, " + flight);
    }

    /**
     * Whatever happened: the craft is whole, level and at rest in the end of the stretches that are called {@code name}.
     */
    private static void calm(final Flight flight, final String name) {
        whole(flight);
        int found = 0;
        for (final Flown stretch : flight.flown) {
            if (stretch.leg.name.equals(name)) {
                found++;
                flight.heli.helper.assertTrue(stretch.wander < 1.0 && stretch.rate < 0.03, "the craft should be level and at rest again, " + stretch + ". All: " + flight);
            }
        }
        flight.heli.helper.assertTrue(found > 0, "no stretch " + name);
    }

    private static Plan holdProgram(final String name, final int id, final int rpm) {
        // slower rotors take longer to swing it over
        final int swing = rpm < 200 ? 150 : 100;
        final Plan plan = new Plan(name, id).takeOff(rpm).add(
                leg("north", 80).tilt(15, 0, 0, 0),
                leg("south at once", swing).tilt(0, 0, 15, 0),
                leg("east", 100).tilt(0, 15, 0, 0),
                leg("west at once", swing).tilt(0, 0, 0, 15),
                leg("north-east", 100).tilt(10, 10, 0, 0),
                leg("south-west at once", swing).tilt(0, 0, 10, 10),
                leg("a little north", 80).tilt(3, 0, 0, 0));
        for (int i = 0; i < 4; i++) {
            plan.add(leg("flick north", 6).tilt(15, 0, 0, 0), leg("flick south", 6).tilt(0, 0, 15, 0));
        }
        plan.collective = rpm < 200 ? 9 : 5;
        return plan.add(
                leg("level", 80),
                leg("north climbing", 80).tilt(10, 0, 0, 0).climb(4.0),
                leg("north sinking", 80).tilt(10, 0, 0, 0).climb(-3.0),
                leg("south, thrust to and fro", swing).tilt(0, 0, 10, 0).every(l -> l.climb = l.climb > 0.0 ? -4.0 : 4.0),
                leg("south, faster", 100).tilt(0, 0, 10, 0).rpm(Math.min(256, rpm * 3 / 2)),
                leg("south, slower", 100).tilt(0, 0, 10, 0).rpm(rpm * 3 / 4),
                leg("level", 100).rpm(rpm),
                leg("north, turning left", 80).tilt(10, 0, 0, 0).differential(5),
                leg("north, turning right", 80).tilt(10, 0, 0, 0).differential(-5),
                leg("level", 100));
    }

    /**
     * The blades are carried by their hubs, and the craft carries their weight: it is as heavy as all of its parts, and
     * their mass sits where the blades are.
     */
    @GameTest(template = FIELD, batch = "flight_weight", timeoutTicks = 200)
    public static void theBladesWeighWhereTheyAre(final GameTestHelper helper) {
        open(helper);
        final Helicopter heli = new Helicopter(helper, PAD, 4, true).build();
        helper.runAtTickTime(2, heli::assemble);
        helper.runAtTickTime(6, () -> heli.find().motor(64));
        helper.runAtTickTime(60, () -> {
            final SubLevelContainer container = SubLevelContainer.getContainer(helper.getLevel());
            final List<KinematicContraption> carried = List.copyOf(heli.craft.getPlot().getContraptions());
            helper.assertTrue(carried.size() == 2, "the craft should carry the blades of two rotors, got " + carried.size());
            double all = 0.0;
            final StringBuilder info = new StringBuilder();
            for (final RotorMountBlockEntity mount : heli.mounts) {
                double mass = 0.0;
                final Vector3d center = new Vector3d();
                for (final BladeHinge hinge : mount.getHub().getHinges()) {
                    final SubLevel blade = container.getSubLevel(hinge.blade());
                    final MassData data = ((ServerSubLevel) blade).getMassTracker();
                    final Vector3d at = blade.logicalPose().transformPosition(new Vector3d(data.getCenterOfMass()));
                    center.fma(data.getMass(), heli.craft.logicalPose().transformPositionInverse(at));
                    mass += data.getMass();
                }
                center.div(mass);
                all += mass;
                final KinematicContraption weight = carried.stream()
                        .min(Comparator.comparingDouble(c -> c.sable$getPosition(1.0).distance(center))).orElseThrow();
                final double off = weight.sable$getPosition(1.0).distance(center);
                info.append(String.format(Locale.ROOT, " blades of %.3f kpg, %.4f over the mount: carried as %.3f, %.4f blocks off;", mass,
                        center.y - mount.getBlockPos().getY() - 0.5, weight.sable$getMassTracker().getMass(), off));
                helper.assertTrue(mount.getHub().getHinges().size() == 4 && mass > 0.0, "the rotor should have four blades," + info);
                helper.assertTrue(Math.abs(weight.sable$getMassTracker().getMass() - mass) < 1.0e-6 * mass && off < 0.01, "the blades should weigh where they are," + info);
            }
            final double whole = heli.craft.getMassTracker().getMass();
            final double hull = heli.craft.getSelfMassTracker().getMass();
            AeroSwashplate.LOGGER.info("[gametest] the weight of the blades:{} the hull {}, together {}", info, hull, whole);
            helper.assertTrue(Math.abs(whole - hull - all) < 1.0e-6 * whole, "the craft should be as heavy as its parts," + info + " the hull " + hull + ", together " + whole);
            helper.succeed();
        });
    }

    @GameTest(template = FIELD, batch = "flight_hold", timeoutTicks = 3000)
    public static void flightOnTheAngleHold(final GameTestHelper helper) {
        fly(helper, holdProgram("on the angle hold", 1, 128), flight -> steady(flight, 1.5, 12.0));
    }

    @GameTest(template = FIELD, batch = "flight_hold_fast", timeoutTicks = 3000)
    public static void flightOnTheAngleHoldAtTopSpeed(final GameTestHelper helper) {
        fly(helper, holdProgram("on the angle hold at top speed", 2, 256), flight -> steady(flight, 1.5, 12.0));
    }

    /**
     * The rotors turned against each other by a gearshift between them, the upper one built exactly like the lower one:
     * the same flight at top speed.
     */
    @GameTest(template = FIELD, batch = "flight_gearshift", timeoutTicks = 3000)
    public static void flightWithAGearshift(final GameTestHelper helper) {
        final Plan plan = holdProgram("with a gearshift", 20, 256);
        plan.gearshift = true;
        fly(helper, plan, flight -> {
            helper.assertTrue(!flight.heli.repeater.isReversing(), "the gearshift should turn the upper rotor, not the repeater ring");
            steady(flight, 1.5, 12.0);
        });
    }

    // ------------------------------------------------------------------------------------------------------------
    // by hand

    /**
     * Short pulses of the tilt ring, each followed by one the other way. After each the craft stops turning and keeps the
     * angle it has got to.
     */
    @GameTest(template = FIELD, batch = "flight_hand", timeoutTicks = 3000)
    public static void flightByHand(final GameTestHelper helper) {
        final Plan plan = new Plan("by hand", 3).takeOff(128);
        plan.tail = false;
        plan.hold = 0;
        plan.cyclic = 5;
        plan.add(leg("pulse north", 8).tilt(15, 0, 0, 0), leg("wait", 40), leg("pulse south", 8).tilt(0, 0, 15, 0), leg("wait", 40),
                leg("pulse south", 8).tilt(0, 0, 15, 0), leg("wait", 40), leg("pulse north", 8).tilt(15, 0, 0, 0), leg("wait", 40),
                leg("pulse east", 8).tilt(0, 15, 0, 0), leg("wait", 40), leg("pulse west", 8).tilt(0, 0, 0, 15), leg("wait", 40),
                leg("thrust to and fro", 80).thrust(0).every(l -> l.thrust = l.thrust > 0 ? 0 : 15), leg("hover", 40),
                leg("256 rpm", 80).rpm(256), leg("64 rpm", 60).rpm(64), leg("128 rpm", 80).rpm(128),
                leg("turning left", 40).differential(3), leg("turning right", 40).differential(-3), leg("hover", 100));
        fly(helper, plan, flight -> {
            steady(flight, 1.5, 1.0);
            for (final Flown stretch : flight.flown) {
                if (stretch.leg.name.equals("wait")) {
                    helper.assertTrue(stretch.rate < 0.01, "after a pulse the craft should stop turning, " + stretch + ". All: " + flight);
                }
            }
            helper.assertTrue(flight.flown.get(4).lean > 3.0, "a pulse should lean the craft, " + flight.flown.get(4) + ". All: " + flight);
        });
    }

    // ------------------------------------------------------------------------------------------------------------
    // rough handling

    /**
     * New signals all the time, everything at once.
     */
    private static Consumer<Leg> wild(final long seed, final int lowest) {
        final Random random = new Random(seed);
        final int[] wait = {0};
        return now -> {
            if (wait[0]-- > 0) {
                return;
            }
            wait[0] = random.nextInt(3) == 0 ? 10 + random.nextInt(30) : random.nextInt(6);
            now.thrust(lowest + random.nextInt(16 - lowest));
            final int[] tilt = new int[4];
            tilt[random.nextInt(4)] = random.nextInt(16);
            tilt[random.nextInt(4)] = random.nextInt(16);
            now.tilt(tilt[0], tilt[1], tilt[2], tilt[3]);
            now.differential(random.nextInt(3) == 0 ? random.nextInt(9) - 4 : 0);
        };
    }

    @GameTest(template = FIELD, batch = "flight_wild_hold", timeoutTicks = 3000)
    public static void wildSignalsOnTheAngleHold(final GameTestHelper helper) {
        final Plan plan = new Plan("wild signals on the angle hold", 4).takeOff(256).add(leg("higher", 80).climb(8.0),
                leg("wild signals", 300).every(wild(1, 0)), leg("calming down", 160),
                leg("wild signals", 200).rpm(128).every(wild(2, 5)), leg("calming down", 200).rpm(256));
        fly(helper, plan, flight -> calm(flight, "calming down"));
    }

    /**
     * The same without the angle hold, which then has to catch the craft.
     */
    @GameTest(template = FIELD, batch = "flight_wild_hand", timeoutTicks = 3000)
    public static void wildSignalsByHand(final GameTestHelper helper) {
        final Plan plan = new Plan("wild signals by hand", 5).takeOff(256);
        plan.hold = 0;
        plan.add(leg("higher", 160).climb(8.0), leg("wild signals", 200).every(wild(3, 2)),
                leg("calming down", 200).first(flight -> flight.hold(20)),
                leg("wild signals", 200).first(flight -> flight.hold(0)).every(wild(4, 2)),
                leg("calming down", 200).first(flight -> flight.hold(20)));
        fly(helper, plan, flight -> calm(flight, "calming down"));
    }

    /**
     * Blows from outside, up to over the top: the angle hold brings the craft back.
     */
    @GameTest(template = FIELD, batch = "flight_blows", timeoutTicks = 3000)
    public static void blowsInFlight(final GameTestHelper helper) {
        final Plan plan = new Plan("blows", 6).takeOff(256).add(leg("higher", 160).climb(8.0),
                leg("after a blow", 100).first(flight -> flight.blow(2.0, 0.0, 0.0)),
                leg("after a blow", 100).first(flight -> flight.blow(0.0, 0.0, -2.0)),
                leg("after a blow", 100).first(flight -> flight.blow(3.0, 0.0, 3.0)),
                leg("after a blow", 100).first(flight -> flight.blow(-6.0, 0.0, 0.0)),
                leg("after a blow", 100).first(flight -> flight.blow(0.0, 2.0, 0.0)),
                leg("over the top", 66).tilt(15, 0, 0, 0).first(flight -> {
                    flight.shift(0.0, 60.0, 0.0);
                    flight.plan.cyclic = 15;
                    flight.hold(0);
                }),
                leg("after a blow", 200).first(flight -> flight.hold(20)));
        fly(helper, plan, flight -> {
            calm(flight, "after a blow");
            helper.assertTrue(flight.flown.stream().anyMatch(stretch -> stretch.leg.name.equals("over the top") && stretch.most > 90.0),
                    "it should have been upside down, " + flight);
        });
    }

    /**
     * A long flight: nothing creeps in.
     */
    @GameTest(template = FIELD, batch = "flight_long", timeoutTicks = 3000)
    public static void longFlight(final GameTestHelper helper) {
        final Plan plan = new Plan("long flight", 7).takeOff(256).add(leg("long hover", 1000), leg("long way north", 500).tilt(8, 0, 0, 0), leg("hover", 100));
        fly(helper, plan, flight -> {
            steady(flight, 0.3, 1.0);
            calm(flight, "long hover");
        });
    }

    /**
     * Down and up again: softly, with the motor stopped in between, and falling from ten blocks.
     */
    @GameTest(template = FIELD, batch = "flight_landing", timeoutTicks = 3000)
    public static void landings(final GameTestHelper helper) {
        final Plan plan = new Plan("landings", 8).takeOff(128);
        plan.collective = 8;
        plan.add(leg("landing", 160).climb(-2.0).touching(), leg("on the ground", 20).thrust(0).touching(), leg("motor off", 150).thrust(0).rpm(0).touching(),
                leg("motor on", 80).thrust(0).rpm(128).touching(), leg("take off", 80).climb(4.0).touching(), leg("hover again", 80),
                leg("dropped", 80).thrust(0).touching(), leg("take off", 80).climb(4.0).touching(), leg("hover again", 80));
        final double[] mass = new double[1];
        plan.legs.get(1).first(flight -> mass[0] = flight.heli.mass());
        fly(helper, plan, flight -> {
            calm(flight, "hover again");
            helper.assertTrue(Math.abs(flight.heli.mass() - mass[0]) < 0.01, "the craft should not lose anything, " + mass[0] + ", now " + flight.heli.mass());
        });
    }

    /**
     * Into a wall, along it, and away from it.
     */
    @GameTest(template = FIELD, batch = "flight_wall", timeoutTicks = 3000)
    public static void flyingIntoAWall(final GameTestHelper helper) {
        final Plan plan = new Plan("into a wall", 9).takeOff(256);
        plan.legs.get(0).first(flight -> wall(flight, Blocks.OBSIDIAN.defaultBlockState()));
        plan.add(leg("into the wall", 80).tilt(15, 0, 0, 0).touching(), leg("along the wall", 80).tilt(10, 10, 0, 0).touching(),
                leg("away from it", 80).tilt(0, 0, 15, 0).touching(), leg("hover again", 120).first(flight -> wall(flight, Blocks.AIR.defaultBlockState())));
        fly(helper, plan, flight -> {
            calm(flight, "hover again");
            helper.assertTrue(flight.flown.get(3).height > 3.0 && flight.flown.get(3).speed < 4.0, "the wall should have stopped it, " + flight);
        });
    }

    private static void wall(final Flight flight, final BlockState state) {
        for (int x = -16; x <= 24; x++) {
            for (int y = 0; y <= 30; y++) {
                flight.heli.level.setBlock(flight.heli.at(x, y, -12), state, 2);
            }
        }
    }

    /**
     * Two of them fly into each other.
     */
    @GameTest(template = FIELD, batch = "flight_two", timeoutTicks = 3000)
    public static void twoFlyIntoEachOther(final GameTestHelper helper) {
        final List<Plan> plans = new ArrayList<>();
        for (final boolean first : new boolean[]{true, false}) {
            final Plan plan = new Plan(first ? "the one in the north" : "the one in the south", first ? 10 : 11).takeOff(256);
            plan.tail = false;
            plan.pad = new BlockPos(12, 0, first ? 4 : 20);
            plans.add(plan.add(leg("into each other", 80).tilt(first ? 0 : 10, 0, first ? 10 : 0, 0).touching(),
                    leg("apart", 80).tilt(first ? 15 : 0, 0, first ? 0 : 15, 0).touching(), leg("hover again", 160)));
        }
        flyTogether(helper, plans, flights -> flights.forEach(flight -> calm(flight, "hover again")));
    }

    /**
     * Blades of eight sails: the disk is 17 blocks wide.
     */
    @GameTest(template = FIELD, batch = "flight_long_blades", timeoutTicks = 3000)
    public static void flightWithLongBlades(final GameTestHelper helper) {
        final Plan plan = new Plan("long blades", 12).takeOff(96);
        plan.blades = 8;
        plan.collective = 5;
        plan.add(leg("north", 100).tilt(10, 0, 0, 0), leg("east", 100).tilt(0, 10, 0, 0), leg("level", 100), leg("128 rpm", 100).rpm(128), leg("north", 100).tilt(10, 0, 0, 0));
        fly(helper, plan, flight -> steady(flight, 1.5, 12.0));
    }

    /**
     * A heavy craft, a deck of iron with 64 sails to carry it, at top speed.
     */
    @GameTest(template = FIELD, batch = "flight_heavy", timeoutTicks = 3000)
    public static void flightOfAHeavyCraft(final GameTestHelper helper) {
        final Plan plan = new Plan("heavy craft", 19).takeOff(256);
        plan.blades = 8;
        plan.deck = true;
        plan.collective = 13;
        plan.add(leg("north", 120).tilt(12, 0, 0, 0), leg("east at once", 120).tilt(0, 12, 0, 0), leg("back west", 120).tilt(0, 0, 0, 12),
                leg("level", 120), leg("128 rpm", 120).rpm(128), leg("south", 120).tilt(0, 0, 12, 0), leg("hover again", 120));
        fly(helper, plan, flight -> {
            steady(flight, 1.5, 12.0);
            calm(flight, "hover again");
        });
    }

    /**
     * The motor fails high up: the craft falls, and the rotors catch it as soon as they turn again.
     */
    @GameTest(template = FIELD, batch = "flight_motor", timeoutTicks = 3000)
    public static void motorFailsInFlight(final GameTestHelper helper) {
        final Plan plan = new Plan("motor failure", 13).takeOff(256).add(
                leg("high up", 80).tilt(8, 0, 0, 0).first(flight -> flight.shift(0.0, 110.0, 0.0)),
                leg("the motor fails", 60).thrust(0).rpm(0).tilt(8, 0, 0, 0),
                leg("the motor runs", 100).rpm(256),
                leg("hover again", 160));
        fly(helper, plan, flight -> {
            calm(flight, "hover again");
            helper.assertTrue(flight.flown.get(4).climb < -5.0, "it should fall without a motor, " + flight);
            helper.assertTrue(flight.last().height > 10.0 && flight.last().climb > -1.0, "the rotors should have caught it, " + flight);
        });
    }

    /**
     * Down like a stone from ten blocks, one straight and one leaning as it flies: nothing comes off, both lie still
     * afterwards, and the one that came down straight takes off again.
     */
    @GameTest(template = FIELD, batch = "flight_crash", timeoutTicks = 3000)
    public static void crashes(final GameTestHelper helper) {
        final List<Plan> plans = new ArrayList<>();
        for (final boolean straight : new boolean[]{true, false}) {
            final Plan plan = new Plan(straight ? "straight down" : "leaning down", straight ? 14 : 15).takeOff(256);
            plan.pad = new BlockPos(12, 0, straight ? 20 : 4);
            plan.add(leg("on the way", 60).tilt(straight ? 0 : 10, 0, 0, 0).touching(),
                    leg("motor off", 100).thrust(0).rpm(0).touching(), leg("lying", 80).thrust(0).touching());
            plans.add(straight ? plan.add(leg("motor on", 80).thrust(0).rpm(256).touching(), leg("take off", 80).climb(3.0).touching(), leg("hover again", 80)) : plan);
        }
        flyTogether(helper, plans, flights -> {
            calm(flights.get(0), "hover again");
            for (final Flight flight : flights) {
                whole(flight);
                final Flown lying = flight.flown.get(5);
                helper.assertTrue(lying.rate < 0.02 && Math.abs(lying.yawRate) < 1.0 && lying.speed < 0.05, "it should lie still, " + lying + ". All: " + flight);
            }
        });
    }

    /**
     * The chunks are unloaded with the craft in the air, and loaded again: it flies on as it did.
     */
    @GameTest(template = FIELD, batch = "flight_unload", timeoutTicks = 3000)
    public static void unloadedInFlight(final GameTestHelper helper) {
        final Plan plan = new Plan("unloaded in flight", 16).takeOff(256).add(
                leg("far away", 60).first(flight -> flight.shift(0.0, 20.0, -600.0)), leg("north", 120).tilt(8, 0, 0, 0),
                // (three times: with the blades at other angles each time, and other blocks of it back first)
                leg("somebody comes back", 101).tilt(8, 0, 0, 0).first(Flight::leave),
                leg("and again", 102).tilt(8, 0, 0, 0).first(Flight::leave),
                leg("and once more", 100).tilt(8, 0, 0, 0).first(Flight::leave),
                leg("hover again", 160));
        fly(helper, plan, flight -> {
            steady(flight, 1.5, 1.0);
            calm(flight, "hover again");
            for (final Flown back : flight.flown.subList(5, 8)) {
                helper.assertTrue(back.most < 12.7, "it should come back as it left, leaning 10.7°, " + back + ". All: " + flight);
            }
        });
    }

    /**
     * The server stops with the craft in the air, on its angle hold, and starts again. Done in two runs of the server on
     * one world: {@code -Daeroswashplate.gametest.phase=save}, then {@code load}. Without a phase it does nothing.
     */
    @GameTest(template = FIELD, batch = "flight_relog", timeoutTicks = 3000)
    public static void relogInFlight(final GameTestHelper helper) {
        final String phase = System.getProperty("aeroswashplate.gametest.phase", "");
        final Path file = helper.getLevel().getServer().getServerDirectory().resolve("relog-flight.txt");
        if (phase.equals("save")) {
            final Plan plan = new Plan("before the server stops", 17).takeOff(256).add(
                    leg("far away", 60).first(flight -> flight.shift(0.0, 40.0, -1600.0)), leg("north", 120).tilt(8, 0, 0, 0));
            plan.stays = true;
            fly(helper, plan, flight -> {
                steady(flight, 1.5, 1.0);
                flight.leaveTo(file);
            });
        } else if (phase.equals("load")) {
            final Plan plan = new Plan("after the server has started", 17).add(leg("north", 100).tilt(8, 0, 0, 0), leg("hover again", 160));
            flyOn(helper, file, plan, flight -> {
                // everything as it was, before anybody touches it
                final Helicopter heli = flight.heli;
                helper.assertTrue(heli.settings().equals("hold 20, collective 5, reversing true"), "the settings should be there again, " + heli.settings());
                for (final RotorMountBlockEntity mount : heli.mounts) {
                    helper.assertTrue(Math.abs(Math.abs(mount.getRotorRpm()) - 256.0) < 5.0, "the rotors should turn on, " + mount.getRotorRpm());
                }
                helper.assertTrue(Math.abs(heli.lean().length() - 10.7) < 1.0, "the craft should lean as before, " + heli.lean().length());
            }, flight -> {
                steady(flight, 1.5, 1.0);
                calm(flight, "hover again");
                helper.assertTrue(flight.flown.get(0).most < 12.7, "it should fly on as it did, " + flight);
            });
        } else {
            helper.succeed();
        }
    }

    /**
     * Waits for the craft that another run of the server has left with {@link Flight#leaveTo}, and flies on with it.
     *
     * @param back  as soon as it is there with all of its parts
     * @param check after the flight
     */
    static void flyOn(final GameTestHelper helper, final Path file, final Plan plan, final Consumer<Flight> back, final Consumer<Flight> check) {
        final String[] saved = read(file).split(" ");
        final BlockPos at = BlockPos.containing(Double.parseDouble(saved[1]), 0.0, Double.parseDouble(saved[3]));
        final Helicopter heli = new Helicopter(helper, PAD, 4, true);
        final Flight flight = new Flight(heli, plan);
        flight.chunks.keep(new ChunkPos(at));
        final int[] clock = new int[2];
        helper.onEachTick(() -> {
            clock[0]++;
            if (clock[1] == 0) {
                if (SubLevelContainer.getContainer(helper.getLevel()).getSubLevel(UUID.fromString(saved[0])) instanceof final ServerSubLevel found && !found.isRemoved()) {
                    heli.craft = found;
                    clock[1] = clock[0];
                } else {
                    // (the test server ticks as fast as it can, the chunks come from the disk in their own time)
                    LockSupport.parkNanos(10_000_000L);
                    helper.assertTrue(clock[0] < 1500, "the craft should be there again");
                }
                return;
            }
            if (clock[0] < clock[1] + 5) {
                return;
            }
            if (clock[0] == clock[1] + 5) {
                heli.findParts();
                flight.join();
                back.accept(flight);
            }
            if (!flight.done()) {
                flight.tick();
            } else {
                flight.land();
                AeroSwashplate.LOGGER.info("[gametest] flight {}", flight);
                check.accept(flight);
                heli.remove();
                helper.succeed();
            }
        });
    }

    private static void write(final Path file, final String text) {
        try {
            Files.writeString(file, text);
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(final Path file) {
        try {
            return Files.readString(file).trim();
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Assembled, flown, landed and taken apart, three times over: every block, link and setting is there each time, and
     * nothing is left over.
     */
    @GameTest(template = FIELD, batch = "flight_assembly", timeoutTicks = 3000)
    public static void assembledFlownAndTakenApart(final GameTestHelper helper) {
        open(helper);
        final Helicopter heli = new Helicopter(helper, PAD, 4, true).build();
        final DupeGameTests.Census census = new DupeGameTests.Census(helper);
        final Map<String, Integer> built = census.take(null);
        final ServerLevel level = helper.getLevel();
        final Flight[] flight = new Flight[1];
        final int[] state = new int[3];
        helper.onEachTick(() -> {
            final int clock = state[1]++;
            switch (state[0]) {
                // on the ground, as blocks
                case 0 -> {
                    if (clock == 5) {
                        heli.assemble();
                    } else if (clock == 10) {
                        heli.find();
                        final Plan plan = new Plan("round " + (state[2] + 1), 18).takeOff(128);
                        plan.collective = 8;
                        plan.add(leg("landing", 200).climb(-2.0).touching(), leg("motor off", 60).thrust(0).rpm(0).touching());
                        flight[0] = new Flight(heli, plan);
                        if (state[2] == 0) {
                            heli.tune(18);
                            flight[0].prepare();
                        } else {
                            helper.assertTrue(heli.settings().equals("hold 20, collective 8, reversing true"), "the settings should stay, " + heli.settings());
                            flight[0].join();
                        }
                        state[0] = 1;
                        state[1] = 0;
                    }
                }
                // in the air
                case 1 -> {
                    if (!flight[0].done()) {
                        flight[0].tick();
                        flight[0].sweep();
                        return;
                    }
                    flight[0].land();
                    AeroSwashplate.LOGGER.info("[gametest] flight {}", flight[0]);
                    steady(flight[0], 1.5, 1.0);
                    same(helper, "flying", built, census.take(null));
                    heli.assembler.assembleOrDisassemble();
                    state[0] = 2;
                    state[1] = 0;
                }
                // back to blocks
                default -> {
                    if (!heli.craft.isRemoved()) {
                        helper.assertTrue(clock < 200, "the craft should come apart");
                        return;
                    }
                    if (clock < 20) {
                        return;
                    }
                    same(helper, "taking it apart", built, census.take(null));
                    helper.assertTrue(census.loose == 0, "nothing should lie about, " + census.loose);
                    if (++state[2] == 3) {
                        helper.succeed();
                        state[0] = 0;
                        state[1] = 1000;
                        return;
                    }
                    // where it stands now
                    heli.ground = null;
                    for (final BlockPos pos : BlockPos.betweenClosed(helper.absolutePos(new BlockPos(0, 0, 0)), helper.absolutePos(new BlockPos(24, 12, 24)))) {
                        if (level.getBlockEntity(pos) instanceof final CreativeMotorBlockEntity motor && motor.getGeneratedSpeed() == 0.0f) {
                            heli.ground = pos.below(heli.headHeights()[0] - 1).immutable();
                        }
                    }
                    helper.assertTrue(heli.ground != null, "the motor should stand in the field");
                    state[0] = 0;
                    state[1] = 0;
                }
            }
        });
    }

    private static void same(final GameTestHelper helper, final String what, final Map<String, Integer> before, final Map<String, Integer> after) {
        if (before.equals(after)) {
            return;
        }
        final List<String> items = new ArrayList<>();
        for (final ItemEntity item : Dropped.items(helper.getLevel())) {
            items.add(item.getItem() + " at " + item.position() + " for " + item.getAge() + " ticks");
        }
        AeroSwashplate.LOGGER.info("[gametest] flight, {}: before {}, after {}, these items lie about: {}", what, before, after, items);
        helper.fail(what + " should change nothing, " + items.size() + " items lie about: " + items);
    }
}
