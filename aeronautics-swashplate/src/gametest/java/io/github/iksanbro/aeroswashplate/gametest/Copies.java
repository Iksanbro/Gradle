package io.github.iksanbro.aeroswashplate.gametest;

import com.mojang.authlib.GameProfile;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.schematics.SchematicExport;
import com.simibubi.create.content.schematics.packet.SchematicPlacePacket;
import com.simibubi.create.foundation.utility.CreatePaths;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.constraint.FixedConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.Link;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkManager;
import io.github.iksanbro.aeroswashplate.content.mount.BladeHinge;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountHubBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.util.FakePlayer;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * The ways players have to copy a craft: a schematic of Create, the mods Create Aeronautics: Toolgun and Sable Photomancy, and the
 * command of Sable. The two mods are called by their names: these tests are built without them, and a test of a mod that is not there
 * does nothing.
 */
final class Copies {
    private Copies() {
    }

    enum Way {
        /** the schematic and quill of Create: a file with everything in a box, placed at once by a player in creative mode */
        SCHEMATIC(null),
        /** the structure gun of the mod Create Aeronautics: Toolgun */
        TOOLGUN("create_aeronautics_toolgun"),
        /** the blueprints of the mod Sable Photomancy */
        PHOTOMANCY("sable_schematic_api"),
        /** one body alone, without the rotors and blades that belong to it, by a tool that knows nothing about any of it */
        BODY(null),
        /** {@code /sable spawn clone}: the same, but what it copies from the blocks stays at the places of the original blocks */
        CLONE(null);

        private final String mod;

        Way(final String mod) {
            this.mod = mod;
        }

        boolean isThere() {
            return this.mod == null || ModList.get().isLoaded(this.mod);
        }
    }

    /**
     * What was copied, to be placed as often as one likes.
     */
    interface Blueprint {
        /**
         * @param shift where the copy goes from where the craft was when it was copied: its middle [blocks]
         * @param turns quarter turns to the left, seen from above
         */
        void place(Vec3 shift, int turns);
    }

    /**
     * Copies a craft and everything on it.
     */
    static Blueprint copy(final Way way, final ServerLevel level, final ServerSubLevel craft, final Collection<ServerSubLevel> parts) {
        return blueprint(way, level, save(way, level, craft, parts));
    }

    /**
     * @return what the tool keeps of the craft, and where the middle of the craft was
     */
    static CompoundTag save(final Way way, final ServerLevel level, final ServerSubLevel craft, final Collection<ServerSubLevel> parts) {
        final CompoundTag saved = switch (way) {
            case SCHEMATIC -> saveSchematic(level, craft, parts);
            case TOOLGUN -> saveWithToolgun(level, craft);
            case PHOTOMANCY -> savePhotomancy(level, craft, parts);
            case BODY, CLONE -> craft.getPlot().save();
        };
        final Vector3dc middle = craft.logicalPose().position();
        saved.put("gametest_middle", vector(middle.x(), middle.y(), middle.z()));
        return saved;
    }

    static Blueprint blueprint(final Way way, final ServerLevel level, final CompoundTag saved) {
        final Vector3d middle = vector(saved.getList("gametest_middle", Tag.TAG_DOUBLE));
        return switch (way) {
            case SCHEMATIC -> (shift, turns) -> placeSchematic(level, saved, middle, shift, turns, Mirror.NONE);
            case TOOLGUN -> scaled(level, saved, 100);
            case PHOTOMANCY -> (shift, turns) -> placePhotomancy(level, saved, shift, turns);
            case BODY -> (shift, turns) -> placeBody(level, saved, middle, shift, turns, true);
            case CLONE -> (shift, turns) -> placeBody(level, saved, middle, shift, turns, false);
        };
    }

    /**
     * The Toolgun can print a craft larger or smaller than it was.
     *
     * @param percent of its size, 25 to 400
     */
    static Blueprint scaled(final ServerLevel level, final CompoundTag saved, final int percent) {
        return (shift, turns) -> placeWithToolgun(level, saved, vector(saved.getList("gametest_middle", Tag.TAG_DOUBLE)), shift, turns, percent);
    }

