package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.AllDataComponents;
import com.simibubi.create.content.schematics.SchematicExport;
import com.simibubi.create.content.schematics.SchematicItem;
import com.simibubi.create.content.schematics.packet.SchematicPlacePacket;
import com.simibubi.create.foundation.utility.CreatePaths;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Part of the client check: a craft is copied with the schematic and quill of Create. As for a player it is the client that saves it, from what
 * it knows of the blocks. The hologram of the craft before and after it was assembled, then the copy beside the original, each with signals
 * of its own: the links of each go to its own rings. With the mod Sable Photomancy it is a blueprint of that mod that is placed beside the
 * original.
 */
final class CopyVisuals {
    /**
     * The chunks take a while until they tick, and a craft is assembled only then (with many other mods they take longer)
     */
    private static final int WAIT = Integer.getInteger("aeroswashplate.visualCheck.wait", 60);
    private static final int LAST = 300;
    static final int END = WAIT + LAST;
    private static final int APART = 15;
    private static final BlockPos GROUND = new BlockPos(-60, 100, 480);
    private static final String OWNER = "gametest";

    private static Copies.Craft original;
    private static Copies.Craft copy;
    private static ItemStack schematic = ItemStack.EMPTY;

    private CopyVisuals() {
    }

    static void tick(final ServerLevel level, final ServerPlayer player, final int time) {
        final int t = time == 0 ? 0 : Math.max(1, time - WAIT);
        switch (t) {
            case 0 -> {
                for (final BlockPos pos : BlockPos.betweenClosed(GROUND.offset(-10, -1, -10), GROUND.offset(APART + 10, -1, 10))) {
                    level.setBlock(pos, Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                }
                original = raft(level, "original", GROUND);
                original.heli.build();
            }
            case 20 -> save("copy_standing.nbt", GROUND.offset(-7, 0, -7), GROUND.offset(7, 10, 7));
            case 24 -> hologram(level, player, "copy_standing.nbt", GROUND.offset(-7, 0, -7));
            case 50 -> VisualCheck.shot("k1_hologram_standing");
            case 52 -> {
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                original.heli.assemble();
            }
            case 58 -> {
                original.heli.find().tune(41);
                original.heli.motor(16);
            }
            case 70 -> original.heli.control(6, 0, 0, 0, 0, 0);
            case 110 -> {
                final BlockPos[] box = Copies.box(original.heli.parts());
                save("copy_assembled.nbt", box[0], box[1]);
            }
            case 114 -> hologram(level, player, "copy_assembled.nbt", Copies.box(original.heli.parts())[0]);
            case 140 -> VisualCheck.shot("k2_hologram_assembled");
            case 142 -> {
                if (Copies.Way.PHOTOMANCY.isThere()) {
                    Copies.copy(Copies.Way.PHOTOMANCY, level, original.heli.craft, original.heli.parts()).place(new Vec3(APART, 0, 0), 0);
                } else {
                    new SchematicPlacePacket(schematic).handle(player);
                }
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                player.setGameMode(GameType.SPECTATOR);
            }
            case 150 -> {
                copy = raft(level, "copy", GROUND.offset(APART, 0, 0));
                copy.heli.find();
                original.heli.control(0, 0, 0, 0, 0, 0);
                copy.heli.control(12, 8, 0, 0, 0, 0);
            }
            case 200 -> {
                report(original);
                report(copy);
                VisualCheck.shot("k3_copy_beside_original");
            }
            case 225 -> VisualCheck.shot("k4_copy_head");
            case 250 -> VisualCheck.shot("k5_original_head");
            case 252 -> original.heli.remove();
            case 290 -> {
                report(copy);
                VisualCheck.shot("k6_copy_alone");
            }
            case LAST -> {
                copy.heli.remove();
                return;
            }
            default -> {
            }
        }
        if (t > 202 && t <= 226) {
            head(level, player, APART);
        } else if (t > 226 && t <= 251) {
            head(level, player, 0);
        } else {
            VisualCheck.watch(level, player, new Vector3d(GROUND.getX() + 0.5 + APART / 2.0, GROUND.getY() + 3.5, GROUND.getZ() + 0.5), 0.0, 5.0, 17.0);
        }
    }

    private static void head(final ServerLevel level, final ServerPlayer player, final int x) {
        VisualCheck.watch(level, player, new Vector3d(GROUND.getX() + 0.5 + x, GROUND.getY() + 4.2, GROUND.getZ() + 0.5), 1.6, 0.9, 4.2);
    }

    private static Copies.Craft raft(final ServerLevel level, final String name, final BlockPos ground) {
        final Helicopter heli = new Helicopter(level, ground, 4, false);
        heli.raft = true;
        return new Copies.Craft(name, heli);
    }

    /**
     * What the quill does when the player gives the schematic a name, then the upload to the server.
     */
    private static void save(final String file, final BlockPos from, final BlockPos to) {
        final Minecraft minecraft = Minecraft.getInstance();
        minecraft.execute(() -> {
            final boolean saved = SchematicExport.saveSchematic(CreatePaths.SCHEMATICS_DIR, file, true, minecraft.level, from, to) != null;
            AeroSwashplate.LOGGER.info("[visual] schematic {} from {} to {}: {}", file, from.toShortString(), to.toShortString(), saved);
            final Path uploaded = CreatePaths.UPLOADED_SCHEMATICS_DIR.resolve(OWNER);
            try {
                Files.createDirectories(uploaded);
                Files.copy(CreatePaths.SCHEMATICS_DIR.resolve(file), uploaded.resolve(file), StandardCopyOption.REPLACE_EXISTING);
            } catch (final IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    /**
     * The player holds the schematic, which has its place beside the original already.
     */
    private static void hologram(final ServerLevel level, final ServerPlayer player, final String file, final BlockPos from) {
        // (a spectator does not see it)
        player.setGameMode(GameType.CREATIVE);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        // (an earlier scene may have left the server with another slot than the client)
        player.connection.send(new ClientboundSetCarriedItemPacket(player.getInventory().selected));
        schematic = SchematicItem.create(level, file, OWNER);
        schematic.set(AllDataComponents.SCHEMATIC_DEPLOYED, true);
        schematic.set(AllDataComponents.SCHEMATIC_ANCHOR, from.offset(APART, 0, 0));
        player.setItemInHand(InteractionHand.MAIN_HAND, schematic.copy());
    }

    private static void report(final Copies.Craft craft) {
        craft.count();
        AeroSwashplate.LOGGER.info("[visual] {}, {} rpm", craft, craft.heli.mounts.stream().map(mount -> Math.round(mount.getRotorRpm() * 10.0) / 10.0).toList());
    }
}
