package io.github.iksanbro.aeroswashplate.gametest;

import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.client.OtherModsNotice;
import io.github.iksanbro.aeroswashplate.requirements.OtherMod;
import io.github.iksanbro.aeroswashplate.requirements.Requirements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * The screen that tells which other mods do not fit, in windows of several sizes, and what its buttons do. In the game it comes before
 * the title screen.
 */
final class NoticeVisuals {
    static final int END = 90;
    private static final Map<String, String> NEEDED = Map.of("create", "6.0.10", "sable", "2.0.5", "simulated", "1.3.2", "aeronautics", "1.3.2");
    private static final Map<String, String> TWO = Map.of("create_flight_control", "0.7.5", "gadgetsngizmos", "1.2.4");
    private static Screen next;

    private NoticeVisuals() {
    }

    static void tick(final int t) {
        final Minecraft minecraft = Minecraft.getInstance();
        switch (t) {
            case 1 -> open(Map.of("create_flight_control", "0.7.5"), Map.of());
            case 8 -> VisualCheck.shot("w_notice_one");
            case 10 -> open(TWO, Map.of());
            case 17 -> VisualCheck.shot("w_notice_two");
            case 20 -> open(Map.of("create_flight_control", "0.9.8", "gadgetsngizmos", "2.4.0", "computercraft", "1.100.0"),
                    Map.of(OtherMod.FLIGHT_CONTROL, Requirements.Kind.PARTLY, OtherMod.GADGETS, Requirements.Kind.CHANGED));
            case 23 -> inWindow("three");
            case 24 -> VisualCheck.shot("w_notice_three");
            // the smallest window there can be, and a large one: the screen that is open changes with it
            case 26 -> minecraft.getWindow().setWindowed(640, 480);
            case 29 -> inWindow("three in a small window");
            case 30 -> VisualCheck.shot("w_notice_three_small");
            case 32 -> open(TWO, Map.of());
            case 34 -> inWindow("two in a small window");
            case 35 -> VisualCheck.shot("w_notice_two_small");
            case 36 -> minecraft.getWindow().setWindowed(1280, 700);
            case 38 -> inWindow("two in a large window");
            case 39 -> VisualCheck.shot("w_notice_two_large");
            case 40 -> minecraft.getWindow().setWindowed(854, 480);
            case 43 -> click("aeroswashplate.notice.get");
            case 48 -> {
                check(minecraft.screen instanceof ConfirmLinkScreen, "a download button asks before it opens the browser, now there is " + minecraft.screen);
                VisualCheck.shot("w_notice_download");
            }
            case 50 -> open(TWO, Map.of());
            case 53 -> click("aeroswashplate.notice.hide");
            case 56 -> VisualCheck.shot("w_notice_checked");
            case 58 -> click("gui.continue");
            case 60 -> {
                check(minecraft.screen == next, "the game should go on, now there is " + minecraft.screen);
                check(!isTold(TWO), "what the player does not want to see again should not come back");
                check(isTold(Map.of("create_flight_control", "0.8.0")), "another version that does not fit is something new");
                try {
                    final String saved = Files.readString(FMLPaths.CONFIGDIR.get().resolve("aeroswashplate-client.toml"));
                    check(saved.contains("create_flight_control 0.7.5") && saved.contains("gadgetsngizmos 1.2.4"), "that should be saved: " + saved);
                } catch (final IOException e) {
                    check(false, "no settings are saved: " + e);
                }
            }
            case 62 -> open(TWO, Map.of());
            case 65 -> click("gui.continue");
            case 68 -> {
                check(minecraft.screen == next, "the game should go on without the check mark, too, now there is " + minecraft.screen);
                minecraft.setScreen(null);
            }
            default -> {
            }
        }
    }

    private static void check(final boolean condition, final String message) {
        AeroSwashplate.LOGGER.info("[visual] notice {}: {}", condition ? "ok" : "WRONG", message);
    }

    /**
     * What a player should see, and be able to press, is in the window.
     */
    private static void inWindow(final String what) {
        final Screen screen = Minecraft.getInstance().screen;
        final List<String> outside = screen.children().stream().filter(child -> child instanceof final AbstractWidget widget
                && (widget.getX() < 0 || widget.getY() < 0 || widget.getRight() > screen.width || widget.getBottom() > screen.height))
                .map(child -> ((AbstractWidget) child).getMessage().getString()).toList();
        check(outside.isEmpty(), what + ", " + screen.width + " x " + screen.height + ", outside of it: " + outside);
    }

    /**
     * Presses what has this text, or begins with it, where a player would.
     */
    private static void click(final String key) {
        final Screen screen = Minecraft.getInstance().screen;
        final String text = Component.translatable(key, "").getString().strip();
        for (final GuiEventListener child : screen.children()) {
            if (child instanceof final AbstractWidget widget && widget.getMessage().getString().startsWith(text)) {
                check(widget.getX() >= 0 && widget.getY() >= 0 && widget.getRight() <= screen.width && widget.getBottom() <= screen.height,
                        "'" + widget.getMessage().getString() + "' should be in the window");
                final double x = widget.getX() + Math.min(8, widget.getWidth() / 2);
                final double y = widget.getY() + widget.getHeight() / 2.0;
                screen.mouseClicked(x, y, 0);
                screen.mouseReleased(x, y, 0);
                return;
            }
        }
        check(false, "there is no '" + text + "'");
    }

    @SuppressWarnings("unchecked")
    private static Requirements with(final Map<String, String> others, final Map<OtherMod, Requirements.Kind> changed) throws ReflectiveOperationException {
        final Constructor<Requirements> constructor = Requirements.class.getDeclaredConstructor(Function.class, Function.class);
        constructor.setAccessible(true);
        return constructor.newInstance((Function<String, String>) id -> others.getOrDefault(id, NEEDED.get(id)),
                (Function<Set<OtherMod>, Map<OtherMod, Requirements.Kind>>) later -> changed.isEmpty() ? Map.of() : new EnumMap<>(changed));
    }

    private static void open(final Map<String, String> others, final Map<OtherMod, Requirements.Kind> changed) {
        try {
            final Constructor<OtherModsNotice> constructor = OtherModsNotice.class.getDeclaredConstructor(Screen.class, List.class);
            constructor.setAccessible(true);
            next = new ChatScreen("");
            Minecraft.getInstance().setScreen(constructor.newInstance(next, with(others, changed).problems()));
        } catch (final ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * @return whether the game tells about these versions when it starts
     */
    private static boolean isTold(final Map<String, String> others) {
        try {
            final Field found = Requirements.class.getDeclaredField("found");
            final Field shown = OtherModsNotice.class.getDeclaredField("shown");
            found.setAccessible(true);
            shown.setAccessible(true);
            final Object real = found.get(null);
            found.set(null, with(others, Map.of()));
            shown.set(null, false);
            final ScreenEvent.Opening event = new ScreenEvent.Opening(null, new TitleScreen());
            OtherModsNotice.onOpenScreen(event);
            found.set(null, real);
            return event.getNewScreen() instanceof OtherModsNotice;
        } catch (final ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
