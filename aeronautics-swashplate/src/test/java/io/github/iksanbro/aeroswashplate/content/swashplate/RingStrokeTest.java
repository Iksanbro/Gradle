package io.github.iksanbro.aeroswashplate.content.swashplate;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A ring on the server and the same ring on a client, which gets every packet a tick later.
 */
class RingStrokeTest {
    private static final double RANGE = 10.0;

    private final RingStroke server = new RingStroke();
    private final RingStroke client = new RingStroke();
    private double fastest = 16.0;
    private long time;
    private int packets;
    private boolean news;

    private double rule(final double now, final double target) {
        return RingTravel.evenly(now, target, RANGE, 20.0, this.fastest);
    }

    private void tick(final boolean free) {
        this.time++;
        // the packet of the last tick, and what it said when it was sent
        if (this.news) {
            this.packets++;
            this.client.told(this.server.now(), this.server.target(), this.server.free());
        }
        this.news = this.server.tick(free, this.time, this::rule);
        this.client.follow(this::rule);
    }

    @Test
    void theWayToATargetIsToldOnce() {
        for (int i = 0; i < 40; i++) {
            this.tick(true);
        }
        assertEquals(1, this.packets, "the ring that stands there");
        this.server.aim(7.0);
        for (int i = 0; i < 40; i++) {
            this.tick(true);
            // (the client is told in every other tick, and hears of it a tick later)
            assertEquals(this.server.now(), this.client.now(), i < 2 ? RANGE / 10.0 + 1.0e-9 : 1.0e-9, "tick " + i);
        }
        assertEquals(2, this.packets, "one packet for the whole way");
        assertEquals(7.0, this.server.now(), 1.0e-9);
        assertEquals(7.0, this.client.now(), 1.0e-9);
    }

    @Test
    void aShaftThatStopsStopsTheRingForAll() {
        this.server.aim(10.0);
        for (int i = 0; i < 9; i++) {
            this.tick(true);
        }
        // (the clients know the speed of the shaft from the shaft)
        this.fastest = 0.0;
        for (int i = 0; i < 30; i++) {
            this.tick(true);
        }
        assertEquals(this.server.now(), this.client.now(), 1.0e-3);
        assertTrue(this.server.now() > 1.0 && this.server.now() < 9.0, "it stopped on the way, not at " + this.server.now());
    }

    /**
     * Whatever happens to a ring: it is on the clients where it is on the server, and when nothing happens nothing is told.
     */
    @Test
    void theClientsShowWhereTheRingIs() {
        final Random random = new Random(5);
        double far = 0.0;
        for (int round = 0; round < 2000; round++) {
            final boolean steered = random.nextInt(3) == 0;
            this.fastest = random.nextInt(5) == 0 ? 0.05 : 16.0;
            final double goal = 20.0 * random.nextDouble() - 10.0;
            final boolean slowly = random.nextBoolean();
            for (int i = 0; i < 40; i++) {
                if (steered) {
                    // as the physics of a tick move it
                    this.server.aim(goal);
                    this.server.set(this.server.now() + Math.max(-0.5, Math.min(0.5, goal - this.server.now())));
                } else {
                    this.server.aim(slowly ? this.server.target() + 0.1 * (goal - this.server.target()) : goal);
                }
                this.tick(!steered);
                far = Math.max(far, Math.abs(this.server.now() - this.client.now()));
            }
            if (steered) {
                this.server.aim(goal);
            }
            // nothing happens any more
            this.fastest = 16.0;
            for (int i = 0; i < 60; i++) {
                this.tick(!steered);
            }
            assertEquals(this.server.now(), this.client.now(), 3.0e-3, "round " + round);
            final int before = this.packets;
            for (int i = 0; i < 40; i++) {
                this.tick(!steered);
            }
            assertEquals(before, this.packets, "nothing changed, nothing to tell, round " + round);
        }
        assertTrue(far < 1.6, "a ring on a client was " + far + " degrees off");
    }

    /**
     * A signal that changes in every tick does not make a packet of every tick.
     */
    @Test
    void aSignalThatNeverRests() {
        for (int i = 0; i < 400; i++) {
            this.server.aim(5.0 * Math.sin(i / 40.0));
            this.tick(true);
            assertEquals(this.server.now(), this.client.now(), 0.4, "tick " + i);
        }
        assertTrue(this.packets < 230, this.packets + " packets in 400 ticks");
    }
}
