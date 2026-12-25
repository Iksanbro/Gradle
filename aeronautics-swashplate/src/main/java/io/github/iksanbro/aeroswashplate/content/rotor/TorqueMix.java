package io.github.iksanbro.aeroswashplate.content.rotor;

/**
 * How a craft with several rotors turns about their common axis when none of them can lean and none has a second one on its shaft: like
 * every quadcopter does it. The air drags each rotor against its way round, and the harder it works, the more. So those that turn one way
 * get more thrust and those that turn the other way less, by so much that the craft is lifted and leveled as before.
 * <p>
 * Has no Minecraft dependencies so it can be unit tested.
 */
final class TorqueMix {
    private TorqueMix() {
    }

    /**
     * @param torque torque about the axis the rotors should have more, all together [Nm]
     * @param grips  what each of them gains of it with its thrust [Nm/pN], with the sign of its way round
     * @param least  the same at the least pitch that counts: with less than that a rotor turns the craft less instead of needing more
     *               and more thrust for it
     * @param x      where they are, across the axis, from the center of mass
     * @param z      and across that
     * @param up     how much more thrust each of them can give [pN]
     * @param down   how much less
     * @return what each of them has to give more [pN]: the sum is zero, and so are its moments across the axis. As much as they can
     * together if that is not enough, nothing if they cannot turn the craft at all.
     */
    static double[] thrusts(final double torque, final double[] grips, final double[] least, final double[] x, final double[] z,
                            final double[] up, final double[] down) {
        final int count = grips.length;
        final double[] result = new double[count];
        // what must not change: the thrust and its two moments
        final double[] even = new double[count];
        java.util.Arrays.fill(even, 1.0);
        final double[][] kept = {even, x.clone(), z.clone()};
        for (int i = 0; i < kept.length; i++) {
            final double size = dot(kept[i], kept[i]);
            for (int j = 0; j < i; j++) {
                takeAway(kept[i], kept[j]);
            }
            final double left = dot(kept[i], kept[i]);
            // (rotors in a row, or one that is the same as another: nothing new)
            scale(kept[i], left > 1.0e-6 * size && left > 1.0e-12 ? 1.0 / Math.sqrt(left) : 0.0);
        }
        final double[] free = grips.clone();
        final double[] freeLeast = least.clone();
        for (final double[] direction : kept) {
            takeAway(free, direction);
            takeAway(freeLeast, direction);
        }
        final double strength = dot(freeLeast, freeLeast);
        if (!(strength > 1.0e-3 * dot(least, least)) || !Double.isFinite(torque)) {
            return result;
        }
        double factor = torque / Math.max(dot(free, free), strength);
        for (int i = 0; i < count; i++) {
            final double change = factor * free[i];
            final double most = Math.max(0.0, change > 0.0 ? up[i] : down[i]);
            if (Math.abs(change) > most) {
                factor *= most / Math.abs(change);
            }
        }
        for (int i = 0; i < count; i++) {
            result[i] = factor * free[i];
        }
        return result;
    }

    private static double dot(final double[] a, final double[] b) {
        double sum = 0.0;
        for (int i = 0; i < a.length; i++) {
            sum += a[i] * b[i];
        }
        return sum;
    }

    private static void scale(final double[] a, final double factor) {
        for (int i = 0; i < a.length; i++) {
            a[i] *= factor;
        }
    }

    /**
     * Takes from {@code a} what goes along {@code direction} (of length one, or nothing).
     */
    private static void takeAway(final double[] a, final double[] direction) {
        final double along = dot(a, direction);
        for (int i = 0; i < a.length; i++) {
            a[i] -= along * direction[i];
        }
    }
}
