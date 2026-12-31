package io.github.iksanbro.aeroswashplate.compat.computercraft;

import dan200.computercraft.api.lua.ILuaContext;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.PeripheralCapability;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.InputRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RepeaterRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import org.jetbrains.annotations.Nullable;

/**
 * The peripherals of this mod. What is only read from a number of the block is read at once, on the thread of the computer.
 */
public final class Peripherals {
    private Peripherals() {
    }

    public static void register(final RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(PeripheralCapability.get(), AeroRegistry.SWASHPLATE_BE.get(), (ring, side) -> new TiltRing(ring));
        event.registerBlockEntity(PeripheralCapability.get(), AeroRegistry.UPPER_RING_BE.get(), (ring, side) -> new ThrustRing(ring));
        event.registerBlockEntity(PeripheralCapability.get(), AeroRegistry.REPEATER_RING_BE.get(), (ring, side) -> new RepeaterRing(ring));
        event.registerBlockEntity(PeripheralCapability.get(), AeroRegistry.COMPACT_ANALOG_BEARING_BE.get(), (bearing, side) -> new AnalogBearing(bearing));
        event.registerBlockEntity(PeripheralCapability.get(), AeroRegistry.ROTOR_MOUNT_BE.get(), (mount, side) -> new RotorMount(mount));
    }

    /**
     * Its faces tilt the thrust towards them: {@code setInput("north", 40)}.
     */
    public static final class TiltRing extends InputPeripheral<SwashplateBlockEntity> {
        TiltRing(final SwashplateBlockEntity ring) {
            super("aeroswashplate_tilt_ring", ring);
        }

        /**
         * @return how far the ring tilts, as cyclic pitch [deg]
         */
        @LuaFunction
        public double getPitch() {
            return this.block.getState().cyclicDeg().length();
        }

        /**
         * @return whether the inputs set the angle of the craft (autopilot)
         */
        @LuaFunction
        public boolean isHoldingAngle() {
            return this.block.isHoldingAngle();
        }
    }

    public static final class ThrustRing extends InputPeripheral<UpperRingBlockEntity> {
        ThrustRing(final UpperRingBlockEntity ring) {
            super("aeroswashplate_thrust_ring", ring);
        }

        @LuaFunction
        public void setThrust(final IComputerAccess computer, final ILuaContext context, final double percent) throws LuaException {
            this.give(computer, context, "input0", InputRingBlockEntity.PLUS, percent);
        }

        @LuaFunction(mainThread = true)
        public double getThrust() {
            return this.balance(InputRingBlockEntity.PLUS);
        }

        /**
         * @return the pitch it gives all blades [deg]
         */
        @LuaFunction
        public double getPitch() {
            return this.block.getCollectiveDegrees();
        }

        @LuaFunction
        public double getWantedPitch() {
            return this.block.getTargetDegrees();
        }
    }

    public static final class RepeaterRing extends InputPeripheral<RepeaterRingBlockEntity> {
        RepeaterRing(final RepeaterRingBlockEntity ring) {
            super("aeroswashplate_repeater_ring", ring);
        }

        @LuaFunction
        public void setTurn(final IComputerAccess computer, final ILuaContext context, final double percent) throws LuaException {
            this.give(computer, context, "input0", InputRingBlockEntity.PLUS, percent);
        }

        @LuaFunction(mainThread = true)
        public double getTurn() {
            return this.balance(InputRingBlockEntity.PLUS);
        }

        /**
         * @return how much more pitch the upper rotor has than the lower one [deg]
         */
        @LuaFunction
        public double getPitchDifference() {
            return this.block.getDifferentialDegrees();
        }

        /**
         * @return which way a positive turn turns the craft, "left" or "right" as seen from above, nil while the rotors stand
         */
        @LuaFunction(mainThread = true)
        public @Nullable String getPlusTurn() {
            final int turn = this.block.getPlusTurn();
            return turn > 0 ? "left" : turn < 0 ? "right" : null;
        }
    }

    public static final class AnalogBearing extends InputPeripheral<AnalogBearingBlockEntity> {
        AnalogBearing(final AnalogBearingBlockEntity bearing) {
            super("aeroswashplate_analog_bearing", bearing);
        }

        @LuaFunction
        public void setTurn(final IComputerAccess computer, final ILuaContext context, final double percent) throws LuaException {
            this.give(computer, context, "input0", 0, percent);
        }

        @LuaFunction(mainThread = true)
        public double getTurn() {
            return this.balance(0);
        }

        /**
         * @return where it stands [deg]
         */
        @LuaFunction
        public double getAngle() {
            return this.block.getAngle();
        }

        @LuaFunction(mainThread = true)
        public double getWantedAngle() {
            return this.block.wantedAngle();
        }
    }

    public static final class RotorMount extends MechanismPeripheral<RotorMountBlockEntity> {
        RotorMount(final RotorMountBlockEntity mount) {
            super("aeroswashplate_rotor_mount", mount);
        }

        /**
         * @return speed of the rotor [RPM], negative the other way round
         */
        @LuaFunction
        public double getSpeed() {
            return this.block.getRotorRpm();
        }

        /**
         * @return thrust of the rotor [pN]
         */
        @LuaFunction
        public double getThrust() {
            return this.block.getRotorThrust();
        }

        /**
         * @return torque of the air on the rotor [pN m]
         */
        @LuaFunction
        public double getTorque() {
            return this.block.getAxialTorque();
        }

        /**
         * @return density of the air, percent of that at sea level
         */
        @LuaFunction
        public double getAirDensity() {
            return 100.0 * this.block.getAirDensity();
        }

        @LuaFunction
        public int getSails() {
            return this.block.getWorkingSails();
        }
    }
}
