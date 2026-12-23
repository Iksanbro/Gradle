package io.github.iksanbro.aeroswashplate.client;

import com.simibubi.create.content.kinetics.base.OrientedRotatingVisual;
import com.simibubi.create.content.kinetics.base.RotatingInstance;
import com.simibubi.create.foundation.render.AllInstanceTypes;
import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.model.Models;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import dev.simulated_team.simulated.index.SimPartialModels;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlockEntity;
import net.minecraft.core.Direction;

import java.util.function.Consumer;

/**
 * The two ends of the shaft through an analog bearing, drawn by Flywheel. Like Simulated's swivel bearing without its cogwheel.
 */
public class AnalogBearingVisual extends OrientedRotatingVisual<AnalogBearingBlockEntity> {
    private final RotatingInstance top;

    public AnalogBearingVisual(final VisualizationContext context, final AnalogBearingBlockEntity bearing, final float partialTick) {
        super(context, bearing, partialTick, Direction.SOUTH, bearing.getBlockState().getValue(SwivelBearingBlock.FACING).getOpposite(),
                Models.partial(SimPartialModels.SHAFT_SIXTEENTH));
        this.top = this.instancerProvider().instancer(AllInstanceTypes.ROTATING, Models.partial(SimPartialModels.SHAFT_SIXTEENTH))
                .createInstance()
                .rotateToFace(Direction.SOUTH, bearing.getBlockState().getValue(SwivelBearingBlock.FACING))
                .setup(bearing)
                .setPosition(this.getVisualPosition());
        this.top.setVisible(!bearing.isAssembled());
        this.top.setChanged();
    }

    @Override
    public void update(final float partialTick) {
        super.update(partialTick);
        // (once it is assembled the plate block has this end of the shaft)
        this.top.setVisible(!this.blockEntity.isAssembled());
        this.top.setup(this.blockEntity).setChanged();
    }

    @Override
    public void updateLight(final float partialTick) {
        super.updateLight(partialTick);
        this.relight(this.top);
    }

    @Override
    protected void _delete() {
        super._delete();
        this.top.delete();
    }

    @Override
    public void collectCrumblingInstances(final Consumer<Instance> consumer) {
        super.collectCrumblingInstances(consumer);
        consumer.accept(this.top);
    }
}