    private static ListTag vector(final double x, final double y, final double z) {
        final ListTag list = new ListTag();
        list.add(DoubleTag.valueOf(x));
        list.add(DoubleTag.valueOf(y));
        list.add(DoubleTag.valueOf(z));
        return list;
    }

    private static Vector3d vector(final ListTag list) {
        return new Vector3d(list.getDouble(0), list.getDouble(1), list.getDouble(2));
    }

    // ------------------------------------------------------------------------------------------------------------
    // the schematic of Create

    /**
     * @return two corners of the box of blocks that some bodies are in, the way a player clicks them with the quill
     */
    static BlockPos[] box(final Collection<ServerSubLevel> parts) {
        final Vector3d low = new Vector3d(Double.POSITIVE_INFINITY);
        final Vector3d high = new Vector3d(Double.NEGATIVE_INFINITY);
        for (final ServerSubLevel part : parts) {
            final BoundingBox3dc box = part.boundingBox();
            low.min(new Vector3d(box.minX(), box.minY(), box.minZ()));
            high.max(new Vector3d(box.maxX(), box.maxY(), box.maxZ()));
        }
        return new BlockPos[]{BlockPos.containing(low.x, low.y, low.z), BlockPos.containing(high.x, high.y, high.z)};
    }

    private static CompoundTag saveSchematic(final ServerLevel level, final ServerSubLevel craft, final Collection<ServerSubLevel> parts) {
        final BlockPos[] box = box(parts);
        return saveSchematic(level, craft.getUniqueId().toString().substring(0, 8), box[0], box[1]);
    }

    private static CompoundTag saveSchematic(final ServerLevel level, final String name, final BlockPos from, final BlockPos to) {
        final String file = "copy_" + name + "_" + level.getGameTime() + ".nbt";
        if (SchematicExport.saveSchematic(CreatePaths.UPLOADED_SCHEMATICS_DIR.resolve("gametest"), file, true, level, from, to) == null) {
            throw new IllegalStateException("the schematic was not saved");
        }
        final CompoundTag saved = new CompoundTag();
        saved.putString("file", file);
        saved.putLong("from", from.asLong());
        return saved;
    }

    /**
     * A schematic of a craft that was not assembled, or put back into the world: of everything in a box.
     *
     * @param middle the block that the craft is turned about
     */
    static CompoundTag saveBox(final ServerLevel level, final String name, final BlockPos from, final BlockPos to, final BlockPos middle) {
        final CompoundTag saved = saveSchematic(level, name, from, to);
        saved.put("gametest_middle", vector(middle.getX() + 0.5, middle.getY() + 0.5, middle.getZ() + 0.5));
        return saved;
    }

    /**
     * @param saved from {@link #saveBox}
     * @param shift where the middle goes
     */
    static void placeBox(final ServerLevel level, final CompoundTag saved, final Vec3i shift, final int turns, final Mirror mirror) {
        placeSchematic(level, saved, vector(saved.getList("gametest_middle", Tag.TAG_DOUBLE)), Vec3.atLowerCornerOf(shift), turns, mirror);
    }

    private static void placeSchematic(final ServerLevel level, final CompoundTag saved, final Vector3d middle, final Vec3 shift, final int turns, final Mirror mirror) {
        final Rotation rotation = switch (Math.floorMod(turns, 4)) {
            case 1 -> Rotation.COUNTERCLOCKWISE_90;
            case 2 -> Rotation.CLOCKWISE_180;
            case 3 -> Rotation.CLOCKWISE_90;
            default -> Rotation.NONE;
        };
        final BlockPos from = BlockPos.of(saved.getLong("from"));
        // the middle of the craft from the corner of the box, turned about that corner
        final Vec3 arm = StructureTemplate.transform(new Vec3(middle.x - from.getX(), middle.y - from.getY(), middle.z - from.getZ()), mirror, rotation, BlockPos.ZERO);
        final ItemStack stack = AllItems.SCHEMATIC.asStack();
        stack.set(AllDataComponents.SCHEMATIC_DEPLOYED, true);
        stack.set(AllDataComponents.SCHEMATIC_OWNER, "gametest");
        stack.set(AllDataComponents.SCHEMATIC_FILE, saved.getString("file"));
        stack.set(AllDataComponents.SCHEMATIC_ANCHOR, BlockPos.containing(middle.x + shift.x - arm.x + 0.5, middle.y + shift.y - arm.y + 0.5, middle.z + shift.z - arm.z + 0.5));
        stack.set(AllDataComponents.SCHEMATIC_ROTATION, rotation);
        stack.set(AllDataComponents.SCHEMATIC_MIRROR, mirror);
        new SchematicPlacePacket(stack).handle(creative(level));
    }

