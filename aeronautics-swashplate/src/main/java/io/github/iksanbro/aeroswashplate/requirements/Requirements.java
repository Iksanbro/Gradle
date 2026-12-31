package io.github.iksanbro.aeroswashplate.requirements;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
import net.neoforged.fml.i18n.FMLTranslations;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.fml.loading.moddiscovery.ModFileInfo;
import net.neoforged.fml.loading.moddiscovery.ModInfo;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Whether the mods this one works with are there, in versions that fit ({@link OtherMod}).
 * <p>
 * If one of those is missing that this mod cannot do without, it does not load, and the game says what to install ({@link Refusal}). It would only
 * crash otherwise, or go on without the blocks of this mod and remove them from every world. If it is only one that this mod can be connected to,
 * everything else works, and the game says what to install for that as well.
 * <p>
 * This is asked before any mod is loaded, by {@link MixinGate}. So it must not use anything of the game.
 */
public final class Requirements {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String OURS = "aeroswashplate";
    private static final String PACKAGE = "io/github/iksanbro/aeroswashplate/";
    /**
     * Looks for all used parts of all other mods, whatever their versions: to test that
     */
    private static final boolean CHECK_ALL = Boolean.getBoolean("aeroswashplate.checkParts");

    public enum Kind {
        /**
         * It is not there
         */
        MISSING,
        /**
         * Its version is too old, or too new
         */
        VERSION,
        /**
         * It came out after this mod, and does not have something any more that this mod needs
         */
        CHANGED,
        /**
         * The same, but this mod can still be connected to it: only something of that may not work
         */
        PARTLY
    }

    /**
     * @param installed the version that is there, null if none is
     */
    public record Problem(OtherMod mod, Kind kind, @Nullable String installed) {
    }

    private static @Nullable Requirements found;

    private final Function<String, @Nullable String> versions;
    private final Set<OtherMod> installed = EnumSet.noneOf(OtherMod.class);
    private final Map<OtherMod, Problem> problems = new EnumMap<>(OtherMod.class);

    /**
     * @param versions the version of an installed mod by its id, null if it is not there
     * @param changes  what a mod that came out after this one does not have any more
     */
    Requirements(final Function<String, @Nullable String> versions, final Function<Set<OtherMod>, Map<OtherMod, Kind>> changes) {
        this.versions = versions;
        final Map<OtherMod, String> later = new EnumMap<>(OtherMod.class);
        for (final OtherMod mod : OtherMod.values()) {
            final String version = versions.apply(mod.id());
            if (version != null) {
                this.installed.add(mod);
            }
            if (version == null ? mod.isRequired() : !mod.accepts(version)) {
                this.problems.put(mod, new Problem(mod, version == null ? Kind.MISSING : Kind.VERSION, version));
            } else if (version != null && (CHECK_ALL || mod.isNew(version))) {
                later.put(mod, version);
            }
        }
        if (!later.isEmpty() && this.areMet()) {
            changes.apply(later.keySet()).forEach((mod, kind) -> this.problems.put(mod, new Problem(mod, kind, later.get(mod))));
        }
    }

    public static synchronized Requirements get() {
        if (found == null) {
            found = new Requirements(Requirements::version, Requirements::changes);
            found.problems().forEach(problem -> LOGGER.warn("{}", FMLTranslations.stripControlCodes(Wording.describe(problem, false))));
        }
        return found;
    }

    /**
     * @return whether this mod can be loaded
     */
    public boolean areMet() {
        return this.problems.values().stream().allMatch(problem -> !problem.mod().isRequired() || problem.kind() == Kind.PARTLY);
    }

    /**
     * @return whether this mod can be loaded and connected to that one
     */
    public boolean fits(final OtherMod mod) {
        return this.areMet() && this.installed.contains(mod) && (!this.problems.containsKey(mod) || this.problems.get(mod).kind() == Kind.PARTLY);
    }

    /**
     * @param id the id of any mod
     * @return whether it is there, and can be connected to this mod
     */
    public boolean isConnected(final String id) {
        final OtherMod mod = OtherMod.byId(id);
        return mod != null ? this.fits(mod) : this.versions.apply(id) != null;
    }

