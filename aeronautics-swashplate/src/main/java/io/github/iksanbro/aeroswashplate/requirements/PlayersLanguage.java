package io.github.iksanbro.aeroswashplate.requirements;

import net.minecraft.client.Minecraft;

/**
 * The language of the player. Only on clients.
 */
final class PlayersLanguage {
    private PlayersLanguage() {
    }

    static boolean isRussian() {
        final Minecraft minecraft = Minecraft.getInstance();
        return minecraft != null && minecraft.options != null && minecraft.options.languageCode.startsWith("ru");
    }
}
