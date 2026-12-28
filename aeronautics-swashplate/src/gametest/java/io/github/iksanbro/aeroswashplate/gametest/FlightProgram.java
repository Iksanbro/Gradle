package io.github.iksanbro.aeroswashplate.gametest;

import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import org.joml.Vector3d;

import java.util.Locale;
import java.util.function.Consumer;

import static io.github.iksanbro.aeroswashplate.gametest.FlightGameTests.leg;

/**
 * Orders for a coaxial helicopter on a raft with everything of the mod Create: Flight Control on it. Only touched if that mod is there.
 */
final class FlightProgram extends FlightOrders {
    final AutopilotFlights.Trip trip;
    private boolean pushed;

    FlightProgram(final String name, final int id, final int rpm) {
        super(name);
        this.trip = new AutopilotFlights.Trip(name, id);
        // (what is set on the rings does not matter)
        this.trip.plan.unset = true;
        this.trip.start(rpm);
    }

    /**
     * @param cargo puts more on the craft, before it is assembled
     */
    FlightProgram with(final Consumer<Helicopter> cargo) {
        this.trip.plan.cargo = this.trip.plan.cargo.andThen(cargo);
        return this;
    }

    /**
     * Something else than the air and the rotors pushes the craft all the time, or its blocks change: nobody can tell what turns it then.
     */
    FlightProgram pushed() {
        this.pushed = true;
        return this;
    }

    /**
     * A signal of a pilot on the thrust ring, on the last stretch.
     */
    FlightProgram pilot(final int thrust) {
        this.trip.plan.legs.getLast().thrust(thrust);
        return this;
    }

    Helicopter heli() {
        return this.trip.flight.heli;
    }

    @Override
    FlightControlRig rig() {
        return this.trip.rig;
    }

    @Override
    BlockPos ground() {
        return this.heli().ground;
    }

    @Override
    Vector3d at() {
        return this.heli().position();
    }

    @Override
    double heading() {
        return AutopilotFlights.heading(AutopilotFlights.nose(this.heli()));
    }

    @Override
    Vector3d rate() {
        return this.heli().rate();
    }

    @Override
    double lean() {
        return this.heli().lean().length();
    }

    @Override
    double since() {
        return this.trip.flight.inLeg / 20.0;
    }

    @Override
    void blow(final double x, final double y, final double z) {
        this.trip.flight.blow(x, y, z);
    }

    @Override
    protected void add(final String name, final int ticks, final Runnable first, final Runnable every) {
        final FlightGameTests.Leg leg = leg(name, ticks).thrust(0).first(flight -> first.run()).every(l -> every.run());
        this.trip.plan.add(this.pushed ? leg.touching() : leg);
    }

    @Override
    protected void also(final Runnable more) {
        this.trip.every(more);
    }

    @Override
    void fly(final GameTestHelper helper) {
        this.trip.fly(helper, () -> this.check(helper));
    }
}
