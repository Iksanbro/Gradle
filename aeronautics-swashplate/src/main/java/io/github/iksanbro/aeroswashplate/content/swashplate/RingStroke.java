package io.github.iksanbro.aeroswashplate.content.swashplate;

/**
 * How far a ring stands from where it was built, and where it goes from there [deg].
 * <p>
 * The clients move the ring by the same rule as the server. They have to be told where it goes, but not every step of the way:
 * the server goes along with what they show ({@link #tick}) and tells them when that is no longer true. While a computer moves
 * the ring there is no such rule, and the clients follow the server.
 */
final class RingStroke {
    /**
     * Where a ring stands a tick later
     */
    @FunctionalInterface
    interface Rule {
        double next(double now, double target);
    }

    /**
     * What nobody sees [deg]
     */
    private static final double SAME = 1.0e-3;
    /**
     * What nobody misses for a moment while a computer moves the ring a little in every tick [deg]
     */
    private static final double NEARLY = 0.1;

    private double now;
    private double target;
    /**
     * Whether it is on its way to the target by itself: not while a computer moves it, nor while it waits for its signals
     */
    private boolean free;
    /**
     * On the server: what the clients show and think. On a client: where the server had the ring in the last packet.
     */
    private double shown = Double.NaN;
    private double shownTarget;
    private boolean shownFree;

    double now() {
        return this.now;
    }

    double target() {
        return this.target;
    }

    boolean free() {
        return this.free;
    }

    /**
     * Something else than the {@link Rule} moves it there.
     */
    void set(final double value) {
        this.now = value;
    }

    void aim(final double degrees) {
        this.target = degrees;
    }

    /**
     * On the server, once per tick.
     *
     * @param goes whether the ring goes to its target by itself
     * @param time game time [ticks]
     * @return whether the clients have to be told
     */
    boolean tick(final boolean goes, final long time, final Rule rule) {
        this.free = goes;
        if (goes) {
            this.now = rule.next(this.now, this.target);
        }
        if (this.shownFree) {
            this.shown = rule.next(this.shown, this.shownTarget);
        }
        final double off = Math.abs(this.now - this.shown);
        final boolean news = Double.isNaN(this.shown) || this.free != this.shownFree
                || time % 2 == 0 && (goes ? off > SAME || Math.abs(this.target - this.shownTarget) > SAME : off > NEARLY)
                || time % 20 == 0 && off > SAME;
        if (news) {
            this.shown = this.now;
            this.shownTarget = this.target;
            this.shownFree = this.free;
        }
        return news;
    }

    /**
     * On a client, once per tick.
     */
    void follow(final Rule rule) {
        if (this.free) {
            this.now = rule.next(this.now, this.target);
        } else if (!Double.isNaN(this.shown)) {
            this.now += 0.5 * (this.shown - this.now);
        }
    }

    /**
     * On a client: a packet came.
     */
    void told(final double value, final double degrees, final boolean goes) {
        if (goes || Double.isNaN(this.shown)) {
            this.now = value;
        }
        this.shown = value;
        this.target = degrees;
        this.free = goes;
    }
}
