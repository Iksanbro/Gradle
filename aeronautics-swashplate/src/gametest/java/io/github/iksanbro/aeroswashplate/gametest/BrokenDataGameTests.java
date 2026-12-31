package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.mount.BladeHinge;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountHubBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.KeyedScrollValueBehaviour;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Broken numbers in the data of a block (after a crash, or edited by hand) do not get into the physics, where they would never go away
 * again.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BrokenDataGameTests {
    private static final String EMPTY = "empty";
    private static final String FIELD = "field";
    /**
     * Where a hinge is on its hub and on its blade. That follows from where their blocks are and does not change; without it, nothing is
     * known of the hinge.
     */
    private static final Set<String> FIXED = Set.of("RX", "RY", "RZ", "BX", "BY", "BZ");

    private BrokenDataGameTests() {
    }

    @GameTest(template = FIELD, batch = "broken_nan", timeoutTicks = 1200)
    public static void aCraftWithBrokenNumbersFliesOn(final GameTestHelper helper) {
        fliesOn(helper, "not a number", Double.NaN);
    }

    @GameTest(template = FIELD, batch = "broken_infinite", timeoutTicks = 1200)
    public static void aCraftWithEndlessNumbersFliesOn(final GameTestHelper helper) {
        fliesOn(helper, "endless", Double.NEGATIVE_INFINITY);
    }

    @GameTest(template = FIELD, batch = "broken_huge", timeoutTicks = 1200)
    public static void aCraftWithHugeNumbersFliesOn(final GameTestHelper helper) {
        fliesOn(helper, "huge", 1.0e30);
    }

    /**
     * Every number with a point in the data of every block of the mod on a craft in the air is replaced.
     */
    private static void fliesOn(final GameTestHelper helper, final String name, final double broken) {
        final Helicopter heli = new Helicopter(helper, new BlockPos(12, 2, 12), 4, false).build();
        final Helicopter.Watch[] watch = new Helicopter.Watch[1];
        final Set<String> changed = new TreeSet<>();
        helper.onEachTick(() -> {
            if (watch[0] != null) {
                watch[0].tick();
            }
        });
        helper.startSequence()
                .thenExecuteAfter(3, heli::assemble)
                .thenExecuteAfter(6, () -> {
                    heli.find().tune(41);
                    heli.motor(256);
                })
                .thenExecuteAfter(100, () -> {
                    heli.lift(20.0);
                    heli.control(5, 0, 3, 0, 0, 2);
                    helper.assertTrue(heli.links() == 8, "every blade should have its link, got " + heli.links());
                })
                .thenExecuteAfter(20, () -> {
                    for (final ServerSubLevel part : heli.parts()) {
                        for (final BlockPos pos : DupeGameTests.blocksOf(heli.level, part)) {
                            final BlockEntity blockEntity = heli.level.getBlockEntity(pos);
                            if (blockEntity == null || !AeroSwashplate.MOD_ID.equals(BuiltInRegistries.BLOCK.getKey(blockEntity.getBlockState().getBlock()).getNamespace())) {
                                continue;
                            }
                            final CompoundTag tag = blockEntity.saveWithoutMetadata(heli.level.registryAccess());
                            replace(tag, "", broken, changed);
                            blockEntity.loadWithComponents(tag, heli.level.registryAccess());
                        }
                    }
                })
                .thenExecuteAfter(40, () -> watch[0] = heli.new Watch())
                .thenExecuteAfter(60, () -> {
                    AeroSwashplate.LOGGER.info("[gametest] broken numbers, {}: {}, links {}, mass {}; replaced {}", name, watch[0], heli.links(), heli.mass(), changed);
                    watch[0].sound("after its data was broken (" + name + ")");
                    helper.assertTrue(heli.links() == 8, "every blade should still have its link, got " + heli.links());
                    helper.assertTrue(heli.position().isFinite() && heli.velocity().isFinite() && heli.rate().isFinite(), "the craft should be somewhere");
                    for (final RotorMountBlockEntity mount : heli.mounts) {
                        helper.assertTrue(mount.isAssembled(), "the rotors should be on");
                    }
                    heli.remove();
                })
                .thenSucceed();
    }

    /**
     * A hub that is told wrong blocks of its blades finds them at its sides. (It would throw the blades out of the world, and that stopped
     * the server.)
     */
    @GameTest(template = FIELD, batch = "broken_home", timeoutTicks = 400)
    public static void aHubToldWrongBlocksKeepsItsBlades(final GameTestHelper helper) {
        final Helicopter heli = new Helicopter(helper, new BlockPos(12, 2, 12), 4, false).build();
        final Helicopter.Watch[] watch = new Helicopter.Watch[1];
        helper.onEachTick(() -> {
            if (watch[0] != null) {
                watch[0].tick();
            }
        });
        helper.startSequence()
                .thenExecuteAfter(3, heli::assemble)
                .thenExecuteAfter(6, () -> {
                    heli.find().tune(47);
                    heli.motor(128);
                    heli.control(3, 0, 2, 0, 0, 0);
                })
                .thenExecuteAfter(60, () -> {
                    int blades = 0;
                    for (final RotorMountBlockEntity mount : heli.mounts) {
                        final RotorMountHubBlockEntity hub = mount.getHub();
                        final CompoundTag tag = hub.saveWithoutMetadata(heli.level.registryAccess());
                        for (final Tag hinge : tag.getList("BladeHinges", Tag.TAG_COMPOUND)) {
                            final BlockPos wrong = switch (blades++ % 4) {
                                case 0 -> BlockPos.ZERO;
                                case 1 -> new BlockPos(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE);
                                case 2 -> hub.getBlockPos();
                                default -> NbtUtils.readBlockPos((CompoundTag) hinge, "Home").orElseThrow().atY(Integer.MIN_VALUE);
                            };
                            ((CompoundTag) hinge).put("Home", NbtUtils.writeBlockPos(wrong));
                        }
                        hub.loadWithComponents(tag, heli.level.registryAccess());
                        // (what is loaded from a world looks for its blades before the first step of the physics)
                        hub.getHinges();
                    }
                    helper.assertTrue(blades == 8, "every hub should have its blades, got " + blades);
                })
                .thenExecuteAfter(10, () -> watch[0] = heli.new Watch())
                .thenExecuteAfter(60, () -> {
                    AeroSwashplate.LOGGER.info("[gametest] wrong blocks of the blades: {}, links {}", watch[0], heli.links());
                    watch[0].sound("after its hubs were told wrong blocks");
                    for (final RotorMountBlockEntity mount : heli.mounts) {
                        for (final BladeHinge hinge : mount.getHub().getHinges()) {
                            helper.assertTrue(hinge.isDriven(), "every blade should hang on its link");
                        }
                        helper.assertTrue(mount.getHub().getHinges().size() == 4, "no blade should be lost");
                    }
                    heli.remove();
                })
                .thenSucceed();
    }

    private static void replace(final CompoundTag tag, final String path, final double value, final Set<String> changed) {
        for (final String key : new ArrayList<>(tag.getAllKeys())) {
            final Tag element = tag.get(key);
            if (FIXED.contains(key)) {
                continue;
            }
            if (element instanceof DoubleTag) {
                tag.putDouble(key, value);
                changed.add(path + key);
            } else if (element instanceof FloatTag) {
                tag.putFloat(key, (float) value);
                changed.add(path + key);
            } else if (element instanceof final CompoundTag inner) {
                replace(inner, path + key + ".", value, changed);
            } else if (element instanceof final ListTag list) {
                for (int i = 0; i < list.size(); i++) {
                    if (list.get(i) instanceof DoubleTag) {
                        list.set(i, DoubleTag.valueOf(value));
                        changed.add(path + key + "[]");
                    } else if (list.get(i) instanceof FloatTag) {
                        list.set(i, FloatTag.valueOf((float) value));
                        changed.add(path + key + "[]");
                    } else if (list.get(i) instanceof final CompoundTag inner) {
                        replace(inner, path + key + "[].", value, changed);
                    }
                }
            }
        }
    }

    /**
     * Settings out of their range, as an older version or a hand may have left them, end up in the range.
     */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void settingsStayInTheirRange(final GameTestHelper helper) {
        final List<BlockPos> blocks = new ArrayList<>();
        final var up = Direction.Axis.Y;
        for (final var state : List.of(AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, up),
                AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, up),
                AeroRegistry.REPEATER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, up),
                AeroRegistry.COMPACT_ANALOG_BEARING.get().defaultBlockState())) {
            final BlockPos pos = new BlockPos(1 + 2 * blocks.size(), 2, 4);
            helper.setBlock(pos, state);
            blocks.add(pos);
        }
        helper.startSequence().thenExecuteAfter(2, () -> {
            final StringBuilder report = new StringBuilder();
            for (final BlockPos pos : blocks) {
                final SmartBlockEntity blockEntity = helper.getBlockEntity(pos);
                for (final int value : new int[]{Integer.MAX_VALUE, Integer.MIN_VALUE, 1000, -1000}) {
                    final CompoundTag tag = blockEntity.saveWithoutMetadata(helper.getLevel().registryAccess());
                    for (final String key : new ArrayList<>(tag.getAllKeys())) {
                        if (tag.get(key) instanceof IntTag) {
                            tag.putInt(key, value);
                        }
                    }
                    blockEntity.loadWithComponents(tag, helper.getLevel().registryAccess());
                    for (final BlockEntityBehaviour behaviour : blockEntity.getAllBehaviours()) {
                        if (behaviour instanceof final KeyedScrollValueBehaviour setting) {
                            final int now = setting.getValue();
                            setting.setValue(value);
                            final int allowed = setting.getValue();
                            report.append(String.format(Locale.ROOT, " %s %d->%d (%d)", setting.getClipboardKey(), value, now, allowed));
                            helper.assertTrue(now == allowed, "a saved value should be put in the range like one that is set: " + setting.getClipboardKey()
                                    + " " + value + " was taken as " + now + ", not as " + allowed);
                        }
                    }
                    if (blockEntity instanceof final AnalogBearingBlockEntity bearing) {
                        helper.assertTrue(Double.isFinite(bearing.wantedAngle()), "the analog bearing should want an angle");
                    }
                }
            }
            AeroSwashplate.LOGGER.info("[gametest] settings out of range:{}", report);
        }).thenSucceed();
    }
}
