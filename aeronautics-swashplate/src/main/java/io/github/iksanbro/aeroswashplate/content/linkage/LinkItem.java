package io.github.iksanbro.aeroswashplate.content.linkage;

import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Pitch link: click one point, then the other (a connector and a connector, or a connector and a swashplate ring).
 * Sneak-click in the air clears the first point.
 */
public class LinkItem extends Item {
    private static final String START = "LinkStart";

    public LinkItem(final Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(final UseOnContext context) {
        final Level level = context.getLevel();
        final BlockPos pos = context.getClickedPos();
        final BlockEntity clicked = level.getBlockEntity(pos);
        if (!(clicked instanceof final LinkPoint point)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        final Player player = context.getPlayer();
        final ItemStack stack = context.getItemInHand();

        final CompoundTag start = getStart(stack);
        if (start == null && clicked instanceof final LinkConnectorBlockEntity full
                && full.getLinks().size() >= LinkManager.MAX_LINKS_PER_CONNECTOR) {
            message(player, Component.translatable(AeroSwashplate.MOD_ID + ".link.full", LinkManager.MAX_LINKS_PER_CONNECTOR), true);
            return InteractionResult.FAIL;
        }
        if (start == null) {
            setStart(stack, pos, point.linkPointId());
            message(player, Component.translatable(AeroSwashplate.MOD_ID + ".link.first", format(LinkManager.MAX_LENGTH)), false);
            return InteractionResult.SUCCESS;
        }

        final BlockEntity first = findStart(level, start);
        if (first == null) {
            setStart(stack, pos, point.linkPointId());
            message(player, Component.translatable(AeroSwashplate.MOD_ID + ".link.missing"), true);
            return InteractionResult.SUCCESS;
        }
        if (first == clicked) {
            clearStart(stack);
            message(player, Component.translatable(AeroSwashplate.MOD_ID + ".link.cleared"), false);
            return InteractionResult.SUCCESS;
        }

        // the connector owns the link
        final LinkConnectorBlockEntity connector;
        final BlockEntity other;
        if (first instanceof final LinkConnectorBlockEntity firstConnector) {
            connector = firstConnector;
            other = clicked;
        } else if (clicked instanceof final LinkConnectorBlockEntity clickedConnector) {
            connector = clickedConnector;
            other = first;
        } else {
            message(player, Component.translatable(AeroSwashplate.MOD_ID + ".link.need_connector"), true);
            return InteractionResult.FAIL;
        }
        final UUID otherId = ((LinkPoint) other).linkPointId();
        for (final Link link : connector.getLinks()) {
            if (link.other().id().equals(otherId)) {
                message(player, Component.translatable(AeroSwashplate.MOD_ID + ".link.exists"), true);
                return InteractionResult.FAIL;
            }
        }

        final LinkManager.Result result = LinkManager.connect(connector, other);
        switch (result) {
            case OK -> {
                final Link made = connector.getLinks().get(connector.getLinks().size() - 1);
                message(player, Component.translatable(AeroSwashplate.MOD_ID + ".link.done", format(made.length())), false);
                clearStart(stack);
                if (player == null || !player.getAbilities().instabuild) {
                    stack.shrink(1);
                }
                level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1.0f, 1.2f);
                return InteractionResult.SUCCESS;
            }
            case FULL -> {
                message(player, Component.translatable(AeroSwashplate.MOD_ID + ".link.full", LinkManager.MAX_LINKS_PER_CONNECTOR), true);
                return InteractionResult.FAIL;
            }
            case TOO_LONG -> {
                final double length = LinkManager.reach(connector, other);
                message(player, Component.translatable(AeroSwashplate.MOD_ID + ".link.too_long", format(length),
                        format(LinkManager.MAX_LENGTH)), true);
                return InteractionResult.FAIL;
            }
            default -> {
                clearStart(stack);
                message(player, Component.translatable(AeroSwashplate.MOD_ID + ".link.missing"), true);
                return InteractionResult.FAIL;
            }
        }
    }

    @Override
    public InteractionResultHolder<ItemStack> use(final Level level, final Player player, final InteractionHand hand) {
        final ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown() && getStart(stack) != null) {
            if (!level.isClientSide) {
                clearStart(stack);
                message(player, Component.translatable(AeroSwashplate.MOD_ID + ".link.cleared"), false);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        return InteractionResultHolder.pass(stack);
    }

    @Override
    public boolean isFoil(final ItemStack stack) {
        return getStart(stack) != null;
    }

    @Override
    public void appendHoverText(final ItemStack stack, final TooltipContext context, final List<Component> tooltip, final TooltipFlag flag) {
        if (getStart(stack) != null) {
            tooltip.add(Component.translatable(AeroSwashplate.MOD_ID + ".link.selected_tooltip").withStyle(ChatFormatting.GOLD));
        }
    }

    // ------------------------------------------------------------------------------------------------------------

    public static @Nullable CompoundTag getStart(final ItemStack stack) {
        final CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return null;
        }
        final CompoundTag tag = data.copyTag();
        return tag.contains(START) ? tag.getCompound(START) : null;
    }

    /**
     * @return the block position of the first point, for drawing the link being made
     */
    public static @Nullable BlockPos getStartPos(final ItemStack stack) {
        final CompoundTag start = getStart(stack);
        return start == null ? null : NbtUtils.readBlockPos(start, "Pos").orElse(null);
    }

    private static void setStart(final ItemStack stack, final BlockPos pos, final UUID id) {
        final CompoundTag start = new CompoundTag();
        start.put("Pos", NbtUtils.writeBlockPos(pos));
        start.putUUID("Id", id);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.put(START, start));
    }

    private static void clearStart(final ItemStack stack) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.remove(START));
        final CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null && data.isEmpty()) {
            stack.remove(DataComponents.CUSTOM_DATA);
        }
    }

    private static @Nullable BlockEntity findStart(final Level level, final CompoundTag start) {
        final BlockPos pos = NbtUtils.readBlockPos(start, "Pos").orElse(null);
        final UUID id = start.hasUUID("Id") ? start.getUUID("Id") : null;
        if (pos == null || id == null) {
            return null;
        }
        if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof final LinkPoint point && point.linkPointId().equals(id)) {
            return (BlockEntity) point;
        }
        final BlockPos known = LinkRegistry.get(level, id);
        if (known != null && level.isLoaded(known) && level.getBlockEntity(known) instanceof final LinkPoint point
                && point.linkPointId().equals(id)) {
            return (BlockEntity) point;
        }
        return null;
    }

    private static void message(@Nullable final Player player, final Component text, final boolean warning) {
        if (player != null) {
            player.displayClientMessage(warning ? text.copy().withStyle(ChatFormatting.GOLD) : text, true);
        }
    }

    static String format(final double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }
}
