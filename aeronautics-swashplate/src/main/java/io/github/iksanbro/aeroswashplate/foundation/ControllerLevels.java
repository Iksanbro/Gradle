package io.github.iksanbro.aeroswashplate.foundation;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * What the controllers and computers of other mods give to the inputs of a block. They do not send redstone with its 15 steps
 * but a part of a full signal, from 0 to 1 (that is 0 to 100 percent), as fine as they like.
 * <p>
 * They only tell when a value changes: every source keeps what it gave until it gives something else. A source sets one input
 * at a time. With several sources on one input the strongest counts, as with redstone.
 * <p>
 * What they gave is saved with the block, so that it stays where it is until they are loaded, too, and tell again. A source that
 * does not is gone.
 * <p>
 * This class has no Minecraft dependencies so it can be unit tested.
 */
public final class ControllerLevels {
    /**
     * Less than this is nothing
     */
    private static final double LEAST = 1.0e-4;
    /**
     * A change of this much is told to the clients at once
     */
    private static final double VISIBLE = 0.004;
    /**
     * How long a smaller change can wait [ticks]
     */
    private static final int PATIENCE = 10;
    /**
     * How long a source has to tell again after the block was loaded [ticks]
     */
    public static final int MEMORY = 100;

    /**
     * The strongest redstone signal, 100 percent
     */
    public static final int FULL_SIGNAL = 15;

    /**
     * @param input    which input
     * @param level    how strong, 0..1
     * @param redstone redstone signal the input gets from the same source, 0..15: the level, rounded to its 15 steps. Usually none.
     *                 The level only counts as long as that signal arrives.
     */
    public record Given(int input, double level, int redstone) {
        public Given(final int input, final double level) {
            this(input, level, 0);
        }
    }

    private final int inputs;
    private final Map<String, Given> sources = new LinkedHashMap<>();
    /**
     * What the clients know
     */
    private Map<String, Given> sent = Map.of();
    /**
     * The sources that have not told anything since the block was loaded
     */
    private final Set<String> remembered = new HashSet<>();
    private int memory;

    /**
     * @param inputs number of inputs of the block
     */
    public ControllerLevels(final int inputs) {
        this.inputs = inputs;
    }

    /**
     * @param source who gives it: the id of its mod, a colon and the name of its channel
     * @param input  the input it goes to; whatever the source gave to another one is taken back
     * @param level  part of a full signal, 0..1; with 0 the source gives nothing any more
     * @return whether the source gave something else before
     */
    public boolean give(final String source, final int input, final double level) {
        return this.give(source, new Given(input, level));
    }

    /**
     * @param source who gives it
     * @param value  what it gives, see {@link #give(String, int, double)}
     * @return whether the source gave something else before
     */
    public boolean give(final String source, final Given value) {
        this.remembered.remove(source);
        final int input = value.input();
        if (input < 0 || input >= this.inputs) {
            return this.sources.containsKey(source) && this.release(source::equals);
        }
        final Given given = value.level() >= LEAST ? new Given(input, Math.min(1.0, value.level()), value.redstone()) : null;
        final Given before = given != null ? this.sources.put(source, given) : this.sources.remove(source);
        return given == null ? before != null : !given.equals(before);
    }

    /**
     * Takes back all that some sources gave.
     *
     * @return whether they gave anything
     */
    public boolean release(final Predicate<String> which) {
        return this.sources.keySet().removeIf(which);
    }

    /**
     * @return the strongest level a controller gives to an input, 0..1
     */
    public double get(final int input) {
        return this.get(input, Integer.MAX_VALUE);
    }

    /**
     * @param redstone the redstone signal the input gets, 0..15
     * @return the strongest level a controller gives to the input, 0..1
     */
    public double get(final int input, final int redstone) {
        return strongest(this.sources, input, redstone);
    }

    private static double strongest(final Map<String, Given> sources, final int input, final int redstone) {
        double level = 0.0;
        for (final Given given : sources.values()) {
            if (given.input() == input && given.redstone() <= redstone) {
                level = Math.max(level, given.level());
            }
        }
        return level;
    }

    /**
     * @param redstone the redstone signal the input gets, 0..15
     * @return how strong the input is, 0..1: the stronger one of the signal and of what the controllers give
     */
    public double level(final int input, final int redstone) {
        if (this.sources.isEmpty()) {
            return level(redstone);
        }
        final double given = this.get(input, redstone);
        return this.explain(input, redstone) ? given : Math.max(level(redstone), given);
    }

    /**
     * @param redstone redstone signal
     * @return the part of a full signal, 0..1
     */
    public static double level(final int redstone) {
        return Math.max(0, Math.min(FULL_SIGNAL, redstone)) / (double) FULL_SIGNAL;
    }

    /**
     * @param redstone the redstone signal the input gets, 0..15
     * @return whether that signal comes from the sources: it is only what they give, rounded
     */
    public boolean explain(final int input, final int redstone) {
        for (final Given given : this.sources.values()) {
            if (given.input() == input && given.redstone() == redstone) {
                return true;
            }
        }
        return redstone == 0;
    }

    public boolean isEmpty() {
        return this.sources.isEmpty();
    }

    /**
     * @return what every source gives
     */
    public Map<String, Given> sources() {
        return Collections.unmodifiableMap(this.sources);
    }

    /**
     * @return what every source gave when the clients were told last
     */
    public Map<String, Given> sent() {
        return this.sent;
    }

    /**
     * Replaces everything by what the server has.
     */
    public void set(final Map<String, Given> given) {
        this.sources.clear();
        given.forEach(this::give);
    }

    /**
     * Replaces everything by what was saved. Every source has to tell again, see {@link #forget}.
     */
    public void remember(final Map<String, Given> saved) {
        this.set(saved);
        this.remembered.clear();
        this.remembered.addAll(this.sources.keySet());
        this.memory = MEMORY;
    }

    /**
     * Called once per tick on the server: takes back what is only remembered after some time.
     *
     * @return whether there was anything
     */
    public boolean forget() {
        if (this.remembered.isEmpty() || --this.memory > 0) {
            return false;
        }
        final Set<String> gone = Set.copyOf(this.remembered);
        this.remembered.clear();
        return this.release(gone::contains);
    }

    /**
     * Called once per tick on the server. A stick that is moved, or a computer that flies, gives something else in every tick:
     * the clients are told at once what they can see, and of the rest twice a second.
     *
     * @param redstoneChanged whether they have to be told of the redstone signals now
     * @return whether they should be told now
     */
    public boolean shouldSend(final long gameTime, final boolean redstoneChanged) {
        if (!redstoneChanged && !this.isVisible(gameTime % PATIENCE == 0)) {
            return false;
        }
        this.sent = Map.copyOf(this.sources);
        return true;
    }

    private boolean isVisible(final boolean anyChange) {
        if (this.sources.isEmpty() && this.sent.isEmpty()) {
            return false;
        }
        for (int input = 0; input < this.inputs; input++) {
            final double now = this.get(input);
            final double before = strongest(this.sent, input, Integer.MAX_VALUE);
            final double change = Math.abs(now - before);
            if (change >= VISIBLE || change > 0.0 && (anyChange || now == 0.0 || before == 0.0)) {
                return true;
            }
        }
        return false;
    }
}
