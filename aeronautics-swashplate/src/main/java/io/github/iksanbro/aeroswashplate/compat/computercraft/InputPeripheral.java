package io.github.iksanbro.aeroswashplate.compat.computercraft;

import dan200.computercraft.api.lua.ILuaContext;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IComputerAccess;
import io.github.iksanbro.aeroswashplate.foundation.PercentInputs;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * A block with inputs ({@link PercentInputs}) as a peripheral. A computer gives any percentage of a full signal, -100 to 100,
 * and that stays until it gives another one, takes it back or is shut down.
 */
abstract class InputPeripheral<T extends BlockEntity & PercentInputs> extends MechanismPeripheral<T> {
    /**
     * The id of CC: Tweaked
     */
    static final String MOD_ID = "computercraft";

    InputPeripheral(final String type, final T block) {
        super(type, block);
    }

    private static String source(final IComputerAccess computer) {
        return MOD_ID + ":" + computer.getID() + "/" + computer.getAttachmentName();
    }

    /**
     * Sets an input. The computer does not wait for it: several blocks can be set in the same tick.
     *
     * @param name what this value replaces when it is set again
     */
    final void give(final IComputerAccess computer, final ILuaContext context, final String name, final int input,
                    final double percent) throws LuaException {
        if (Double.isNaN(percent)) {
            throw new LuaException("a number from -100 to 100 expected");
        }
        final String source = source(computer) + "/" + name;
        final double level = Math.max(-1.0, Math.min(1.0, percent / 100.0));
        context.issueMainThreadTask(() -> {
            if (!this.block.isRemoved()) {
                this.block.give(source, input, level);
            }
            return null;
        });
    }

    final double balance(final int input) {
        return 100.0 * (this.block.levelOf(input) - this.block.levelOf(this.block.opposite(input)));
    }

    /**
     * @param side north, south, west, east, up or down
     * @return the input on that face
     */
    private int input(final String side) throws LuaException {
        final Direction direction = Direction.byName(side.toLowerCase(Locale.ROOT));
        final int input = direction != null ? this.block.inputOn(direction) : -1;
        if (input < 0) {
            throw new LuaException("no input on side '" + side + "'");
        }
        return input;
    }

    /**
     * @return how strong the input on every face that has one is, in percent, whoever gives it
     */
    @LuaFunction(mainThread = true)
    public final Map<String, Double> getInputs() {
        final Map<String, Double> inputs = new LinkedHashMap<>();
        for (final Direction side : Direction.values()) {
            final int input = this.block.inputOn(side);
            if (input >= 0) {
                inputs.put(side.getName(), 100.0 * this.block.levelOf(input));
            }
        }
        return inputs;
    }

    @LuaFunction(mainThread = true)
    public final double getInput(final String side) throws LuaException {
        return 100.0 * this.block.levelOf(this.input(side));
    }

    /**
     * Sets the input on a face, with a negative percentage the one on the opposite face.
     */
    @LuaFunction
    public final void setInput(final IComputerAccess computer, final ILuaContext context, final String side, final double percent)
            throws LuaException {
        final int input = this.input(side);
        // (one value for the two faces that work against each other)
        this.give(computer, context, "input" + Math.min(input, this.block.opposite(input)), input, percent);
    }

    /**
     * Takes back all that this computer gave.
     */
    @LuaFunction(mainThread = true)
    public final void release(final IComputerAccess computer) {
        this.block.release(source(computer));
    }

    @Override
    public void detach(final IComputerAccess computer) {
        // (on the thread of the computer when it is shut down)
        final String source = source(computer);
        if (this.block.getLevel() instanceof final ServerLevel level) {
            level.getServer().execute(() -> this.block.release(source));
        }
    }
}
