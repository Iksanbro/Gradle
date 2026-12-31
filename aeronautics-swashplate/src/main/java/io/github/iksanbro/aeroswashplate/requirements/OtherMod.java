package io.github.iksanbro.aeroswashplate.requirements;

import java.util.Arrays;
import java.util.List;
import org.apache.maven.artifact.versioning.ArtifactVersion;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.jetbrains.annotations.Nullable;

/**
 * The mods this one works with, and which versions of them.
 * <p>
 * neoforge.mods.toml names them too, but without versions and none of them as required. What stands there is checked before any mod is loaded: if
 * something does not fit the game goes on with half of its parts, and with some mods (CustomSkinLoader) it crashes before it can say
 * why. So this mod looks by itself, see {@link Requirements}.
 */
public enum OtherMod {
    CREATE("create", "Create", "create", true, "6.0.10", null, "6.0.10", "com/simibubi/create/", "net/createmod/", "dev/engine_room/flywheel/"),
    SABLE("sable", "Sable", "sable", true, "2.0.0", "3.0.0", "2.0.7", "dev/ryanhcode/sable/"),
    /**
     * It comes in one file with Create Aeronautics
     */
    SIMULATED("simulated", "Create Aeronautics", "create-aeronautics", true, "1.3.2", null, "1.3.3", "dev/simulated_team/simulated/"),
    AERONAUTICS("aeronautics", "Create Aeronautics", "create-aeronautics", true, "1.3.2", null, "1.3.3", "dev/eriksonn/aeronautics/"),
    FLIGHT_CONTROL("create_flight_control", "Create: Flight Control", "create-flight-control", false, "0.8.5", null, "0.9.1", "ace/flight/"),
    GADGETS("gadgetsngizmos", "Gadgets & Gizmos", "create-aeronautics-gadgets-and-gizmos", false, "2.2.2", null, "2.2.4", "com/rieno/gadgetsandgizmos/"),
    COMPUTERCRAFT("computercraft", "CC: Tweaked", "cc-tweaked", false, "1.113", null, "1.122.0", "dan200/computercraft/");

    private final String id;
    private final String title;
    private final String page;
    private final boolean required;
    private final ArtifactVersion from;
    private final @Nullable ArtifactVersion before;
    private final ArtifactVersion tested;
    private final List<String> packages;

    /**
     * @param id       its mod id
     * @param title    what players know it as
     * @param page     its page on Modrinth
     * @param required whether this mod cannot do without it
     * @param from     the first version that fits
     * @param before   the first one that does not fit any more, null if nobody knows of any
     * @param tested   the last one all tests of this mod have been run with. Whether a later one fits is looked up in it, see {@link UsedParts}.
     * @param packages where its classes are
     */
    OtherMod(final String id, final String title, final String page, final boolean required, final String from, @Nullable final String before,
             final String tested, final String... packages) {
        this.id = id;
        this.title = title;
        this.page = page;
        this.required = required;
        this.from = new DefaultArtifactVersion(from);
        this.before = before != null ? new DefaultArtifactVersion(before) : null;
        this.tested = new DefaultArtifactVersion(tested);
        this.packages = List.of(packages);
    }

    public String id() {
        return this.id;
    }

    public String title() {
        return this.title;
    }

    /**
     * @return where to get it
     */
    public String page() {
        return "https://modrinth.com/mod/" + this.page;
    }

    public boolean isRequired() {
        return this.required;
    }

    /**
     * @return the first version that fits
     */
    public String from() {
        return this.from.toString();
    }

    /**
     * @return the first version that does not fit any more, null if nobody knows of any
     */
    public @Nullable String before() {
        return this.before != null ? this.before.toString() : null;
    }

    /**
     * @return the last version that is known to work
     */
    public String tested() {
        return this.tested.toString();
    }

    /**
     * @return whether a version is one that should work
     */
    public boolean accepts(final String version) {
        final ArtifactVersion installed = new DefaultArtifactVersion(version);
        return installed.compareTo(this.from) >= 0 && (this.before == null || installed.compareTo(this.before) < 0);
    }

    /**
     * @return whether a version came out after the last one that is known to work
     */
    public boolean isNew(final String version) {
        return new DefaultArtifactVersion(version).compareTo(this.tested) > 0;
    }

    /**
     * @param id the id of any mod
     * @return null if it is none of these
     */
    public static @Nullable OtherMod byId(final String id) {
        // (the controllers of Gadgets & Gizmos are a mod of their own, in the same file)
        return id.equals("createthrusters") ? GADGETS : Arrays.stream(values()).filter(mod -> mod.id.equals(id)).findFirst().orElse(null);
    }

    /**
     * @param type a class, with slashes
     * @return the mod it belongs to, null if that is none of these
     */
    public static @Nullable OtherMod of(final String type) {
        return Arrays.stream(values()).filter(mod -> mod.packages.stream().anyMatch(type::startsWith)).findFirst().orElse(null);
    }
}
