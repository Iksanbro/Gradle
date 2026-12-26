package io.github.iksanbro.aeroswashplate.content.rotor;

/**
 * How the rotors of a craft with several of them share its lift: like those of a drone, which leans by giving more on one side and
 * less on the other.
 * <p>
 * Rotors that can lift more take more of it. Positions are across the top of the craft, from its center of mass; moments are about its x and
 * z axes, with y up. Has no Minecraft dependencies so it can be unit tested.
 */
final class ThrustMix {
    /**
     * Rotors that are no further apart than this do not count as apart [blocks]
     */
    private static final double APART = 0.5;

    private final double[] lowest;
    private final double[] highest;
    /**
     * The two directions across the top along which the rotors lift on their own, how far along each of them they are from the middle of
     * the lift, where that is, and what it takes to turn the craft that way
     */
    private final double[][] along = new double[2][2];
    private final double[][] levers = new double[2][];
    private final double[] middle = new double[2];
    private final double[] spread = new double[2];
    private final double[] weights;
    private final double all;

    /**
     * @param lowest  the least each of them can lift [pN], negative if it can push down
     * @param highest the most
     */
    ThrustMix(final double[] x, final double[] z, final double[] lowest, final double[] highest) {
        final int count = x.length;
        this.lowest = lowest;
        this.highest = highest;
        this.weights = new double[count];
        double sum = 0.0;
        double middleX = 0.0;
        double middleZ = 0.0;
        for (int i = 0; i < count; i++) {
            final double most = Math.max(0.0, highest[i]);
            this.weights[i] = most * most;
            sum += this.weights[i];
            middleX += this.weights[i] * x[i];
            middleZ += this.weights[i] * z[i];
        }
        this.all = sum;
        if (sum > 0.0) {
            middleX /= sum;
            middleZ /= sum;
        }
        double xx = 0.0;
        double xz = 0.0;
        double zz = 0.0;
        for (int i = 0; i < count; i++) {
            final double dx = x[i] - middleX;
            final double dz = z[i] - middleZ;
            xx += this.weights[i] * dx * dx;
            xz += this.weights[i] * dx * dz;
            zz += this.weights[i] * dz * dz;
        }
        final double angle = 0.5 * Math.atan2(2.0 * xz, xx - zz);
        for (int k = 0; k < 2; k++) {
            this.along[k][0] = Math.cos(angle + k * Math.PI / 2.0);
            this.along[k][1] = Math.sin(angle + k * Math.PI / 2.0);
            this.middle[k] = middleX * this.along[k][0] + middleZ * this.along[k][1];
            this.levers[k] = new double[count];
            for (int i = 0; i < count; i++) {
                this.levers[k][i] = (x[i] - middleX) * this.along[k][0] + (z[i] - middleZ) * this.along[k][1];
                this.spread[k] += this.weights[i] * this.levers[k][i] * this.levers[k][i];
            }
            if (!(this.spread[k] > APART * APART * sum)) {
                this.spread[k] = 0.0;
            }
        }
    }

    /**
     * @param k 0 or 1
     * @return the axis the rotors can turn the craft about by lifting more on one side: its parts along the x-axis and the z-axis of the craft
     */
    double axisX(final int k) {
        return -this.along[k][1];
    }

    double axisZ(final int k) {
        return this.along[k][0];
    }

    /**
     * @param thrust what all of them together lift meanwhile [pN]
     * @return the most they can turn the craft with about that axis, either way round [Nm]
     */
    double most(final int k, final double thrust) {
        return this.spread[k] > 0.0 ? Math.max(0.0, Math.min(this.most(this.levers[k], 1.0, thrust), this.most(this.levers[k], -1.0, thrust))) : 0.0;
    }

    /**
     * All that they lift on that side which is furthest out, and the least they can on the other.
     */
    private double most(final double[] levers, final double way, final double thrust) {
        double left = thrust;
        double moment = 0.0;
        for (int i = 0; i < levers.length; i++) {
            left -= this.lowest[i];
            moment += this.lowest[i] * way * levers[i];
        }
        final boolean[] full = new boolean[levers.length];
        while (left > 0.0) {
            int best = -1;
            for (int i = 0; i < levers.length; i++) {
                if (!full[i] && this.highest[i] > this.lowest[i] && (best < 0 || way * levers[i] > way * levers[best])) {
                    best = i;
                }
            }
            if (best < 0) {
                break;
            }
            final double more = Math.min(left, this.highest[best] - this.lowest[best]);
            moment += more * way * levers[best];
            left -= more;
            full[best] = true;
        }
        return moment;
    }

    /**
     * @param thrust  what all of them together should lift [pN]
     * @param momentX what they should turn the craft with [Nm]. That goes before the lift if they cannot do both.
     * @return what each of them has to lift
     */
    double[] share(final double thrust, final double momentX, final double momentZ) {
        final int count = this.weights.length;
        final double[] result = new double[count];
        if (!(this.all > 0.0)) {
            return result;
        }
        // the lift without a moment, and the moment without lift
        final double[] lift = new double[count];
        final double[] turn = new double[count];
        final double[] turns = new double[2];
        final double[] offset = new double[2];
        for (int k = 0; k < 2; k++) {
            if (this.spread[k] > 0.0) {
                turns[k] = (momentX * this.axisX(k) + momentZ * this.axisZ(k)) / this.spread[k];
                offset[k] = -thrust * this.middle[k] / this.spread[k];
            }
        }
        double part = 1.0;
        for (int i = 0; i < count; i++) {
            lift[i] = this.weights[i] * (thrust / this.all + offset[0] * this.levers[0][i] + offset[1] * this.levers[1][i]);
            turn[i] = this.weights[i] * (turns[0] * this.levers[0][i] + turns[1] * this.levers[1][i]);
            final double room = 0.45 * (this.highest[i] - Math.max(0.0, this.lowest[i]));
            if (Math.abs(turn[i]) > room) {
                part = Math.min(part, Math.max(0.0, room) / Math.abs(turn[i]));
            }
        }
        // as much of the lift as leaves the rotors the room for that
        double least = 0.0;
        double most = Double.POSITIVE_INFINITY;
        for (int i = 0; i < count; i++) {
            if (lift[i] > 0.0) {
                most = Math.min(most, (this.highest[i] - part * turn[i]) / lift[i]);
                least = Math.max(least, (this.lowest[i] - part * turn[i]) / lift[i]);
            }
        }
        final double carried = Math.max(0.0, Math.min(most, Math.max(1.0, least)));
        for (int i = 0; i < count; i++) {
            result[i] = Math.max(this.lowest[i], Math.min(this.highest[i], carried * lift[i] + part * turn[i]));
        }
        return result;
    }
}
