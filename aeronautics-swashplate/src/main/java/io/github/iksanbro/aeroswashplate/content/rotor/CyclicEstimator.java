package io.github.iksanbro.aeroswashplate.content.rotor;

/**
 * Finds the cyclic pitch of a rotor from the pitch of its blades.
 * <p>
 * Fits {@code pitch(d) = collective + cyclic . d} by weighted least squares, where {@code d} is the unit direction of
 * a blade element in the rotor disk, given in two fixed coordinates {@code (u, v)} of the aircraft. Old samples are
 * forgotten exponentially ({@link #decay}), so a rotor with only one or two blades is fitted over the last part of a
 * revolution. It does not matter where the pitch comes from: virtual swashplate pitch, blades turned by blade pitch
 * bearings, or blades turned by hand.
 * <p>
 * This class has no Minecraft dependencies so it can be unit tested.
 */
public final class CyclicEstimator {
    // weighted sums of the normal equations
    private double s;
    private double su;
    private double sv;
    private double suu;
    private double suv;
    private double svv;
    private double sp;
    private double sup;
    private double svp;

    private double collective;
    private double cyclicU;
    private double cyclicV;

    public void reset() {
        this.s = this.su = this.sv = this.suu = this.suv = this.svv = 0.0;
        this.sp = this.sup = this.svp = 0.0;
        this.collective = this.cyclicU = this.cyclicV = 0.0;
    }

    /**
     * Multiplies the weight of every sample collected so far by {@code factor} (0..1).
     */
    public void decay(final double factor) {
        this.s *= factor;
        this.su *= factor;
        this.sv *= factor;
        this.suu *= factor;
        this.suv *= factor;
        this.svv *= factor;
        this.sp *= factor;
        this.sup *= factor;
        this.svp *= factor;
    }

    /**
     * @param u      first coordinate of the unit direction of the element in the disk
     * @param v      second coordinate
     * @param pitch  pitch of the element
     * @param weight how much the element counts, 0 to ignore it
     */
    public void add(final double u, final double v, final double pitch, final double weight) {
        if (!(weight > 0.0)) {
            return;
        }
        this.s += weight;
        this.su += weight * u;
        this.sv += weight * v;
        this.suu += weight * u * u;
        this.suv += weight * u * v;
        this.svv += weight * v * v;
        this.sp += weight * pitch;
        this.sup += weight * u * pitch;
        this.svp += weight * v * pitch;
    }

    /**
     * Solves the fit.
     *
     * @param regularisation pulls the cyclic towards zero in directions no blade covered, relative to the total
     *                       weight. Small values (0.01) barely bias a well covered disk.
     */
    public void solve(final double regularisation) {
        if (this.s < 1.0e-9) {
            this.collective = this.cyclicU = this.cyclicV = 0.0;
            return;
        }
        final double ridge = regularisation * this.s;

        // | s   su        sv       |   | collective |   | sp  |
        // | su  suu+ridge suv      | x | cyclicU    | = | sup |
        // | sv  suv       svv+ridge|   | cyclicV    |   | svp |
        final double a00 = this.s;
        final double a01 = this.su;
        final double a02 = this.sv;
        final double a11 = this.suu + ridge;
        final double a12 = this.suv;
        final double a22 = this.svv + ridge;

        final double c00 = a11 * a22 - a12 * a12;
        final double c01 = a02 * a12 - a01 * a22;
        final double c02 = a01 * a12 - a02 * a11;
        final double det = a00 * c00 + a01 * c01 + a02 * c02;
        if (Math.abs(det) < 1.0e-12 * a00 * a00 * a00) {
            this.collective = this.sp / this.s;
            this.cyclicU = this.cyclicV = 0.0;
            return;
        }

        final double c11 = a00 * a22 - a02 * a02;
        final double c12 = a01 * a02 - a00 * a12;
        final double c22 = a00 * a11 - a01 * a01;

        this.collective = (c00 * this.sp + c01 * this.sup + c02 * this.svp) / det;
        this.cyclicU = (c01 * this.sp + c11 * this.sup + c12 * this.svp) / det;
        this.cyclicV = (c02 * this.sp + c12 * this.sup + c22 * this.svp) / det;
    }

    /**
     * @return how far the directions of the samples are spread: 0 for a single blade, 0.5 for two at a right angle, 1 for
     * two opposite each other or more
     */
    public double spread() {
        if (this.s < 1.0e-9) {
            return 0.0;
        }
        final double mu = this.su / this.s;
        final double mv = this.sv / this.s;
        return (this.suu + this.svv) / this.s - mu * mu - mv * mv;
    }

    /**
     * @return how well the samples cover the disk: 0 when they lie on one line through it (one or two blades), 0.5 for
     * three or more blades evenly round it. Without memory a fit is only good for a disk that is covered.
     */
    public double coverage() {
        if (this.s < 1.0e-9) {
            return 0.0;
        }
        final double mu = this.su / this.s;
        final double mv = this.sv / this.s;
        final double uu = this.suu / this.s - mu * mu;
        final double vv = this.svv / this.s - mv * mv;
        final double uv = this.suv / this.s - mu * mv;
        return 0.5 * (uu + vv) - Math.hypot(0.5 * (uu - vv), uv);
    }

    public double collective() {
        return this.collective;
    }

    /**
     * @return the pitch the samples share when their cyclic pitch is known from elsewhere, 0 without samples
     */
    public double collectiveWithout(final double cyclicU, final double cyclicV) {
        return this.s < 1.0e-9 ? 0.0 : (this.sp - cyclicU * this.su - cyclicV * this.sv) / this.s;
    }

    public double cyclicU() {
        return this.cyclicU;
    }

    public double cyclicV() {
        return this.cyclicV;
    }

    /**
     * @return the largest cyclic pitch, reached in the direction {@code (cyclicU, cyclicV)}
     */
    public double amplitude() {
        return Math.hypot(this.cyclicU, this.cyclicV);
    }

    /**
     * @return the cyclic part of the pitch for an element in direction {@code (u, v)}
     */
    public double cyclicAt(final double u, final double v) {
        return this.cyclicU * u + this.cyclicV * v;
    }
}
