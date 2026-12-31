package io.github.iksanbro.aeroswashplate.requirements;

import java.util.List;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingException;
import net.neoforged.fml.ModLoadingIssue;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;
import net.neoforged.fml.loading.FMLEnvironment;

/**
 * Stops the game with the window NeoForge has for that, or a server with a message, and says which mods this one needs.
 */
public final class Refusal {
    private Refusal() {
    }

    /**
     * Without them this mod must not load anything, nor may the game go on: it would remove the blocks of this mod from every world.
     *
     * @return whether it is like that
     */
    public static boolean isNeeded(final IEventBus modBus) {
        final Requirements requirements = Requirements.get();
        if (requirements.areMet()) {
            return false;
        }
        // (thrown here, or by a listener, the message would be buried in that of another error)
        modBus.addListener((final FMLConstructModEvent event) -> event.enqueueWork(() -> {
            final boolean russian = FMLEnvironment.dist.isClient() && PlayersLanguage.isRussian();
            final List<ModLoadingIssue> issues = requirements.problems().stream().filter(problem -> problem.mod().isRequired())
                    .map(problem -> ModLoadingIssue.error(Wording.describe(problem, russian))).toList();
            throw new ModLoadingException(issues);
        }));
        return true;
    }
}