    /**
     * @return what is wrong, one for every file a player has to get
     */
    public List<Problem> problems() {
        final List<Problem> result = new ArrayList<>();
        for (final Problem problem : this.problems.values()) {
            if (result.stream().noneMatch(other -> other.mod().page().equals(problem.mod().page()))) {
                result.add(problem);
            }
        }
        return result;
    }

    // ------------------------------------------------------------------------------------------------------------

    private static @Nullable String version(final String id) {
        for (final ModInfo mod : LoadingModList.get().getMods()) {
            if (mod.getModId().equals(id)) {
                return mod.getVersion().toString();
            }
        }
        return null;
    }

    /**
     * @param later mods that came out after this one
     * @return those of them that do not have something any more that this mod uses
     */
    private static Map<OtherMod, Kind> changes(final Set<OtherMod> later) {
        final Map<OtherMod, Kind> result = new EnumMap<>(OtherMod.class);
        try {
            final long started = System.nanoTime();
            final Map<OtherMod, Collection<String>> missing = new EnumMap<>(OtherMod.class);
            final UsedParts parts = new UsedParts(Requirements::file, type -> later.contains(OtherMod.of(type)), type -> type.startsWith(PACKAGE));
            for (final byte[] ours : classes()) {
                final UsedParts.Use use = parts.look(ours);
                final OtherMod bridge = bridge(use.type());
                if (bridge != null && version(bridge.id()) == null) {
                    continue;
                }
                for (final Map.Entry<String, String> part : use.missing().entrySet()) {
                    final OtherMod mod = OtherMod.of(part.getValue());
                    missing.computeIfAbsent(mod, key -> new ArrayList<>()).add(part.getKey() + " (" + use.type().substring(PACKAGE.length()) + ")");
                    // (that bridge does without what it does not find, but not the classes that are changed for it)
                    result.merge(mod, bridge == OtherMod.FLIGHT_CONTROL && !use.type().contains("/mixin/") ? Kind.PARTLY : Kind.CHANGED,
                            (one, other) -> one == Kind.CHANGED ? one : other);
                }
            }
            LOGGER.info("Looked in {} ms for the parts of {} that this mod uses", (System.nanoTime() - started) / 1_000_000L, later);
            missing.forEach((mod, all) -> LOGGER.warn("{} {} does not have these parts any more: {}", mod.title(), version(mod.id()), String.join(", ", all)));
        } catch (final IOException | RuntimeException | LinkageError e) {
            // it may well fit: nobody knows
            LOGGER.error("Could not look for the parts of {} that this mod uses", later, e);
            result.clear();
        }
        return result;
    }

    /**
     * @return the mod that a class of ours is a bridge to, null if it is none
     */
    private static @Nullable OtherMod bridge(final String type) {
        return !type.startsWith(PACKAGE + "compat/") ? null : type.contains("/flight/") ? OtherMod.FLIGHT_CONTROL
                : type.contains("/gadgets/") || type.contains("/controllers/") ? OtherMod.GADGETS : type.contains("/computercraft/") ? OtherMod.COMPUTERCRAFT : null;
    }

    private static byte @Nullable [] file(final String type) {
        for (final ClassLoader loader : new ClassLoader[]{Requirements.class.getClassLoader(), ClassLoader.getSystemClassLoader()}) {
            try (InputStream in = loader.getResourceAsStream(type + ".class")) {
                if (in != null) {
                    return in.readAllBytes();
                }
            } catch (final IOException e) {
                LOGGER.debug("Could not read {}", type, e);
            }
        }
        return null;
    }

    /**
     * @return all classes of this mod
     */
    private static List<byte[]> classes() throws IOException {
        final ModFileInfo ours = LoadingModList.get().getModFileById(OURS);
        final List<byte[]> result = new ArrayList<>();
        try (Stream<Path> files = Files.walk(ours.getFile().findResource(PACKAGE))) {
            for (final Path file : (Iterable<Path>) files.filter(path -> path.toString().endsWith(".class"))::iterator) {
                result.add(Files.readAllBytes(file));
            }
        }
        return result;
    }
}
