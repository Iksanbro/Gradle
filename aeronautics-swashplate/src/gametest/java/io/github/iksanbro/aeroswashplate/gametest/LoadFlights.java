package io.github.iksanbro.aeroswashplate.gametest;

import net.minecraft.gametest.framework.GameTestHelper;

/**
 * What {@link LoadGameTests} does with flight computers. Only touched if the mod Create: Flight Control is there.
 */
final class LoadFlights {
    private LoadFlights() {
    }

    static void computed(final GameTestHelper helper, final int number) {
        LoadGameTests.measured(helper, number, "crafts with a flight computer", FlightControlRig::load, heli -> {
            heli.control(0, 0, 0, 0, 0, 0);
            final FlightControlRig rig = new FlightControlRig(heli);
            rig.link(heli.mounts.getLast().getBlockPos());
            rig.start();
            rig.hold(20.0);
            rig.level(true, true);
            return clock -> {
                if (clock % 40 == 1) {
                    rig.hold(clock / 40 % 2 == 0 ? 24.0 : 16.0);
                }
            };
        });
    }
}
