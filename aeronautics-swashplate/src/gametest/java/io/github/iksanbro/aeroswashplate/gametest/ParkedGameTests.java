package io.github.iksanbro.aeroswashplate.gametest;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.mount.BladeHinge;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A craft that stands on the ground with its rotors stopped comes to rest for the physics engine like any other one: its bodies
 * sleep, and cost nothing. Whatever happens to it then has to wake it.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ParkedGameTests {
    private static final String FIELD = "field";

    private ParkedGameTests() {
    }

    /**
     * What is asleep does not move at all; a body that is awake on the ground always moves a little.
     */
    private static boolean sleep(final List<ServerSubLevel> bodies) {
        for (final ServerSubLevel body : bodies) {
            final RigidBodyHandle handle = RigidBodyHandle.of(body);
            if (handle == null || handle.getLinearVelocity(new Vector3d()).lengthSquared() > 0.0
                    || handle.getAngularVelocity(new Vector3d()).lengthSquared() > 0.0) {
                return false;
            }
        }
        return true;
    }

    /**
     * Counts the ticks the bodies have been asleep.
     */
    private static final class Nap {
        int ticks;

        void watch(final GameTestHelper helper, final List<ServerSubLevel> bodies) {
            this.ticks = sleep(bodies) ? this.ticks + 1 : 0;
            helper.assertTrue(this.ticks >= 20, "it should come to rest, the fastest of its bodies goes "
                    + bodies.stream().mapToDouble(body -> RigidBodyHandle.of(body).getLinearVelocity(new Vector3d()).length()).max().orElse(0.0));
        }
    }

    /**
     * @return pitch of every blade as it stands on its rotor, about the side it is on [deg]
     */
    private static List<Double> pitches(final Helicopter heli) {
        final List<Double> pitches = new ArrayList<>();
        final SubLevelContainer container = SubLevelContainer.getContainer(heli.level);
        for (final RotorMountBlockEntity mount : heli.mounts) {
            final ServerSubLevel rotor = (ServerSubLevel) container.getSubLevel(mount.getSubLevelID());
            for (final BladeHinge hinge : mount.getHub().getHinges()) {
                final Quaterniond turn = new Quaterniond(rotor.logicalPose().orientation()).conjugate()
                        .mul(container.getSubLevel(hinge.blade()).logicalPose().orientation());
                final Direction side = hinge.side();
                final double along = turn.x * side.getStepX() + turn.y * side.getStepY() + turn.z * side.getStepZ();
                pitches.add(Math.toDegrees(2.0 * Math.atan2(along, turn.w)));
            }
        }
        return pitches;
    }

    private static double furthest(final List<Double> some, final List<Double> others) {
        double furthest = 0.0;
        for (int i = 0; i < some.size(); i++) {
            furthest = Math.max(furthest, Math.abs(some.get(i) - others.get(i)));
        }
        return furthest;
    }

    private static List<Double> wanted(final Helicopter heli) {
        return heli.mounts.stream().flatMap(mount -> mount.getHub().getHinges().stream()).map(hinge -> Math.toDegrees(hinge.angle())).toList();
    }

    @GameTest(template = FIELD, timeoutTicks = 2000)
    public static void parkedCraftSleepsUntilSomethingHappens(final GameTestHelper helper) {
        final Helicopter heli = new Helicopter(helper, new BlockPos(12, 2, 12), 4, false).build();
        final Nap[] nap = {new Nap()};
        final Vector3d[] place = new Vector3d[1];
        final List<List<Double>> before = new ArrayList<>();
        helper.startSequence()
                .thenExecuteAfter(3, heli::assemble)
                .thenExecuteAfter(6, () -> {
                    heli.find().tune(50);
                    heli.motor(64);
                })
                .thenExecuteAfter(60, () -> {
                    helper.assertTrue(!sleep(heli.bodies()), "a craft with turning rotors is awake");
                    heli.motor(0);
                })
                .thenWaitUntil(() -> nap[0].watch(helper, heli.parts()))
                // the tilt ring needs no shaft: the blades of the sleeping craft go along with it
                .thenExecute(() -> {
                    place[0] = heli.position();
                    before.add(pitches(heli));
                    heli.control(0, 12, 0, 0, 0, 0);
                })
                .thenExecuteAfter(30, () -> {
                    final List<Double> now = pitches(heli);
                    final double moved = furthest(now, before.getFirst());
                    final double off = furthest(now, wanted(heli));
                    AeroSwashplate.LOGGER.info(String.format(Locale.ROOT, "[gametest] parked: the ring tilts, blades pitch by up to %.2f, %.3f off, the craft moved by %.4f",
                            moved, off, heli.position().distance(place[0])));
                    helper.assertTrue(moved > 2.5, "the blades should pitch with the ring while the craft stands, " + moved);
                    helper.assertTrue(off < 0.05, "and stand where their links hold them, " + off);
                    helper.assertTrue(heli.position().distance(place[0]) < 0.02, "the craft should stay where it stands");
                    nap[0] = new Nap();
                })
                .thenWaitUntil(() -> nap[0].watch(helper, heli.parts()))
                .thenExecute(() -> {
                    heli.control(0, 0, 0, 0, 0, 0);
                    heli.motor(64);
                })
                .thenExecuteAfter(60, () -> {
                    for (final RotorMountBlockEntity mount : heli.mounts) {
                        helper.assertTrue(Math.abs(mount.getRotorRpm()) > 60.0, "the motor should turn the rotors again, " + mount.getRotorRpm());
                    }
                    heli.motor(0);
                    nap[0] = new Nap();
                })
                .thenWaitUntil(() -> nap[0].watch(helper, heli.parts()))
                .thenExecute(() -> {
                    place[0] = heli.position();
                    RigidBodyHandle.of(heli.craft).addLinearAndAngularVelocity(new Vector3d(0.0, 6.0, 0.0), new Vector3d());
                })
                .thenExecuteAfter(8, () -> {
                    helper.assertTrue(heli.position().y - place[0].y > 0.5, "a push should lift it, not only by " + (heli.position().y - place[0].y));
                    final double off = furthest(pitches(heli), wanted(heli));
                    helper.assertTrue(off < 0.5, "with its blades, " + off);
                })
                .thenWaitUntil(() -> nap[0].watch(helper, heli.parts()))
                .thenExecute(() -> {
                    helper.assertTrue(heli.links() == 8, "the craft should be whole");
                    heli.remove();
                })
                .thenSucceed();
    }

    /**
     * An analog bearing that has nothing to turn leaves its craft and what is on it alone.
     */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void parkedAnalogBearingSleepsUntilASignal(final GameTestHelper helper) {
        final AnalogBearingGameTests.Craft[] craft = new AnalogBearingGameTests.Craft[1];
        final Nap[] nap = {new Nap()};
        helper.startSequence()
                .thenExecuteAfter(2, () -> {
                    craft[0] = new AnalogBearingGameTests.Craft(helper, new BlockPos(4, 4, 4), Direction.UP, Direction.NORTH, 1);
                    FreeFall.release(craft[0].body);
                })
                .thenExecuteAfter(20, () -> craft[0].signals(15, 0))
                .thenWaitUntil(() -> helper.assertTrue(craft[0].bearing.isAssembled() && craft[0].load() != null, "it should assemble"))
                .thenWaitUntil(() -> nap[0].watch(helper, List.of(craft[0].body, craft[0].load())))
                .thenExecute(() -> {
                    helper.assertTrue(Math.abs(craft[0].bearing.standingAngle() - 90.0) < 0.5, "it should stand at 90 degrees, not " + craft[0].bearing.standingAngle());
                    craft[0].signals(5, 0);
                    nap[0] = new Nap();
                })
                .thenExecuteAfter(40, () -> helper.assertTrue(Math.abs(craft[0].bearing.standingAngle() - 30.0) < 0.5,
                        "a signal should turn what sleeps on it, to 30 degrees, not " + craft[0].bearing.standingAngle()))
                .thenWaitUntil(() -> nap[0].watch(helper, List.of(craft[0].body, craft[0].load())))
                .thenExecute(() -> craft[0].end())
                .thenSucceed();
    }
}
