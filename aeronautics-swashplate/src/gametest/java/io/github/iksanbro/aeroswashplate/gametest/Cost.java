package io.github.iksanbro.aeroswashplate.gametest;

import dev.ryanhcode.sable.platform.SableEventPlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What the server does because of a test: how long its ticks take, how much of that the physics engine, and how many
 * sounds it sends to the players (Sable plays three for every contact of a body it finds hard enough, and sends
 * particles with them).
 */
final class Cost {
    private static final Cost NOW = new Cost();
    private static long tickBegan;
    private static long stepBegan;

    static {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Pre event) -> tickBegan = System.nanoTime());
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> {
            if (tickBegan == 0) {
                // (the first one began before anyone watched)
                return;
            }
            final long time = System.nanoTime() - tickBegan;
            NOW.ticks++;
            NOW.tickTime += time;
            NOW.slowestTick = Math.max(NOW.slowestTick, time);
        });
        NeoForge.EVENT_BUS.addListener((PlayLevelSoundEvent.AtPosition event) -> {
            if (event.getLevel() instanceof ServerLevel) {
                NOW.sounds++;
                NOW.places.add(event.getPosition());
                if (NOW.heard.size() < 12) {
                    NOW.heard.add(String.format(Locale.ROOT, "%s at %.0f %.0f %.0f in tick %d", event.getSound() == null ? "?" : event.getSound().getRegisteredName(),
                            event.getPosition().x, event.getPosition().y, event.getPosition().z, NOW.ticks));
                }
            }
        });
        SableEventPlatform.INSTANCE.onPhysicsTick((system, timeStep) -> stepBegan = System.nanoTime());
        SableEventPlatform.INSTANCE.onPostPhysicsTick((system, timeStep) -> NOW.stepTime += System.nanoTime() - stepBegan);
    }

    long ticks;
    long tickTime;
    long slowestTick;
    long stepTime;
    long sounds;
    /**
     * The first few of them, and where all of them were
     */
    final List<String> heard = new ArrayList<>();
    final List<Vec3> places = new ArrayList<>();

    /**
     * @return what it was since the last time this was called
     */
    static Cost take() {
        final Cost taken = new Cost();
        taken.ticks = NOW.ticks;
        taken.tickTime = NOW.tickTime;
        taken.slowestTick = NOW.slowestTick;
        taken.stepTime = NOW.stepTime;
        taken.sounds = NOW.sounds;
        taken.heard.addAll(NOW.heard);
        taken.places.addAll(NOW.places);
        NOW.ticks = 0;
        NOW.tickTime = 0;
        NOW.slowestTick = 0;
        NOW.stepTime = 0;
        NOW.sounds = 0;
        NOW.heard.clear();
        NOW.places.clear();
        return taken;
    }

    /**
     * @return how many of the sounds were within some blocks of a place
     */
    long soundsNear(final BlockPos pos, final double distance) {
        return this.places.stream().filter(place -> place.closerThan(Vec3.atCenterOf(pos), distance)).count();
    }

    double soundsPerSecond() {
        return 20.0 * this.sounds / Math.max(1, this.ticks);
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "%d ticks of %.2f ms (the slowest %.1f ms), physics %.2f ms of it, %.0f sounds a second",
                this.ticks, this.tickTime / 1.0e6 / Math.max(1, this.ticks), this.slowestTick / 1.0e6, this.stepTime / 1.0e6 / Math.max(1, this.ticks),
                this.soundsPerSecond());
    }
}