    private static ServerPlayer creative(final ServerLevel level) {
        final FakePlayer player = new FakePlayer(level, new GameProfile(UUID.nameUUIDFromBytes("aeroswashplate gametest".getBytes()), "gametest"));
        player.setGameMode(GameType.CREATIVE);
        return player;
    }

    // ------------------------------------------------------------------------------------------------------------
    // Create Aeronautics: Toolgun

    private static final String TOOLGUN = "com.enxv.aeronauticsstructuretool.";

    static Object captureWithToolgun(final ServerLevel level, final ServerSubLevel craft) {
        return call(TOOLGUN + "blueprint.capture.NativeBlueprintCaptureService", "captureById", null, level, craft.getUniqueId(), "gametest", 0.5);
    }

    private static CompoundTag saveWithToolgun(final ServerLevel level, final ServerSubLevel craft) {
        final Object archive = captureWithToolgun(level, craft);
        final CompoundTag saved = new CompoundTag();
        saved.putString("name", (String) call(archive.getClass().getName(), "fileName", archive));
        saved.putByteArray("bytes", (byte[]) call(archive.getClass().getName(), "fileContents", archive));
        // the gun holds a craft by the middle block of its plot
        final BlockPos center = craft.getPlot().getCenterBlock();
        final Vector3d held = craft.logicalPose().transformPosition(new Vector3d(center.getX(), center.getY(), center.getZ())).sub(craft.logicalPose().position());
        saved.put("held", vector(held.x, held.y, held.z));
        return saved;
    }

    private static void placeWithToolgun(final ServerLevel level, final CompoundTag saved, final Vector3d middle, final Vec3 shift, final int turns, final int percent) {
        // (0.9 blocks above where it points)
        final Vector3d from = vector(saved.getList("held", Tag.TAG_DOUBLE)).mul(percent / 100.0).rotateY(Math.toRadians(90.0 * turns)).add(middle);
        final Vec3 at = new Vec3(from.x + shift.x, from.y + shift.y - 0.9, from.z + shift.z);
        call(TOOLGUN + "blueprint.placement.NativeBlueprintPlacementService", "place", null, level, BlockPos.containing(at), Direction.UP, saved.getString("name"),
                saved.getByteArray("bytes"), at.x, at.y, at.z, 90 * Math.floorMod(turns, 4), percent, 0, 0, 0,
                Enum.valueOf(type(TOOLGUN + "PlacementSnapMode").asSubclass(Enum.class), "HIT"), null,
                call(TOOLGUN + "blueprint.placement.BlueprintVerticalPlacement", "unchanged", null), null, null);
    }

    // ------------------------------------------------------------------------------------------------------------
    // Sable Photomancy

    private static final String PHOTOMANCY = "dev.rew1nd.sableschematicapi.";

    private static CompoundTag savePhotomancy(final ServerLevel level, final ServerSubLevel craft, final Collection<ServerSubLevel> parts) {
        final Vector3dc middle = craft.logicalPose().position();
        final Object saved = call(PHOTOMANCY + "blueprint.SableBlueprintExporter", "exportSelected", null, level, new Vec3(middle.x(), middle.y(), middle.z()),
                parts.stream().map(SubLevel::getUniqueId).toList());
        return ((CompoundTag) call(PHOTOMANCY + "blueprint.SableBlueprint", "save", saved)).copy();
    }

