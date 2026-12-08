package io.github.iksanbro.aeroswashplate.content.linkage;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A connector belongs to the block it sits on and to nothing else: when blocks are gathered into a structure, nothing
 * passes through a connector to a block next to it (glue, sails sticking to everything around them, diagonal
 * neighbours). A connector in the corner between two blades so never joins them.
 */
public final class ConnectorAttachment {
    private ConnectorAttachment() {
    }

    /**
     * @return whether gathering may go from {@code from} to its neighbour {@code to} as far as connectors are concerned
     */
    public static boolean mayJoin(final BlockGetter level, final BlockPos from, final BlockPos to) {
        return !separates(level, from, to) && !separates(level, to, from);
    }

    /**
     * @return whether {@code connectorPos} holds a connector that does not sit on {@code other}
     */
    private static boolean separates(final BlockGetter level, final BlockPos connectorPos, final BlockPos other) {
        final BlockState state = level.getBlockState(connectorPos);
        if (!(state.getBlock() instanceof LinkConnectorBlock)) {
            return false;
        }
        return !connectorPos.relative(state.getValue(LinkConnectorBlock.FACING).getOpposite()).equals(other);
    }
}
