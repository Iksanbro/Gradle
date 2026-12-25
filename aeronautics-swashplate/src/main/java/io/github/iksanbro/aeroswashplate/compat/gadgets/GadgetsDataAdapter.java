package io.github.iksanbro.aeroswashplate.compat.gadgets;

import com.rieno.gadgetsandgizmos.lib.discovery.ControllerDiscoveryKind;
import com.rieno.gadgetsandgizmos.lib.discovery.ControllerDiscoveryRegistry;
import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;
import com.rieno.gadgetsandgizmos.lib.probe.BlockEntityDataAdapter;
import com.rieno.gadgetsandgizmos.lib.probe.BlockEntityDataAdapterRegistry;
import com.rieno.gadgetsandgizmos.lib.probe.BlockEntityDataPort;
import io.github.iksanbro.aeroswashplate.compat.MechanismValues;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import java.util.List;
import java.util.Map;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * What the graphs of Create Aeronautics: Gadgets &amp; Gizmos can read and set on the blocks of this mod with their nodes for the
 * data of a block, see {@link MechanismValues}.
 */
public final class GadgetsDataAdapter implements BlockEntityDataAdapter<BlockEntity> {
    /**
     * A graph that sets a value holds it, whichever node or computer it was
     */
    private static final String SOURCE = GadgetsChannels.MOD_ID + ":data";

    private GadgetsDataAdapter() {
    }

    public static void register() {
        BlockEntityDataAdapterRegistry.register(100, new GadgetsDataAdapter());
        // what the portable controllers can be linked to (the kind is only the name it is listed under)
        for (final var block : List.of(AeroRegistry.SWASHPLATE, AeroRegistry.UPPER_RING, AeroRegistry.REPEATER_RING, AeroRegistry.COMPACT_ANALOG_BEARING)) {
            ControllerDiscoveryRegistry.register(block.getId(), ControllerDiscoveryKind.BEARING);
        }
    }

    @Override
    public Class<BlockEntity> targetType() {
        return BlockEntity.class;
    }

    @Override
    public boolean supports(final BlockEntity target) {
        return target != null && !MechanismValues.of(target).isEmpty();
    }

    /**
     * The blocks can still be controlled directly, too
     */
    @Override
    public boolean isSupplemental() {
        return true;
    }

    @Override
    public List<BlockEntityDataPort> ports(final BlockEntity target) {
        return MechanismValues.of(target).values().stream()
                .map(value -> value.isSettable() ? BlockEntityDataPort.readWrite(value.id(), "number")
                        : BlockEntityDataPort.readable(value.id(), "number"))
                .toList();
    }

    /**
     * (a ring that was turned has its inputs on other faces)
     */
    @Override
    public long schemaRevision(final BlockEntity target) {
        return MechanismValues.of(target).keySet().hashCode();
    }

    @Override
    public GraphValue read(final BlockEntity target, final String port) {
        final MechanismValues.Value value = MechanismValues.of(target).get(port);
        return value != null ? GraphValue.number(value.get()) : null;
    }

    @Override
    public boolean write(final BlockEntity target, final String port, final GraphValue value) {
        final MechanismValues.Value found = MechanismValues.of(target).get(port);
        if (found == null || !found.isSettable() || target.isRemoved() || target.getLevel() == null || target.getLevel().isClientSide) {
            return false;
        }
        found.set(SOURCE, value.asNumber());
        return true;
    }

    @Override
    public boolean writeAll(final BlockEntity target, final Map<String, GraphValue> values) {
        boolean known = false;
        for (final Map.Entry<String, GraphValue> entry : values.entrySet()) {
            known |= this.write(target, entry.getKey(), entry.getValue());
        }
        return known;
    }
}
