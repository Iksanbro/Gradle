package io.github.iksanbro.aeroswashplate.requirements;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * The classes below stand for another mod ({@code Their...}) and for this one ({@code Our...}). Each test changes something of the other one, as a later
 * version of it may.
 */
class UsedPartsTest {
    static class TheirBase {
        protected double inherited;

        void hidden() {
        }

        public void tick() {
        }
    }

    static class TheirBlock extends TheirBase {
        public int speed;
        public static int count;

        public TheirBlock() {
        }

        public int turn(final String how) {
            return how.length();
        }

        public static void help() {
        }

        private void inside() {
        }
    }

    @FunctionalInterface
    interface TheirListener {
        void on(TheirBlock block);
    }

    static class OurBlock extends TheirBlock {
        @Override
        public void tick() {
            this.speed = this.turn("") + count;
            this.inherited = 1.0;
            help();
            listen(block -> block.speed++);
        }

        private static void listen(final TheirListener listener) {
            listener.on(new TheirBlock());
        }
    }

    static class OurListener implements TheirListener {
        @Override
        public void on(final TheirBlock block) {
        }
    }

    private static final String HERE = "io/github/iksanbro/aeroswashplate/requirements/UsedPartsTest$";

    private final Map<String, byte[]> changed = new HashMap<>();

    private byte[] file(final String type) {
        if (this.changed.containsKey(type)) {
            return this.changed.get(type);
        }
        try (InputStream in = ClassLoader.getSystemResourceAsStream(type + ".class")) {
            return in != null ? in.readAllBytes() : null;
        } catch (final IOException e) {
            throw new AssertionError(e);
        }
    }

    private ClassNode read(final String type) {
        final ClassNode node = new ClassNode();
        new ClassReader(this.file(type)).accept(node, 0);
        return node;
    }

    private static byte[] write(final ClassNode node) {
        final ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        return writer.toByteArray();
    }

    private void change(final String type, final Consumer<ClassNode> how) {
        final ClassNode node = this.read(HERE + type);
        how.accept(node);
        this.changed.put(HERE + type, write(node));
    }

    private Set<String> look(final byte[] ours) {
        final Set<String> result = new TreeSet<>();
        for (final String part : new UsedParts(this::file, type -> type.startsWith(HERE + "Their"), type -> type.startsWith(HERE + "Our")).look(ours).missing().keySet()) {
            result.add(part.replace(HERE.replace('/', '.'), "").replace(HERE, ""));
        }
        return result;
    }

    private Set<String> look(final String ours) {
        return this.look(this.file(HERE + ours));
    }

    private static MethodNode method(final ClassNode node, final String name) {
        return node.methods.stream().filter(method -> method.name.equals(name)).findFirst().orElseThrow();
    }

    @Test
    void nothingIsMissing() {
        assertEquals(Set.of(), this.look("OurBlock"));
        assertEquals(Set.of(), this.look("OurListener"));
    }

    @Test
    void classIsGone() {
        this.changed.put(HERE + "TheirListener", null);
        assertEquals(Set.of("TheirListener"), this.look("OurListener"));
        assertEquals(Set.of("TheirListener"), this.look("OurBlock"));
    }

    @Test
    void methodIsGoneOrDifferent() {
        this.change("TheirBlock", node -> method(node, "turn").name = "rotate");
        assertEquals(Set.of("TheirBlock.turn(Ljava/lang/String;)I"), this.look("OurBlock"));
        this.changed.clear();
        this.change("TheirBlock", node -> method(node, "turn").desc = "(Ljava/lang/String;)J");
        assertEquals(Set.of("TheirBlock.turn(Ljava/lang/String;)I"), this.look("OurBlock"));
        this.changed.clear();
        this.change("TheirBlock", node -> method(node, "turn").access = Opcodes.ACC_PRIVATE);
        assertEquals(Set.of("TheirBlock.turn(Ljava/lang/String;)I"), this.look("OurBlock"));
        this.changed.clear();
        this.change("TheirBlock", node -> method(node, "help").access = Opcodes.ACC_PUBLIC);
        assertEquals(Set.of("TheirBlock.help()V"), this.look("OurBlock"));
    }

    @Test
    void methodMovedUpIsStillThere() {
        final MethodNode turn = method(this.read(HERE + "TheirBlock"), "turn");
        this.change("TheirBlock", node -> node.methods.removeIf(method -> method.name.equals("turn")));
        this.change("TheirBase", node -> node.methods.add(turn));
        assertEquals(Set.of(), this.look("OurBlock"));
    }

    @Test
    void fieldIsGoneOrDifferent() {
        this.change("TheirBlock", node -> node.fields.removeIf(field -> field.name.equals("speed")));
        assertEquals(Set.of("TheirBlock.speed I"), this.look("OurBlock"));
        this.changed.clear();
        this.change("TheirBlock", node -> node.fields.stream().filter(field -> field.name.equals("speed")).forEach(field -> field.access |= Opcodes.ACC_FINAL));
        assertEquals(Set.of("TheirBlock.speed I"), this.look("OurBlock"));
    }

