package io.github.iksanbro.aeroswashplate.content.mount;

import com.simibubi.create.content.contraptions.AssemblyException;
import dev.simulated_team.simulated.util.assembly.SimAssemblyContraption;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Set;

/**
 * Simulated's block gathering for the blades of a rotor mount: the mount and the shafts on both ends of its axis stay in
 * place, everything attached to its sides is moved, and every side is a blade of its own.
 *
 * <p>Blades can hang together, because one piece of glue covers the whole rotor or because wide blades touch at the
 * root. One body on a single hinge would be no rotor, so they are taken apart: every side keeps the blocks that lie on
 * it.</p>
 */
final class BladeAssemblyContraption extends SimAssemblyContraption {
    private final Level level;
    private final Direction.Axis axis;
    private final Direction side;

    /** The sides that have a blade, if they have to be taken apart. */
    private final Set<Direction> apart;

    private BladeAssemblyContraption(final Level level, final BlockPos mount, final Direction.Axis axis, final Direction side,
                                     final Set<Direction> apart) {
        super(mount, true);
        this.level = level;
        this.axis = axis;
        this.side = side;
        this.apart = apart;
    }

    /**
     * Gathers the blade on one side of a mount.
     *
     * @param axis   the axis the rotor turns about
     * @param blades the sides of the mount that have a blade
     */
    static BladeAssemblyContraption gather(final Level level, final BlockPos mount, final Direction.Axis axis, final Direction side,
                                           final Set<Direction> blades) throws AssemblyException {
        final BladeAssemblyContraption attached = new BladeAssemblyContraption(level, mount, axis, side, Set.of());
        attached.searchMovedStructure(level, mount.relative(side));
        if (blades.stream().noneMatch(other -> other != side && attached.getBlocks().contains(mount.relative(other)))) {
            return attached;
        }
        final BladeAssemblyContraption own = new BladeAssemblyContraption(level, mount, axis, side, blades);
        own.searchMovedStructure(level, mount.relative(side));
        return own;
    }

    @Override
    protected boolean isAnchoringBlockAt(final BlockPos pos) {
        return super.isAnchoringBlockAt(pos) || pos.equals(this.anchor.relative(this.axis, 1)) || pos.equals(this.anchor.relative(this.axis, -1))
                || !this.apart.isEmpty() && !this.isOnSide(pos);
    }

    /**
     * @return whether a block lies on this side of the rotor, nearer to its blade than to the others
     */
    private boolean isOnSide(final BlockPos pos) {
        final BlockState state = this.level.getBlockState(pos);
        if (state.getBlock() instanceof LinkConnectorBlock) {
            // a connector goes where the block goes that it sits on
            return this.isOnSide(pos.relative(state.getValue(LinkConnectorBlock.FACING).getOpposite()));
        }
        final int out = this.reach(pos, this.side);
        if (out <= 0) {
            return false;
        }
        for (final Direction other : this.apart) {
            if (other != this.side) {
                final int beside = this.reach(pos, other);
                if (beside > out || beside == out && !this.leansTo(pos, other)) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * @return how far a block lies out from the mount in the direction of a blade
     */
    private int reach(final BlockPos pos, final Direction blade) {
        return (pos.getX() - this.anchor.getX()) * blade.getStepX() + (pos.getY() - this.anchor.getY()) * blade.getStepY()
                + (pos.getZ() - this.anchor.getZ()) * blade.getStepZ();
    }

    /**
     * Decides about a block right between two blades: it belongs to the one it has more neighbours in, and if they are
     * even, to the one it lies clockwise of, so that a full disk falls into equal blades.
     *
     * @return whether the block belongs to this blade and not to the other
     */
    private boolean leansTo(final BlockPos pos, final Direction other) {
        final int own = this.filled(pos.relative(other.getOpposite())) + this.filled(pos.relative(this.side));
        final int foreign = this.filled(pos.relative(this.side.getOpposite())) + this.filled(pos.relative(other));
        return own != foreign ? own > foreign : this.side.getClockWise(this.axis) == other;
    }

    private int filled(final BlockPos pos) {
        return this.level.getBlockState(pos).isAir() ? 0 : 1;
    }
}
