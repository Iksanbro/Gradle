package io.github.iksanbro.aeroswashplate.gametest;

import ace.flight.navigation.NavigationProfileDraft;
import ace.flight.redstone.RedstoneControllable;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;

/**
 * A craft with blocks of the mod Create: Flight Control on it that is told one thing after another. Everything is looked at, and then told at
 * once. Only touched if that mod is there.
 */
abstract class FlightOrders {
    /**
     * One thing the craft is told to do, what is expected of it, and what it did.
     */
    private static final class Deed {
        private static final class Point {
            final String what;
            final DoubleSupplier now;
            final double should;
            final double within;
            /** never more than that on the whole stretch, instead of about that much at its end */
            final boolean never;
            double seen = Double.NaN;

            Point(final String what, final DoubleSupplier now, final double should, final double within, final boolean never) {
                this.what = what;
                this.now = now;
                this.should = should;
                this.within = within;
                this.never = never;
            }

            void tick() {
                final double now = this.now.getAsDouble();
                this.seen = this.never && !Double.isNaN(this.seen) ? Math.max(this.seen, now) : now;
            }

            boolean isWrong() {
                return !(this.never ? this.seen <= this.should : Math.abs(this.seen - this.should) <= this.within);
            }

            @Override
            public String toString() {
                return String.format(Locale.ROOT, this.never ? "%s%s at most %.3f of %.3f" : "%s%s %.3f for %.3f", this.isWrong() ? "WRONG: " : "", this.what, this.seen, this.should);
            }
        }

        final String name;
        private final List<Point> points = new ArrayList<>();

        Deed(final String name) {
            this.name = name;
        }

        void tick() {
            this.points.forEach(Point::tick);
        }

        boolean isWrong() {
            return this.points.stream().anyMatch(Point::isWrong);
        }

        @Override
        public String toString() {
            return this.name + ": " + String.join(", ", this.points.stream().map(Point::toString).toList());
        }
    }

    final String name;
    private final List<Deed> deeds = new ArrayList<>();
    private final Vector3d was = new Vector3d(Double.NaN);
    private final Vector3d speed = new Vector3d();

    FlightOrders(final String name) {
        this.name = name;
    }

    /**
     * Its blocks, once it is assembled.
     */
    abstract FlightControlRig rig();

    /**
     * The middle of the ground it stood on.
     */
    abstract BlockPos ground();

    /**
     * Its center of mass [m].
     */
    abstract Vector3d at();

    /**
     * Where its nose points, from north to the east [deg].
     */
    abstract double heading();

    /**
     * How fast it turns, in its own frame [rad/s].
     */
    abstract Vector3d rate();

    /**
     * How far its mast is from upright [deg].
     */
    abstract double lean();

    /**
     * How long the stretch it is on has been going on [s].
     */
    abstract double since();

    /**
     * Something hits it: it turns all of a sudden, in its own frame [rad/s].
     */
    abstract void blow(double x, double y, double z);

    /**
     * One more stretch of the flight.
     *
     * @param first done as it begins
     * @param every done in every tick of it
     */
    protected abstract void add(String name, int ticks, Runnable first, Runnable every);

    /**
     * @param more is done as well in every tick of the last stretch
     */
    protected abstract void also(Runnable more);

    abstract void fly(GameTestHelper helper);

    /**
     * @param order what it is told as the stretch begins
     */
    FlightOrders then(final String name, final int ticks, final Consumer<FlightControlRig> order) {
        final Deed deed = new Deed(name);
        this.deeds.add(deed);
        this.add(name, ticks, () -> order.accept(this.rig()), () -> {
            this.look();
            deed.tick();
        });
        return this;
    }

    /**
     * @param order what it is told in every tick of the last stretch
     */
    FlightOrders always(final Consumer<FlightControlRig> order) {
        this.also(() -> order.accept(this.rig()));
        return this;
    }

    /**
     * At the end of the stretch it is about that.
     */
    FlightOrders is(final String what, final DoubleSupplier now, final double should, final double within) {
        this.deeds.getLast().points.add(new Deed.Point(what, now, should, within, false));
        return this;
    }

    /**
     * It is never more than that.
     */
    FlightOrders never(final String what, final DoubleSupplier now, final double most) {
        this.deeds.getLast().points.add(new Deed.Point(what, now, most, 0.0, true));
        return this;
    }

    /**
     * Height over the ground [m].
     */
    FlightOrders height(final double height, final double within) {
        return this.is("height", this::high, height, within);
    }

    /**
     * How fast it flies at the end, over the ground, seen from its nose [m/s].
     */
    FlightOrders flies(final double forwards, final double up, final double right) {
        return this.is("forwards", () -> this.goes().z, forwards, 0.3).is("up", () -> this.goes().y, up, 0.3).is("right", () -> this.goes().x, right, 0.3);
    }