    @Test
    void nothingMayBeExtendedOrOverriddenAnyMore() {
        this.change("TheirBlock", node -> node.access |= Opcodes.ACC_FINAL);
        assertEquals(Set.of("TheirBlock to extend"), this.look("OurBlock"));
        this.changed.clear();
        this.change("TheirBase", node -> method(node, "tick").access |= Opcodes.ACC_FINAL);
        assertEquals(Set.of("TheirBase.tick()V to override"), this.look("OurBlock"));
    }

    @Test
    void interfaceAsksForMore() {
        this.change("TheirListener", node -> node.methods.add(new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "off", "()V", null, null)));
        assertEquals(Set.of("TheirListener.off()V to implement"), this.look("OurListener"));
        // nor is it one for a lambda any more
        assertEquals(Set.of("TheirListener.on(LTheirBlock;)V for a lambda"), this.look("OurBlock"));
    }

    @Test
    void whatCannotBeReadIsTakenForThere() {
        // (a class above it that nobody can find: it may be in there)
        this.changed.put(HERE + "TheirBase", null);
        this.change("TheirBlock", node -> node.methods.removeIf(method -> method.name.equals("turn")));
        final UsedParts parts = new UsedParts(this::file, type -> type.equals(HERE + "TheirBlock"), type -> type.startsWith(HERE + "Our"));
        assertEquals(Map.of(), parts.look(this.file(HERE + "OurBlock")).missing());
    }

    // ------------------------------------------------------------------------------------------------------------

    /**
     * @return a mixin into {@link TheirBlock} with one method that has this annotation
     */
    private static byte[] mixin(final String desc, final String handler, final Object... values) {
        final ClassNode node = new ClassNode();
        node.visit(Opcodes.V21, Opcodes.ACC_ABSTRACT, HERE + "OurMixin", null, "java/lang/Object", null);
        final AnnotationNode mixin = new AnnotationNode("Lorg/spongepowered/asm/mixin/Mixin;");
        mixin.values = List.of("targets", List.of((HERE + "TheirBlock").replace('/', '.')));
        node.invisibleAnnotations = List.of(mixin);
        final MethodNode method = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_ABSTRACT, "aeroswashplate$handler", handler, null, null);
        final AnnotationNode annotation = new AnnotationNode("Lorg/spongepowered/asm/mixin/" + desc + ";");
        annotation.values = List.of(values);
        method.visibleAnnotations = List.of(annotation);
        node.methods.add(method);
        return write(node);
    }

    private static final String INFO = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;";

    private static AnnotationNode at(final String value, final String target) {
        final AnnotationNode at = new AnnotationNode("Lorg/spongepowered/asm/mixin/injection/At;");
        at.values = target != null ? List.of("value", value, "target", target) : List.of("value", value);
        return at;
    }

    @Test
    void placesOfMixins() {
        assertEquals(Set.of(), this.look(mixin("injection/Inject", "(Ljava/lang/String;" + INFO + ")V", "method", List.of("turn"), "at", List.of(at("HEAD", null)))));
        assertEquals(Set.of(), this.look(mixin("injection/Inject", "(" + INFO + ")V", "method", List.of("turn(Ljava/lang/String;)I"), "at", List.of(at("HEAD", null)))));
        assertEquals(Set.of("TheirBlock.spin"), this.look(mixin("injection/Inject", "(" + INFO + ")V", "method", List.of("spin"), "at", List.of(at("HEAD", null)))));
        // it can do without
        assertEquals(Set.of(), this.look(mixin("injection/Inject", "(" + INFO + ")V", "method", List.of("spin"), "at", List.of(at("HEAD", null)), "require", 0)));
        // the method takes something else now
        assertEquals(Set.of("TheirBlock.turn with the arguments of aeroswashplate$handler"),
                this.look(mixin("injection/Inject", "(I" + INFO + ")V", "method", List.of("turn"), "at", List.of(at("HEAD", null)))));
        // or does not call what it called
        assertEquals(Set.of(), this.look(mixin("injection/ModifyArg", "(I)I", "method", List.of("turn"), "at", at("INVOKE", "Ljava/lang/String;length()I"))));
        assertEquals(Set.of("TheirBlock where it calls Ljava/lang/String;trim()Ljava/lang/String;"),
                this.look(mixin("injection/ModifyArg", "(I)I", "method", List.of("turn"), "at", at("INVOKE", "Ljava/lang/String;trim()Ljava/lang/String;"))));
    }

    @Test
    void waysIn() {
        assertEquals(Set.of(), this.look(mixin("gen/Invoker", "()V", "value", "inside")));
        assertEquals(Set.of("TheirBlock.outside()V"), this.look(mixin("gen/Invoker", "()V", "value", "outside")));
        assertEquals(Set.of(), this.look(mixin("gen/Accessor", "()I", "value", "speed")));
        assertEquals(Set.of(), this.look(mixin("gen/Accessor", "(I)V", "value", "speed")));
        assertEquals(Set.of("TheirBlock.speed D"), this.look(mixin("gen/Accessor", "()D", "value", "speed")));
    }
}
