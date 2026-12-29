package io.github.iksanbro.aeroswashplate.foundation;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MastTurnTest {
    private static final Vector3d UP = new Vector3d(0, 1, 0);
    private static final Vector3d[] SIDES = {new Vector3d(1, 0, 0), new Vector3d(0, 0, -1), new Vector3d(-1, 0, 0), new Vector3d(0, 0, 1)};

    /**
     * A quarter turn to the left, seen from above, brings each side to the next one.
     */
    @Test
    void theBlocksTurnAboutTheVertical() {
        for (int from = 0; from < 4; from++) {
            for (int turns = 0; turns < 4; turns++) {
                final Vector3d to = SIDES[(from + turns) % 4];
                final Quaterniond turn = MastTurn.between(SIDES[from], to);
                same(to, turn.transform(new Vector3d(SIDES[from])));
                same(UP, turn.transform(new Vector3d(UP)));
                same(SIDES[(from + 1 + turns) % 4], turn.transform(new Vector3d(SIDES[(from + 1) % 4])));
            }
        }
    }

    @Test
    void anUprightMastIsNotTurned() {
        same(SIDES[0], MastTurn.between(UP, UP).transform(new Vector3d(SIDES[0])));
        final Vector3d down = new Vector3d(UP).negate();
        same(SIDES[0], MastTurn.between(down, down).transform(new Vector3d(SIDES[0])));
        same(UP, MastTurn.between(down, UP).transform(down));
    }

    /**
     * The craft leans any way and its blocks were turned, the angle of the rotor on its mast is the same.
     */
    @Test
    void theAngleIsThatOfTheRotorOnItsMast() {
        final Quaterniond craft = new Quaterniond().rotateXYZ(0.3, 1.1, -0.4);
        for (final Vector3d hub : SIDES) {
            for (final Vector3d mount : SIDES) {
                final Quaterniond turn = MastTurn.between(hub, mount);
                for (double angle = -Math.PI + 0.1; angle < Math.PI; angle += 0.3) {
                    final Quaterniond rotor = new Quaterniond(craft).rotateAxis(angle, mount).mul(turn);
                    final Quaterniond relative = new Quaterniond(craft).conjugate().mul(rotor);
                    final double measured = MastTurn.angle(relative, turn, mount);
                    assertEquals(0.0, Math.IEEEremainder(measured - angle, 2.0 * Math.PI), 1.0e-9);
                    // the mast of the rotor stays on that of the craft
                    same(craft.transform(new Vector3d(mount)), rotor.transform(new Vector3d(hub)));
                }
            }
        }
    }

    private static void same(final Vector3d expected, final Vector3d actual) {
        assertEquals(0.0, expected.distance(actual), 1.0e-9, expected + " but was " + actual);
    }
}