    /**
     * Where its nose points, from north to the east [deg], and that it does not turn any more.
     */
    FlightOrders points(final double heading) {
        return this.is("beside its heading", () -> AutopilotFlights.between(this.heading(), heading), 0.0, 3.0).turns(0.0);
    }

    /**
     * It turns to another heading the shorter way round, and stops there without turning past it.
     *
     * @param from  where its nose points before, from north to the east [deg]
     * @param soon  after so long it has that heading, to two degrees [s]
     * @param round how fast it may turn at most [rad/s]
     */
    FlightOrders turnsTo(final double from, final double to, final double soon, final double round) {
        final double way = Math.signum(Math.IEEEremainder(to - from, 360.0));
        return this.never("past it", () -> way * Math.IEEEremainder(this.heading() - to, 360.0), 3.0)
                .never("on the way", () -> AutopilotFlights.between(this.heading(), to) > 2.0 ? this.since() : 0.0, soon)
                .never("turns", () -> Math.abs(this.rate().y), round).points(to);
    }

    /**
     * How fast it turns about its mast [rad/s], positive to the left.
     */
    FlightOrders turns(final double rate) {
        return this.is("turns", () -> this.rate().y, rate, 0.02);
    }

    /**
     * How far it leans at the end [deg].
     */
    FlightOrders leans(final double most) {
        return this.is("leans", this::lean, 0.0, most);
    }

    /**
     * How far it is at the end from a place over the one where it stood [m].
     */
    FlightOrders stays(final double x, final double height, final double z, final double within) {
        return this.is("off its place", () -> this.off(x, height, z), 0.0, within);
    }

    double off(final double x, final double height, final double z) {
        return AutopilotFlights.above(this.ground(), x, height, z).distance(this.at());
    }

    /**
     * Has the navigation terminal fly a route.
     *
     * @param paths from above the place where it stood
     */
    void route(final NavigationProfileDraft.EndBehavior end, final NavigationProfileDraft.PathDraft... paths) {
        this.route(new NavigationProfileDraft("test", List.of(paths), end));
    }

    /**
     * And hovers there like that.
     */
    void route(final NavigationProfileDraft.HoverAttitudeDraft hovers, final NavigationProfileDraft.PathDraft... paths) {
        this.route(new NavigationProfileDraft("test", List.of(paths), NavigationProfileDraft.EndBehavior.HOVER, hovers));
    }

    void route(final NavigationProfileDraft route) {
        final List<NavigationProfileDraft.PathDraft> paths = List.of(AutopilotFlights.moved(route.paths().toArray(NavigationProfileDraft.PathDraft[]::new), this.ground(),
                new AutopilotFlights.Way(this.name)));
        this.rig().fly(new NavigationProfileDraft(route.profileName(), paths, route.endBehavior(), route.hoverAttitude(), route.afnChannels(), route.terminalSlowdown()));
    }

    double high() {
        return this.at().y - this.ground().getY();
    }

    /**
     * How far it got in this tick. (The speed the engine tells between two ticks has half a tick of falling in it.)
     */
    private void look() {
        final Vector3d is = this.at();
        if (this.was.isFinite()) {
            this.speed.set(is).sub(this.was).mul(20.0);
        }
        this.was.set(is);
    }

    /**
     * @return its speed to the right, up and forwards, level [m/s]
     */
    Vector3d goes() {
        final double heading = Math.toRadians(this.heading());
        return new Vector3d(this.speed.x * Math.cos(heading) + this.speed.z * Math.sin(heading), this.speed.y,
                this.speed.x * Math.sin(heading) - this.speed.z * Math.cos(heading));
    }

    /**
     * Tells what it did, and fails if some of it was wrong.
     */
    protected void check(final GameTestHelper helper) {
        this.deeds.forEach(deed -> AeroSwashplate.LOGGER.info("[gametest] function {}: {}", this.name, deed));
        final List<String> wrong = this.deeds.stream().filter(Deed::isWrong).map(Deed::toString).toList();
        helper.assertTrue(wrong.isEmpty(), wrong.size() + " of " + this.deeds.size() + " went wrong: " + String.join("; ", wrong));
    }

    /**
     * A redstone signal on a function of a block, like a linked redstone proxy gives it.
     *
     * @param strength 0: it goes off
     */
    static void signal(final RedstoneControllable block, final String action, final int strength) {
        block.applyRedstoneSignal(action, strength > 0, strength > 0, strength);
    }

    /**
     * A button.
     */
    static void press(final RedstoneControllable block, final String action) {
        signal(block, action, 15);
        signal(block, action, 0);
    }
}
