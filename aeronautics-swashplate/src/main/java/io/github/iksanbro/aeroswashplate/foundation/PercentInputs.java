package io.github.iksanbro.aeroswashplate.foundation;

import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.requirements.Requirements;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.Level;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A block whose inputs take any part of a full signal, 0 to 100 percent. Redstone, on the face or over a frequency, gives it in 15
 * steps; the controllers and computers of other mods as fine as they like ({@link ControllerLevels}). The strongest counts.
 * <p>
 * The inputs come in pairs on opposite faces that work against each other.
 */
public interface PercentInputs {
    /**
     * The strongest redstone signal: 100 percent
     */
    int FULL_SIGNAL = ControllerLevels.FULL_SIGNAL;

    /**
     * @return what controllers of other mods give to the inputs
     */
    ControllerLevels controllerLevels();

    /**
     * @return the input on a face of the block, -1 if that face has none
     */
    int inputOn(Direction side);

    /**
     * @return the input on the opposite face, which works against this one
     */
    int opposite(int input);

    /**
     * @return the strongest redstone signal an input gets, on its face or over its frequency, 0..15
     */
    int redstoneOf(int input);

    /**
     * Called on the server when a controller gave something else.
     */
    void onControllerLevels();

    /**
     * @return how strong an input is, 0..1
     */
    default double levelOf(final int input) {
        return this.levelOf(input, this.redstoneOf(input));
    }

    /**
     * @param redstone the redstone signal the input gets, 0..15
     * @return how strong the input is, 0..1
     */
    default double levelOf(final int input, final int redstone) {
        return this.controllerLevels().level(input, redstone);
    }

    /**
     * A controller sets an input.
     *
     * @param source who gives it: the id of its mod, a colon and the name of its channel. It keeps its value until it gives
     *               another one.
     * @param input  the input it goes to
     * @param level  part of a full signal, -1..1: with a negative one the opposite input gets it
     */
    default void give(final String source, final int input, final double level) {
        this.give(source, input, level, 0);
    }

    /**
     * A controller sets an input and gives the same input redstone, see {@link #give(String, int, double)}.
     *
     * @param redstone the redstone signal, 0..15: the level, rounded to its 15 steps
     */
    default void give(final String source, final int input, final double level, final int redstone) {
        if (input < 0) {
            return;
        }
        final double given = Double.isNaN(level) ? 0.0 : level;
        if (this.controllerLevels().give(source, new ControllerLevels.Given(given < 0.0 ? this.opposite(input) : input, Math.abs(given), redstone))) {
            this.onControllerLevels();
        }
    }

    /**
     * Called once per tick on the server.
     *
     * @param redstoneChanged whether the inputs get other redstone signals than in the last tick
     * @return whether the clients should be told of the redstone and of what the controllers give
     */
    default boolean tickControllers(final long gameTime, final boolean redstoneChanged) {
        if (this.controllerLevels().forget()) {
            this.onControllerLevels();
        }
        return this.controllerLevels().shouldSend(gameTime, redstoneChanged);
    }

    /**
     * Takes back all that a mod, or one of its controllers, gave.
     *
     * @param prefix what the names of the sources begin with
     */
    default void release(final String prefix) {
        if (this.controllerLevels().release(source -> source.startsWith(prefix))) {
            this.onControllerLevels();
        }
    }

    /**
     * The wrench takes back all that controllers gave: the inputs may be on other faces now, and it is the way to get rid of a
     * value whose controller is gone.
     */
    static void wrenched(final Level level, final BlockPos pos) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof final PercentInputs block) {
            block.release("");
        }
    }

    /**
     * @param signal redstone signal
     * @return the part of a full signal, 0..1
     */
    static double level(final int signal) {
        return ControllerLevels.level(signal);
    }

    /**
     * @return whole percents
     */
    static int percent(final double level) {
        return (int) Math.round(level * 100.0);
    }

    /**
     * For the goggles: how strong an input is, and whether redstone or a controller says so
     */
    default MutableComponent describe(final int input) {
        final double level = this.levelOf(input);
        final int redstone = this.redstoneOf(input);
        if (level <= 0.0) {
            return Component.translatable(AeroSwashplate.MOD_ID + ".input.none");
        }
        // (a controller that gives as much as redstone does not show)
        return level(redstone) >= level && !this.controllerLevels().explain(input, redstone)
                ? Component.translatable(AeroSwashplate.MOD_ID + ".input.redstone", percent(level), redstone)
                : Component.translatable(AeroSwashplate.MOD_ID + ".input.controller", percent(level));
    }

    /**
     * For the goggles: how strong the input on a face is
     */
    default MutableComponent describe(final Direction side, final int input) {
        return Component.translatable(AeroSwashplate.MOD_ID + ".input.side",
                Component.translatable(AeroSwashplate.MOD_ID + ".direction." + side.getSerializedName()), this.describe(input));
    }

    // ------------------------------------------------------------------------------------------------------------

    /**
     * @param clientPacket whether it is for the clients. They get what belongs to the redstone signals they are told of.
     */
    static void write(final ControllerLevels levels, final CompoundTag tag, final boolean clientPacket) {
        final Map<String, ControllerLevels.Given> sources = clientPacket ? levels.sent() : levels.sources();
        if (sources.isEmpty()) {
            return;
        }
        final ListTag saved = new ListTag();
        sources.forEach((source, given) -> {
            final CompoundTag one = new CompoundTag();
            one.putString("Source", source);
            one.putInt("Input", given.input());
            one.putDouble("Level", given.level());
            if (given.redstone() > 0) {
                one.putInt("Redstone", given.redstone());
            }
            saved.add(one);
        });
        tag.put("Controllers", saved);
    }

    /**
     * @param clientPacket whether it comes from the server. In a saved world the mod of a controller may be gone, or the
     *                     controller itself: see {@link ControllerLevels#remember}.
     */
    static void read(final ControllerLevels levels, final CompoundTag tag, final boolean clientPacket) {
        final Map<String, ControllerLevels.Given> sources = new LinkedHashMap<>();
        for (final Tag saved : tag.getList("Controllers", Tag.TAG_COMPOUND)) {
            final CompoundTag one = (CompoundTag) saved;
            final String source = one.getString("Source");
            if (clientPacket || Requirements.get().isConnected(source.substring(0, Math.max(0, source.indexOf(':'))))) {
                sources.put(source, new ControllerLevels.Given(one.getInt("Input"), one.getDouble("Level"), one.getInt("Redstone")));
            }
        }
        if (clientPacket) {
            levels.set(sources);
        } else {
            levels.remember(sources);
        }
    }
}