    private static void placePhotomancy(final ServerLevel level, final CompoundTag saved, final Vec3 shift, final int turns) {
        final Object blueprint = call(PHOTOMANCY + "blueprint.SableBlueprint", "load", null, saved.copy());
        final Object origin = call(PHOTOMANCY + "blueprint.SableBlueprint", "origin", blueprint);
        final Vector3d from = new Vector3d((Vector3dc) origin);
        if (turns == 0) {
            call(PHOTOMANCY + "blueprint.SableBlueprintPlacer", "place", null, level, blueprint, new Vec3(from.x + shift.x, from.y + shift.y, from.z + shift.z));
            return;
        }
        // about the middle of its largest part, that is where a blueprint has its origin
        final Object plan = call(PHOTOMANCY + "survival.BlueprintPlacementPlan", "forPose", null, blueprint, from.x + shift.x, from.y + shift.y, from.z + shift.z, 90.0 * turns);
        call(PHOTOMANCY + "blueprint.SableBlueprintPlacer", "place", null, level, blueprint, plan);
    }

    private static Object planOf(final Object blueprint, final Vec3 shift, final int turns) {
        final Vector3d from = new Vector3d((Vector3dc) call(PHOTOMANCY + "blueprint.SableBlueprint", "origin", blueprint));
        return call(PHOTOMANCY + "survival.BlueprintPlacementPlan", "forPose", null, blueprint, from.x + shift.x, from.y + shift.y, from.z + shift.z, 90.0 * turns);
    }

    /**
     * The projector of Photomancy sets the whole craft at once, and then holds every one of its bodies in the world until the picture is
     * developed.
     *
     * @return lets go of them
     */
    static Runnable projector(final ServerLevel level, final CompoundTag saved, final Vec3 shift, final int turns) {
        final Object blueprint = call(PHOTOMANCY + "blueprint.SableBlueprint", "load", null, saved.copy());
        final Object result = call(PHOTOMANCY + "blueprint.SableBlueprintPlacer", "place", null, level, blueprint, planOf(blueprint, shift, turns));
        final PhysicsPipeline pipeline = ((ServerSubLevelContainer) SubLevelContainer.getContainer(level)).physicsSystem().getPipeline();
        final List<PhysicsConstraintHandle> held = new ArrayList<>();
        for (final Object id : ((Map<?, ?>) call(result.getClass().getName(), "subLevelUuidMap", result)).values()) {
            final ServerSubLevel body = (ServerSubLevel) SubLevelContainer.getContainer(level).getSubLevel((UUID) id);
            if (!body.getMassTracker().isInvalid()) {
                pipeline.resetVelocity(body);
                held.add(pipeline.addConstraint(null, body, new FixedConstraintConfiguration(body.logicalPose().position(), body.logicalPose().rotationPoint(), body.logicalPose().orientation())));
            }
        }
        return () -> held.forEach(PhysicsConstraintHandle::remove);
    }

    // ------------------------------------------------------------------------------------------------------------
    // what the tools ask for in survival

