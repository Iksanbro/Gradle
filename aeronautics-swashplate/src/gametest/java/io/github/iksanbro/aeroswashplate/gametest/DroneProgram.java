package io.github.iksanbro.aeroswashplate.gametest;

import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Orders for a craft with several rotors on motors of their own, with the blocks of the mod Create: Flight Control in its cabin. Only touched
 * if that mod is there.
 */
final class DroneProgram extends FlightOrders {
    private static final class Stretch {
        final String name;
        final int ticks;
        final Runnable first;
        final List<Runnable> every = new ArrayList<>();

        Stretch(final String name, final int ticks, final Runnable first, final Runnable every) {
            this.name = name;
            this.ticks = ticks;
            this.first = first;
            this.every.add(every);
        }
    }

    private final Function<GameTestHelper, Drone> build;
    private final int rpm;
    private final List<Stretch> stretches = new ArrayList<>();
    private Drone drone;
    private FlightControlRig rig;
    private int now = -1;
    private int clock;

    DroneProgram(final String name, final int rpm, final Function<GameTestHelper, Drone> build) {
        super(name);
        this.rpm = rpm;
        this.build = build;
    }

    @Override
    FlightControlRig rig() {
        return this.rig;
    }

    @Override
    BlockPos ground() {
        return this.drone.ground;
    }

    @Override
    Vector3d at() {
        return new Vector3d(this.drone.craft.logicalPose().position());
    }

    @Override
    double heading() {
        return this.drone.heading();
    }

    @Override
    Vector3d rate() {
        return this.drone.rate();
    }

    @Override
    double lean() {
        return this.drone.lean();
    }

    @Override
    double since() {
        return this.clock / 20.0;
    }

    @Override
    void blow(final double x, final double y, final double z) {
        this.drone.blow(x, y, z);
    }

    @Override
    protected void add(final String name, final int ticks, final Runnable first, final Runnable every) {
        this.stretches.add(new Stretch(name, ticks, first, every));
    }

    @Override
    protected void also(final Runnable more) {
        this.stretches.getLast().every.add(more);
    }

    @Override
    void fly(final GameTestHelper helper) {
        FlightGameTests.open(helper);
        this.drone = this.build.apply(helper);
        FlightControlRig.loadDrone(this.drone);
        final KeptChunks chunks = new KeptChunks(helper.getLevel());
        helper.onEachTick(() -> {
            if (this.now < 0 || this.now >= this.stretches.size()) {
                return;
            }
            final Stretch stretch = this.stretches.get(this.now);
            helper.assertTrue(!this.drone.craft.isRemoved(), "the craft is gone, " + stretch.name);
            chunks.follow(this.drone.craft.logicalPose().position());
            if (this.clock == 0) {
                stretch.first.run();
            }
            stretch.every.forEach(Runnable::run);
            if (++this.clock >= stretch.ticks) {
                this.clock = 0;
                if (++this.now >= this.stretches.size()) {
                    chunks.release();
                    AeroSwashplate.LOGGER.info("[gametest] function {} is over", this.name);
                    this.check(helper);
                    this.drone.remove();
                    helper.succeed();
                }
            }
        });
        helper.startSequence().thenExecuteAfter(3, this.drone::assemble).thenExecuteAfter(6, () -> {
            this.drone.find();
            this.rig = new FlightControlRig(helper, this.drone.ground.getY(), this.drone.craft);
            for (final Drone.Head head : this.drone.heads) {
                this.rig.link(this.drone.on(head.mount()));
                this.drone.motor(head, this.rpm);
            }
            this.rig.pointForward(this.rig.speed, this.rig.turning);
            this.rig.start(this.rig.attitude, this.rig.altitude, this.rig.speed, this.rig.turning, this.rig.terminal);
            this.rig.hold(Double.NaN);
            this.rig.level(false, false);
        }).thenExecuteAfter(40 + this.rpm / 4, () -> this.now = 0);
    }
}
