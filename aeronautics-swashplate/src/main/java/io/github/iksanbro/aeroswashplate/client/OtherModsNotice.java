package io.github.iksanbro.aeroswashplate.client;

import io.github.iksanbro.aeroswashplate.requirements.OtherMod;
import io.github.iksanbro.aeroswashplate.requirements.Requirements;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.FocusableTextWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.layouts.Layout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.WarningScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Asks the player to install other versions of the mods that this one could be connected to, before the title screen. The game works without that.
 * (If one of those does not fit that this mod cannot do without, the game does not get here: see {@code Refusal}.)
 */
public final class OtherModsNotice extends WarningScreen {
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.ConfigValue<List<? extends String>> HIDDEN;
    private static final int BUTTON_WIDTH = 200;
    private static final int SPACING = 8;
    /**
     * How much of the text is left out where it does not fit: nothing, what one can do without, and all but the versions
     */
    private static final int WHOLE = 0;
    private static final int SHORT = 1;
    private static final int SHORTEST = 2;

    static {
        final ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        HIDDEN = builder.comment("Versions of other mods that the game does not mention any more when it starts, although they do not fit")
                .defineListAllowEmpty("hidden_notices", List.of(), () -> "", entry -> entry instanceof String);
        SPEC = builder.build();
    }

    private static boolean shown;

    private final Screen next;
    private final List<Requirements.Problem> problems;
    private final List<Button> downloads = new ArrayList<>();
    private final List<Button> others = new ArrayList<>();

    private OtherModsNotice(final Screen next, final List<Requirements.Problem> problems) {
        super(Component.translatable("aeroswashplate.notice.title").withStyle(ChatFormatting.BOLD), message(problems, WHOLE),
                Component.translatable("aeroswashplate.notice.hide"), message(problems, WHOLE));
        this.next = next;
        this.problems = problems;
    }

    public static void onOpenScreen(final ScreenEvent.Opening event) {
        if (shown || !(event.getNewScreen() instanceof final TitleScreen title)) {
            return;
        }
        shown = true;
        final List<Requirements.Problem> problems = Requirements.get().problems().stream().filter(problem -> !HIDDEN.get().contains(key(problem))).toList();
        if (!problems.isEmpty()) {
            event.setNewScreen(new OtherModsNotice(title, problems));
        }
    }

    private static String key(final Requirements.Problem problem) {
        return problem.mod().id() + " " + problem.installed();
    }

    private static Component message(final List<Requirements.Problem> problems, final int length) {
        final MutableComponent text = length == SHORTEST ? Component.empty() : Component.translatable("aeroswashplate.notice.intro");
        for (final Requirements.Problem problem : problems) {
            final OtherMod mod = problem.mod();
            text.append(length != SHORTEST ? "\n\n" : problem == problems.getFirst() ? "" : "\n").append(switch (problem.kind()) {
                case MISSING, VERSION -> Component.translatable("aeroswashplate.notice.version", name(mod), problem.installed(), mod.from());
                case CHANGED -> Component.translatable("aeroswashplate.notice.changed", name(mod), problem.installed(), mod.tested());
                case PARTLY -> Component.translatable("aeroswashplate.notice.partly", name(mod), problem.installed(), mod.tested());
            });
            if (length == WHOLE && !mod.isRequired() && problem.kind() != Requirements.Kind.PARTLY) {
                text.append(" ").append(Component.translatable("aeroswashplate.notice.lost." + mod.id()).withStyle(ChatFormatting.GRAY));
            }
        }
        return text;
    }

    private static Component name(final OtherMod mod) {
        return Component.literal(mod.title()).withStyle(ChatFormatting.GOLD);
    }

    @Override
    protected Layout addFooterButtons() {
        this.downloads.clear();
        this.others.clear();
        final LinearLayout rows = LinearLayout.vertical().spacing(SPACING / 2);
        rows.defaultCellSetting().alignHorizontallyCenter();
        final LinearLayout first = rows.addChild(LinearLayout.horizontal().spacing(SPACING));
        for (final Requirements.Problem problem : this.problems) {
            this.downloads.add(first.addChild(Button.builder(download(problem), ConfirmLinkScreen.confirmLink(this, problem.mod().page())).build()));
        }
        final LinearLayout second = rows.addChild(LinearLayout.horizontal().spacing(SPACING));
        this.others.add(second.addChild(Button.builder(Component.translatable("aeroswashplate.notice.folder"),
                button -> Util.getPlatform().openFile(FMLPaths.MODSDIR.get().toFile())).build()));
        this.others.add(second.addChild(Button.builder(CommonComponents.GUI_CONTINUE, button -> this.onClose()).build()));
        return rows;
    }

    private static Component download(final Requirements.Problem problem) {
        return Component.translatable("aeroswashplate.notice.get", problem.mod().title());
    }

    /**
     * The window can be small, and its size can change: all buttons have to stay in it.
     */
    @Override
    protected void repositionElements() {
        final int row = 2 * Math.min(BUTTON_WIDTH, this.width / 2 - 3 * SPACING) + SPACING;
        this.others.forEach(button -> button.setWidth((row - SPACING) / 2));
        final int columns = Math.max(2, this.downloads.size());
        final int column = (row - (columns - 1) * SPACING) / columns;
        final boolean whole = this.problems.stream().allMatch(problem -> this.font.width(download(problem)) + SPACING <= column);
        for (int i = 0; i < this.downloads.size(); i++) {
            this.downloads.get(i).setWidth(column);
            this.downloads.get(i).setMessage(whole ? download(this.problems.get(i)) : Component.literal(this.problems.get(i).mod().title()));
        }
        for (int length = WHOLE; length <= SHORTEST; length++) {
            for (final GuiEventListener child : this.children()) {
                if (child instanceof final FocusableTextWidget text) {
                    text.setMessage(message(this.problems, length));
                }
            }
            super.repositionElements();
            if (this.children().stream().allMatch(child -> !(child instanceof final AbstractWidget widget) || widget.getY() >= 0 && widget.getBottom() <= this.height)) {
                return;
            }
        }
    }

    @Override
    public void onClose() {
        if (this.stopShowing != null && this.stopShowing.selected()) {
            final List<String> hidden = new ArrayList<>(HIDDEN.get());
            this.problems.forEach(problem -> hidden.add(key(problem)));
            HIDDEN.set(hidden);
            SPEC.save();
        }
        this.minecraft.setScreen(this.next);
    }
}