    /**
     * @param saved from {@link #save}
     * @return how many of which items the tool wants for it, {@code null} if it does not tell
     */
    static @Nullable Map<String, Long> cost(final Way way, final ServerLevel level, final CompoundTag saved) {
        final Map<String, Long> cost = new TreeMap<>();
        switch (way) {
            case TOOLGUN -> {
                final CompoundTag root = (CompoundTag) call(TOOLGUN + "blueprint.codec.BlueprintArchiveCodec", "decode", null, (Object) saved.getByteArray("bytes"));
                final Object summary = call(TOOLGUN + "BlueprintMaterialSummary", "fromTag", null, root.getCompound("AST_MaterialSummary"));
                for (final String counts : List.of("blockCounts", "itemCounts")) {
                    ((Map<?, ?>) call(TOOLGUN + "BlueprintMaterialSummary", counts, summary)).forEach((item, count) -> cost.merge((String) item, (Long) count, Long::sum));
                }
            }
            case PHOTOMANCY -> {
                final Object blueprint = call(PHOTOMANCY + "blueprint.SableBlueprint", "load", null, saved.copy());
                final String type = PHOTOMANCY + "survival.filmprinter.BlueprintMaterialQuoteCompiler";
                final Object compiler;
                try {
                    compiler = type(type).getConstructors()[0].newInstance(level, BlockPos.ZERO, blueprint);
                } catch (final ReflectiveOperationException e) {
                    throw new IllegalStateException("the other mod has changed", e);
                }
                call(type, "step", compiler, 1_000_000);
                final Object quote = call(type, "result", compiler);
                final Object issue = call(quote.getClass().getName(), "issue", quote);
                if (((Optional<?>) issue).isPresent()) {
                    throw new IllegalStateException("the tool does not want to make this copy: " + issue);
                }
                for (final Object line : (List<?>) call(quote.getClass().getName(), "lines", quote)) {
                    final ItemStack stack = (ItemStack) call(line.getClass().getName(), "stack", line);
                    cost.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), (long) stack.getCount(), Long::sum);
                }
            }
            default -> {
                return null;
            }
        }
        return cost;
    }

    // ------------------------------------------------------------------------------------------------------------
    // one body alone

    private static void placeBody(final ServerLevel level, final CompoundTag saved, final Vector3d middle, final Vec3 shift, final int turns, final boolean right) {
        final Pose3d pose = new Pose3d(new Vector3d(middle).add(shift.x, shift.y, shift.z), new Quaterniond().rotationY(Math.toRadians(90.0 * turns)), new Vector3d(0), new Vector3d(1));
        final ServerSubLevel copy = (ServerSubLevel) SubLevelContainer.getContainer(level).allocateNewSubLevel(pose);
        final CompoundTag plot = saved.copy();
        if (right) {
            final CompoundTag chunks = plot.getCompound("chunks");
            for (final String key : chunks.getAllKeys()) {
                final ChunkPos chunk = copy.getPlot().toGlobal(new ChunkPos(Long.parseLong(key)));
                for (final Tag element : chunks.getCompound(key).getList("block_entities", Tag.TAG_COMPOUND)) {
                    final CompoundTag blockEntity = (CompoundTag) element;
                    blockEntity.putInt("x", chunk.getMinBlockX() + (blockEntity.getInt("x") & 15));
                    blockEntity.putInt("z", chunk.getMinBlockZ() + (blockEntity.getInt("z") & 15));
                    // (that much a tool has to know about Create: shafts that are driven by the ones of the original break)
                    List.of("Network", "Source", "Speed").forEach(blockEntity::remove);
                }
            }
        }
        copy.getPlot().load(plot);
        copy.updateLastPose();
    }

    // ------------------------------------------------------------------------------------------------------------
    // reflection

    static Class<?> type(final String name) {
        try {
            return Class.forName(name);
        } catch (final ClassNotFoundException e) {
            throw new IllegalStateException("the other mod has changed: no " + name, e);
        }
    }

    /**
     * Calls a public method by its name and the number of its parameters (and what fits them).
     */
    static Object call(final String type, final String method, final Object on, final Object... arguments) {
        for (final Method candidate : type(type).getMethods()) {
            if (candidate.getName().equals(method) && candidate.getParameterCount() == arguments.length && fits(candidate, arguments)) {
                try {
                    return candidate.invoke(on, arguments);
                } catch (final InvocationTargetException e) {
                    throw new IllegalStateException(type + "." + method + " failed: " + e.getCause(), e.getCause());
                } catch (final IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            }
        }
        throw new IllegalStateException("the other mod has changed: no " + method + " in " + type);
    }

    private static boolean fits(final Method method, final Object[] arguments) {
        final Class<?>[] types = method.getParameterTypes();
        for (int i = 0; i < types.length; i++) {
            if (arguments[i] == null ? types[i].isPrimitive() : !types[i].isPrimitive() && !types[i].isInstance(arguments[i])) {
                return false;
            }
            if (types[i].isPrimitive() && (types[i] == double.class) != (arguments[i] instanceof Double)) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------------------------------------------------
    // what belongs to what

    /**
     * One of the crafts of a test: the original or a copy.
     */
    static class Craft {
        final String name;
        final Helicopter heli;
        Helicopter.Watch watch;
        Census census;

        Craft(final String name, final Helicopter heli) {
            this.name = name;
            this.heli = heli;
        }

        /**
         * @return pitch of the blades, as their links hold them, the lowest and the highest [deg]
         */
        double[] pitch() {
            double low = Double.POSITIVE_INFINITY;
            double high = Double.NEGATIVE_INFINITY;
            for (final RotorMountBlockEntity mount : this.heli.mounts) {
                if (mount.getHub() == null) {
                    continue;
                }
                for (final BladeHinge hinge : mount.getHub().getHinges()) {
                    final double angle = Math.abs(Math.toDegrees(hinge.angle()));
                    low = Math.min(low, angle);
                    high = Math.max(high, angle);
                }
            }
            return new double[]{low, high};
        }

        Census count() {
            this.census = Copies.census(this.heli.craft);
            return this.census;
        }

        @Override
        public String toString() {
            final double[] pitch = this.pitch();
            return this.name + ": " + this.census + String.format(Locale.ROOT, ", blades at %.1f to %.1f°", pitch[0], pitch[1]);
        }
    }

    static Set<UUID> all(final ServerLevel level) {
        final Set<UUID> ids = new HashSet<>();
        for (final SubLevel subLevel : SubLevelContainer.getContainer(level).getAllSubLevels()) {
            if (!subLevel.isRemoved()) {
                ids.add(subLevel.getUniqueId());
            }
        }
        return ids;
    }

    /**
     * @return the items the test has dropped so far
     */
    static List<ItemStack> lying(final GameTestHelper helper) {
        return Dropped.items(helper.getLevel()).stream().map(ItemEntity::getItem).toList();
    }

    static int lying(final GameTestHelper helper, final ItemLike item) {
        return lying(helper).stream().filter(stack -> stack.is(item.asItem())).mapToInt(ItemStack::getCount).sum();
    }

    /**
     * @return the bodies that were not there before
     */
    static List<ServerSubLevel> since(final ServerLevel level, final Set<UUID> before) {
        final List<ServerSubLevel> found = new ArrayList<>();
        for (final SubLevel subLevel : SubLevelContainer.getContainer(level).getAllSubLevels()) {
            if (!subLevel.isRemoved() && subLevel instanceof final ServerSubLevel server && !before.contains(subLevel.getUniqueId())) {
                found.add(server);
            }
        }
        return found;
    }

    static List<BlockEntity> on(final ServerSubLevel body) {
        final List<BlockEntity> found = new ArrayList<>();
        for (final PlotChunkHolder holder : body.getPlot().getLoadedChunks()) {
            for (final BlockEntity blockEntity : holder.getChunk().getBlockEntities().values()) {
                if (!blockEntity.isRemoved()) {
                    found.add(blockEntity);
                }
            }
        }
        return found;
    }

    /**
     * @return what stands in a box of the world itself, not on a body
     */
    static List<BlockEntity> standing(final ServerLevel level, final BlockPos from, final BlockPos to) {
        final List<BlockEntity> found = new ArrayList<>();
        for (final BlockPos pos : BlockPos.betweenClosed(from, to)) {
            if (level.getBlockEntity(pos) instanceof final BlockEntity blockEntity) {
                found.add(blockEntity);
            }
        }
        return found;
    }

    /**
     * @return a craft and all that hangs on it: the hubs of its rotors, their blades, and what its analog bearings turn
     */
    static List<ServerSubLevel> parts(final ServerSubLevel craft) {
        final SubLevelContainer container = SubLevelContainer.getContainer(craft.getLevel());
        final Map<UUID, ServerSubLevel> parts = new LinkedHashMap<>();
        final Deque<UUID> next = new ArrayDeque<>(List.of(craft.getUniqueId()));
        while (!next.isEmpty()) {
            final UUID id = next.poll();
            if (parts.containsKey(id) || !(container.getSubLevel(id) instanceof final ServerSubLevel body) || body.isRemoved()) {
                continue;
            }
            parts.put(id, body);
            for (final BlockEntity blockEntity : on(body)) {
                if (blockEntity instanceof final SwivelBearingBlockEntity bearing && bearing.getSubLevelID() != null) {
                    next.add(bearing.getSubLevelID());
                } else if (blockEntity instanceof final RotorMountHubBlockEntity hub) {
                    hub.getHinges().forEach(hinge -> next.add(hinge.blade()));
                }
            }
        }
        return List.copyOf(parts.values());
    }

    /**
     * Where the links and the blades of a craft go to. Everything should go to the craft itself.
     */
    static final class Census {
        /** the craft, what its analog bearings turn, its hubs and the blades that hang on them */
        final Set<UUID> bodies = new LinkedHashSet<>();
        final List<LinkConnectorBlockEntity> connectors = new ArrayList<>();
        int hubs;
        int blades;
        /** blades that a hub of the craft holds, but that are not there or stand somewhere else [blocks from the hub] */
        int lost;
        int links;
        /** links that end on this craft, on another one, and nowhere */
        int own;
        int foreign;
        int loose;
        /** the longest of the links, against what it should be [blocks] */
        double stretch;

        private Census() {
        }

        boolean whole(final int wantedBlades) {
            return this.whole(wantedBlades, wantedBlades);
        }

        /**
         * @param wantedLinks a link between two connectors counts at both of them
         */
        boolean whole(final int wantedBlades, final int wantedLinks) {
            return this.hubs == 2 && this.blades == wantedBlades && this.lost == 0 && this.links == wantedLinks && this.own == this.links;
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "%d hubs, %d blades (%d lost), %d links: %d to its own rings, %d to another craft, %d to nothing, off their length by %.2f",
                    this.hubs, this.blades, this.lost, this.links, this.own, this.foreign, this.loose, this.stretch);
        }
    }

    static Census census(final ServerSubLevel craft) {
        final Census census = new Census();
        census.bodies.add(craft.getUniqueId());
        return census(census, craft.getLevel(), on(craft));
    }

    /**
     * Of a craft that stands in the world as blocks, with its rotors assembled or not.
     *
     * @param hull from {@link #standing}
     */
    static Census census(final ServerLevel level, final List<BlockEntity> hull) {
        return census(new Census(), level, new ArrayList<>(hull));
    }

    private static Census census(final Census census, final ServerLevel level, final List<BlockEntity> hull) {
        final SubLevelContainer container = SubLevelContainer.getContainer(level);
        final List<ServerSubLevel> bodies = new ArrayList<>();
        for (final BlockEntity blockEntity : List.copyOf(hull)) {
            if (blockEntity instanceof final AnalogBearingBlockEntity bearing && bearing.getSubLevelID() != null
                    && container.getSubLevel(bearing.getSubLevelID()) instanceof final ServerSubLevel load && census.bodies.add(load.getUniqueId())) {
                hull.addAll(on(load));
            }
        }
        for (final BlockEntity blockEntity : hull) {
            if (!(blockEntity instanceof final RotorMountBlockEntity mount) || !mount.isAssembled()) {
                continue;
            }
            final RotorMountHubBlockEntity hub = mount.getHub();
            if (hub == null || !(Sable.HELPER.getContaining(hub) instanceof final ServerSubLevel rotor)) {
                continue;
            }
            census.hubs++;
            census.bodies.add(rotor.getUniqueId());
            bodies.add(rotor);
            for (final BladeHinge hinge : hub.getHinges()) {
                if (!(container.getSubLevel(hinge.blade()) instanceof final ServerSubLevel blade) || blade.isRemoved()) {
                    census.lost++;
                    continue;
                }
                census.blades++;
                if (!census.bodies.add(blade.getUniqueId())) {
                    census.lost++;
                }
                bodies.add(blade);
                if (rotor.logicalPose().transformPosition(hinge.rotorAnchor()).distance(blade.logicalPose().transformPosition(hinge.bladeAnchor())) > 0.2) {
                    census.lost++;
                }
            }
        }
        final List<BlockEntity> all = new ArrayList<>(hull);
        bodies.forEach(body -> all.addAll(on(body)));
        for (final BlockEntity blockEntity : all) {
            if (!(blockEntity instanceof final LinkConnectorBlockEntity connector)) {
                continue;
            }
            census.connectors.add(connector);
            for (final Link link : connector.getLinks()) {
                census.links++;
                final BlockEntity other = connector.resolve(link);
                if (other == null) {
                    census.loose++;
                    continue;
                }
                final SubLevel at = Sable.HELPER.getContaining(other);
                if (at != null ? census.bodies.contains(at.getUniqueId()) : hull.contains(other)) {
                    census.own++;
                } else {
                    census.foreign++;
                }
                final Vector3d a = LinkManager.connectorWorld(connector, false);
                final Vector3d b = LinkManager.otherEndWorld(connector, link, false);
                if (a != null && b != null) {
                    census.stretch = Math.max(census.stretch, Math.abs(a.distance(b) - link.length()));
                }
            }
        }
        return census;
    }
}
