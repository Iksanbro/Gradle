package io.github.iksanbro.aeroswashplate.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import dev.simulated_team.simulated.index.SimPartialModels;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlock;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogTravel;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkClientHelper;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

/**
 * What moves on an analog bearing: the ends of the shaft, the gauges on the two faces that take a signal, and the pointer on
 * the plate, which tells the angle against the mark on the casing (the rest is in the block models, see
 * {@code tools/bearing_models.py}).
 */
public class AnalogBearingRenderer extends KineticBlockEntityRenderer<AnalogBearingBlockEntity> {
    private static final double PX = 1.0 / 16.0;
    private static final int WHITE = 0xFFFFFFFF;
    /**
     * Just in front of the empty gauge of the block model [px]
     */
    private static final double GAUGE_DEPTH = 0.33;
    /**
     * The gauge: from here up [px]
     */
    private static final double GAUGE_BOTTOM = 1.0;
    private static final double GAUGE_HEIGHT = 10.0;

    public AnalogBearingRenderer(final BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected void renderSafe(final AnalogBearingBlockEntity bearing, final float partialTicks, final PoseStack poseStack,
                              final MultiBufferSource buffers, final int light, final int overlay) {
        super.renderSafe(bearing, partialTicks, poseStack, buffers, light, overlay);
        final BlockState state = bearing.getBlockState();
        final Direction facing = state.getValue(SwivelBearingBlock.FACING);
        if (!bearing.isAssembled() && !VisualizationManager.supportsVisualization(bearing.getLevel())) {
            // (once it is assembled the plate block has this end of the shaft)
            renderRotatingBuffer(bearing, CachedBuffers.partialFacing(SimPartialModels.SHAFT_SIXTEENTH, state, facing), poseStack,
                    buffers.getBuffer(RenderType.solid()), light);
        }

        final VertexConsumer consumer = buffers.getBuffer(BoxDrawer.RENDER_TYPE);
        final PoseStack.Pose pose = poseStack.last();
        for (int port = 0; port < 2; port++) {
            final double height = GAUGE_HEIGHT * Math.min(AnalogTravel.FULL_SIGNAL, bearing.getSignal(port)) / AnalogTravel.FULL_SIGNAL;
            if (height > 0.0) {
                new FacePainter(consumer, pose, bearing.inputSide(port), facing, light).paint(BoxDrawer.sprite(FacePainter.LIT),
                        GAUGE_BOTTOM, GAUGE_BOTTOM + height, 6.0, 10.0, GAUGE_DEPTH, 6.0, 13.0 - height, WHITE);
            }
        }
        pointer(consumer, pose, facing, AnalogBearingBlock.mark(state), angleOf(bearing), light);

        FrequencyItems.render(bearing, poseStack, buffers, light, overlay);
    }

    /**
     * @return the angle the plate is drawn at, from the mark on the casing, right-handed about the facing [deg]
     */
    private static double angleOf(final AnalogBearingBlockEntity bearing) {
        if (!bearing.isAssembled()) {
            return 0.0;
        }
        if (bearing.getSubLevelID() != null) {
            final Quaterniondc[] frames = LinkClientHelper.orientations(bearing.getBlockPos(), bearing.getSubLevelID());
            if (frames != null) {
                final double angle = bearing.angleBetween(frames[0], frames[1]);
                if (!Double.isNaN(angle)) {
                    return angle;
                }
            }
        }
        return bearing.getAngle();
    }

    /**
     * A red strip on the rim of the plate
     */
    private static void pointer(final VertexConsumer consumer, final PoseStack.Pose pose, final Direction facing, final Direction mark,
                                final double angle, final int light) {
        final Vector3d axis = new Vector3d(facing.getStepX(), facing.getStepY(), facing.getStepZ());
        final Vector3d out = new Vector3d(mark.getStepX(), mark.getStepY(), mark.getStepZ())
                .rotateAxis(Math.toRadians(angle), axis.x, axis.y, axis.z);
        final Vector3d side = axis.cross(out, new Vector3d());
        final double[][] around = {{7.9, -1.0}, {8.35, -1.0}, {8.35, 1.0}, {7.9, 1.0}};
        final Vector3d[] corners = new Vector3d[8];
        for (int i = 0; i < 4; i++) {
            final Vector3d corner = new Vector3d(0.5, 0.5, 0.5).fma(around[i][0] * PX, out).fma(around[i][1] * PX, side);
            corners[i] = new Vector3d(corner).fma(4.5 * PX, axis);
            corners[i + 4] = corner.fma(7.5 * PX, axis);
        }
        BoxDrawer.box(consumer, pose, corners, BoxDrawer.sprite(FacePainter.LIT), 6.0f, 4.0f, WHITE, light);
    }

    @Override
    protected SuperByteBuffer getRotatedModel(final AnalogBearingBlockEntity bearing, final BlockState state) {
        return CachedBuffers.partialFacing(SimPartialModels.SHAFT_SIXTEENTH, state, state.getValue(SwivelBearingBlock.FACING).getOpposite());
    }

    @Override
    public AABB getRenderBoundingBox(final AnalogBearingBlockEntity bearing) {
        // the pointer runs just outside of the block
        return new AABB(bearing.getBlockPos()).inflate(0.25);
    }
}
