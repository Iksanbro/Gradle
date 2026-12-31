package io.github.iksanbro.aeroswashplate.requirements;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.MultiANewArrayInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;

/**
 * Finds out whether another mod still has all the classes, methods and fields that this one uses, and the places its mixins go to. It only reads
 * the classes, none of them is loaded.
 * <p>
 * A version that came out after this mod may lack some of them. The game would crash then: at once because of a mixin, or any time later when
 * something is called that is gone.
 */
public final class UsedParts {
    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/";
    private static final String LAMBDAS = "java/lang/invoke/LambdaMetafactory";
    /**
     * What {@link #method} and {@link #field} find if nobody can tell, because some class above it cannot be read
     */
    private static final Member UNKNOWN = new Member("", 0);

    /**
     * @param owner the class it is declared in
     */
    private record Member(String owner, int access) {
    }

    /**
     * @param type    a class of this mod
     * @param missing what it uses that is gone, and which class of the other mod that belonged to
     */
    public record Use(String type, Map<String, String> missing) {
    }

    private final Function<String, byte @Nullable []> files;
    private final Predicate<String> looks;
    private final Predicate<String> ours;
    private final Map<String, Optional<ClassNode>> shapes = new HashMap<>();
    private final Map<String, Optional<ClassNode>> bodies = new HashMap<>();
    private Map<String, String> missing = new LinkedHashMap<>();

    /**
     * @param files the class file of a class, null if it is not there
     * @param looks which classes belong to the other mods, all with slashes
     * @param ours  and which to this one
     */
    public UsedParts(final Function<String, byte @Nullable []> files, final Predicate<String> looks, final Predicate<String> ours) {
        this.files = files;
        this.looks = looks;
        this.ours = ours;
    }

    /**
     * @param file a class file of this mod
     */
    public Use look(final byte[] file) {
        this.missing = new LinkedHashMap<>();
        final ClassNode type = read(file, ClassReader.SKIP_FRAMES);
        final AnnotationNode mixin = annotation(type.visibleAnnotations, type.invisibleAnnotations, MIXIN + "Mixin;");
        this.above(type);
        for (final FieldNode field : type.fields) {
            this.types(Type.getType(field.desc));
        }
        for (final MethodNode method : type.methods) {
            this.types(Type.getMethodType(method.desc));
            this.code(type, method);
        }
        final List<String> targets = new ArrayList<>();
        if (mixin != null) {
            values(mixin, "value").forEach(target -> targets.add(((Type) target).getInternalName()));
            values(mixin, "targets").forEach(target -> targets.add(((String) target).replace('.', '/')));
            targets.forEach(target -> this.into(type, target));
        }
        if ((type.access & Opcodes.ACC_INTERFACE) == 0 && ((type.access & Opcodes.ACC_ABSTRACT) == 0 || mixin != null)) {
            this.implemented(type, targets);
        }
        return new Use(type.name, this.missing);
    }

    private void misses(final String owner, final String what) {
        this.missing.put(owner.replace('/', '.') + what, owner);
    }

    // ------------------------------------------------------------------------------------------------------------
    // classes
    // ------------------------------------------------------------------------------------------------------------

    private static ClassNode read(final byte[] file, final int flags) {
        final ClassNode node = new ClassNode();
        new ClassReader(file).accept(node, flags);
        return node;
    }

    /**
     * @return a class without the code of its methods, null if nobody knows it
     */
    private @Nullable ClassNode shape(final String type) {
        return this.shapes.computeIfAbsent(type, key -> Optional.ofNullable(this.files.apply(key))
                .map(file -> read(file, ClassReader.SKIP_CODE))).orElse(null);
    }

    private @Nullable ClassNode body(final String type) {
        return this.bodies.computeIfAbsent(type, key -> Optional.ofNullable(this.files.apply(key))
                .map(file -> read(file, ClassReader.SKIP_FRAMES))).orElse(null);
    }

    /**
     * @return the class, null if it is not one of those to look for, or is gone
     */
    private @Nullable ClassNode type(final String name) {
        if (!this.looks.test(name)) {
            return null;
        }
        final ClassNode shape = this.shape(name);
        if (shape == null) {
            this.misses(name, "");
        }
        return shape;
    }

    private void types(final Type type) {
        switch (type.getSort()) {
            case Type.ARRAY -> this.types(type.getElementType());
            case Type.OBJECT -> this.type(type.getInternalName());
            case Type.METHOD -> {
                this.types(type.getReturnType());
                Stream.of(type.getArgumentTypes()).forEach(this::types);
            }
            default -> {
            }
        }
    }

    /**
     * What a class of ours extends and implements, and what it overrides.
     */
    private void above(final ClassNode type) {
        final ClassNode extended = type.superName != null ? this.type(type.superName) : null;
        if (extended != null && (extended.access & (Opcodes.ACC_FINAL | Opcodes.ACC_INTERFACE)) != 0) {
            this.misses(type.superName, " to extend");
        }
        for (final String name : type.interfaces) {
            final ClassNode implemented = this.type(name);
            if (implemented != null && (implemented.access & Opcodes.ACC_INTERFACE) == 0) {
                this.misses(name, " to implement");
            }
        }
        for (final MethodNode method : type.methods) {
            if ((method.access & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) != 0 || method.name.startsWith("<")) {
                continue;
            }
            for (String name = type.superName; name != null; ) {
                final ClassNode shape = this.shape(name);
                final MethodNode overridden = shape != null ? declared(shape, method.name, method.desc) : null;
                if (overridden != null && (overridden.access & Opcodes.ACC_FINAL) != 0 && (overridden.access & Opcodes.ACC_PRIVATE) == 0 && this.looks.test(name)) {
                    this.misses(name, "." + method.name + method.desc + " to override");
                }
                name = shape != null ? shape.superName : null;
            }
        }
    }

    /**
     * A later version may ask for more methods of whoever implements its interfaces.
     *
     * @param targets the classes that get to be like {@code type}, if it is a mixin
     */
    private void implemented(final ClassNode type, final List<String> targets) {
        for (final String above : this.allAbove(type.name, type)) {
            final ClassNode shape = this.looks.test(above) ? this.shape(above) : null;
            if (shape == null) {
                continue;
            }
            for (final MethodNode method : shape.methods) {
                if ((method.access & Opcodes.ACC_ABSTRACT) == 0) {
                    continue;
                }
                if (!this.isImplemented(type.name, type, method)
                        && (targets.isEmpty() || !targets.stream().allMatch(target -> this.isImplemented(target, null, method)))) {
                    this.misses(above, "." + method.name + method.desc + " to implement");
                }
            }
        }
    }

    private boolean isImplemented(final String start, @Nullable final ClassNode itself, final MethodNode method) {
        for (final String name : this.allAbove(start, itself)) {
            final ClassNode shape = itself != null && name.equals(start) ? itself : this.shape(name);
            if (shape == null) {
                return true;
            }
            final MethodNode found = declared(shape, method.name, method.desc);
            if (found != null && (found.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_STATIC)) == 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * @return a class, all it extends and all it implements
     */
    private Set<String> allAbove(final String start, @Nullable final ClassNode itself) {
        final Set<String> result = new LinkedHashSet<>();
        final Deque<String> left = new ArrayDeque<>(List.of(start));
        while (!left.isEmpty()) {
            final String name = left.poll();
            if (!result.add(name)) {
                continue;
            }
            final ClassNode shape = itself != null && name.equals(start) ? itself : this.shape(name);
            if (shape != null) {
                if (shape.superName != null) {
                    left.add(shape.superName);
                }
                left.addAll(shape.interfaces);
            }
        }
        return result;
    }

    private static @Nullable MethodNode declared(final ClassNode type, final String name, final String desc) {
        for (final MethodNode method : type.methods) {
            if (method.name.equals(name) && method.desc.equals(desc)) {
                return method;
            }
        }
        return null;
    }

    private static @Nullable FieldNode declared(final ClassNode type, final String name) {
        for (final FieldNode field : type.fields) {
            if (field.name.equals(name)) {
                return field;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------------------------
    // code
    // ------------------------------------------------------------------------------------------------------------

    private void code(final ClassNode type, final MethodNode method) {
        // (a switch over an enum does without the values it does not find)
        final boolean lenient = method.tryCatchBlocks.stream().anyMatch(block -> "java/lang/NoSuchFieldError".equals(block.type));
        for (final AbstractInsnNode instruction : method.instructions) {
            switch (instruction) {
                case final MethodInsnNode call -> this.call(type, call.owner, call.name, call.desc, call.getOpcode() == Opcodes.INVOKESTATIC, call.itf);
                case final FieldInsnNode use -> {
                    if (!lenient) {
                        this.use(type, use.owner, use.name, use.desc, use.getOpcode() == Opcodes.GETSTATIC || use.getOpcode() == Opcodes.PUTSTATIC,
                                use.getOpcode() == Opcodes.PUTFIELD || use.getOpcode() == Opcodes.PUTSTATIC);
                    }
                }
                case final TypeInsnNode use -> {
                    final Type used = Type.getObjectType(use.desc);
                    this.types(used);
                    if (use.getOpcode() == Opcodes.NEW && this.looks.test(use.desc)) {
                        final ClassNode shape = this.shape(use.desc);
                        if (shape != null && (shape.access & Opcodes.ACC_ABSTRACT) != 0) {
                            this.misses(use.desc, " to create");
                        }
                    }
                }
                case final LdcInsnNode constant when constant.cst instanceof final Type used -> this.types(used);
                case final MultiANewArrayInsnNode use -> this.types(Type.getType(use.desc));
                case final InvokeDynamicInsnNode lambda -> this.lambda(type, lambda);
                default -> {
                }
            }
        }
    }

    private void call(final ClassNode from, final String owner, final String name, final String desc, final boolean isStatic, final boolean isInterface) {
        this.types(Type.getMethodType(desc));
        if (owner.startsWith("[")) {
            this.types(Type.getObjectType(owner));
            return;
        }
        final ClassNode type = this.type(owner);
        if (type != null && isInterface != ((type.access & Opcodes.ACC_INTERFACE) != 0)) {
            this.misses(owner, "." + name + desc);
        } else if (type != null || this.ours.test(owner)) {
            this.member(from, owner, this.method(owner, name, desc), "." + name + desc, isStatic, false);
        }
    }

    private void use(final ClassNode from, final String owner, final String name, final String desc, final boolean isStatic, final boolean isSet) {
        this.types(Type.getType(desc));
        if (this.type(owner) != null || this.ours.test(owner)) {
            this.member(from, owner, this.field(owner, name, desc), "." + name + " " + desc, isStatic, isSet);
        }
    }

    /**
     * @param owner a class of the other mods, or one of ours that may get it from one of those
     * @param found the method or field it uses
     */
    private void member(final ClassNode from, final String owner, @Nullable final Member found, final String what, final boolean isStatic, final boolean isSet) {
        if (found == null) {
            this.allAbove(owner, null).stream().filter(this.looks).findFirst().ifPresent(theirs -> this.misses(theirs, what));
        } else if (found != UNKNOWN && this.looks.test(found.owner()) && (isStatic != ((found.access() & Opcodes.ACC_STATIC) != 0)
                || isSet && (found.access() & Opcodes.ACC_FINAL) != 0 || (found.access() & Opcodes.ACC_PUBLIC) == 0
                && ((found.access() & Opcodes.ACC_PROTECTED) == 0 || !this.allAbove(from.name, from).contains(found.owner())))) {
            this.misses(found.owner(), what);
        }
    }

    /**
     * @return a method, wherever above that class it is
     */
    private @Nullable Member method(final String owner, final String name, final String desc) {
        final boolean isConstructor = name.startsWith("<");
        boolean isKnown = true;
        for (final String above : isConstructor ? Set.of(owner) : this.allAbove(owner, null)) {
            final ClassNode shape = this.shape(above);
            final MethodNode method = shape != null ? declared(shape, name, desc) : null;
            if (method != null) {
                return new Member(above, method.access);
            }
            isKnown &= shape != null;
        }
        return isKnown ? null : UNKNOWN;
    }

    private @Nullable Member field(final String owner, final String name, final String desc) {
        boolean isKnown = true;
        for (final String above : this.allAbove(owner, null)) {
            final ClassNode shape = this.shape(above);
            final FieldNode field = shape != null ? declared(shape, name) : null;
            if (field != null && field.desc.equals(desc)) {
                return new Member(above, field.access);
            }
            isKnown &= shape != null;
        }
        return isKnown ? null : UNKNOWN;
    }

    private void lambda(final ClassNode type, final InvokeDynamicInsnNode lambda) {
        this.types(Type.getMethodType(lambda.desc));
        for (final Object argument : lambda.bsmArgs) {
            if (argument instanceof final Type used) {
                this.types(used);
            } else if (argument instanceof final Handle handle && handle.getDesc().startsWith("(")) {
                this.call(type, handle.getOwner(), handle.getName(), handle.getDesc(), handle.getTag() == Opcodes.H_INVOKESTATIC, handle.isInterface());
            }
        }
        final String implemented = Type.getReturnType(lambda.desc).getInternalName();
        if (!lambda.bsm.getOwner().equals(LAMBDAS) || !this.looks.test(implemented) || this.shape(implemented) == null) {
            return;
        }
        // the only method of that interface without code has to be the same
        boolean isThere = false;
        boolean isKnown = true;
        final Set<String> open = new HashSet<>();
        for (final String above : this.allAbove(implemented, null)) {
            final ClassNode shape = this.shape(above);
            if (shape == null) {
                isKnown = false;
                continue;
            }
            for (final MethodNode method : (shape.access & Opcodes.ACC_INTERFACE) != 0 ? shape.methods : List.<MethodNode>of()) {
                if ((method.access & Opcodes.ACC_ABSTRACT) != 0 && !this.isImplemented(implemented, null, method)) {
                    open.add(method.name);
                    isThere |= method.name.equals(lambda.name) && method.desc.equals(((Type) lambda.bsmArgs[0]).getDescriptor());
                }
            }
        }
        if (isKnown && (!isThere || open.size() != 1)) {
            this.misses(implemented, "." + lambda.name + lambda.bsmArgs[0] + " for a lambda");
        }
    }

    // ------------------------------------------------------------------------------------------------------------
    // mixins
    // ------------------------------------------------------------------------------------------------------------

    /**
     * Looks for the places a mixin goes to.
     */
    private void into(final ClassNode mixin, final String target) {
        if (!this.looks.test(target)) {
            return;
        }
        final ClassNode type = this.body(target);
        if (type == null) {
            this.misses(target, "");
            return;
        }
        for (final FieldNode field : mixin.fields) {
            if (annotation(field.visibleAnnotations, field.invisibleAnnotations, MIXIN + "Shadow;") != null) {
                this.shadow(type, field.name, field.desc);
            }
        }
        for (final MethodNode method : mixin.methods) {
            for (final AnnotationNode annotation : Stream.of(method.visibleAnnotations, method.invisibleAnnotations)
                    .filter(Objects::nonNull).flatMap(Collection::stream).toList()) {
                if (annotation.desc.equals(MIXIN + "Shadow;")) {
                    if (declared(type, method.name, method.desc) == null) {
                        this.misses(target, "." + method.name + method.desc);
                    }
                } else if (annotation.desc.equals(MIXIN + "gen/Accessor;")) {
                    final Type returned = Type.getReturnType(method.desc);
                    this.shadow(type, (String) values(annotation, "value").getFirst(),
                            (returned.getSort() == Type.VOID ? Type.getArgumentTypes(method.desc)[0] : returned).getDescriptor());
                } else if (annotation.desc.equals(MIXIN + "gen/Invoker;")) {
                    final String name = (String) values(annotation, "value").getFirst();
                    if (declared(type, name, method.desc) == null) {
                        this.misses(target, "." + name + method.desc);
                    }
                } else if (!values(annotation, "method").isEmpty()) {
                    this.inject(type, method, annotation);
                }
            }
        }
    }

    private void shadow(final ClassNode type, final String name, final String desc) {
        final FieldNode field = declared(type, name);
        if (field == null || !field.desc.equals(desc)) {
            this.misses(type.name, "." + name + " " + desc);
        }
    }

    /**
     * @param handler    what is put into {@code type}
     * @param annotation and where
     */
    private void inject(final ClassNode type, final MethodNode handler, final AnnotationNode annotation) {
        final List<Object> require = values(annotation, "require");
        if (!require.isEmpty() && require.getFirst().equals(0)) {
            // it can do without
            return;
        }
        final List<Object> places = values(annotation, "at");
        final List<String> wanted = new ArrayList<>();
        for (final Object place : places) {
            values((AnnotationNode) place, "target").forEach(instruction -> wanted.add((String) instruction));
        }
        int found = 0;
        for (final Object selected : values(annotation, "method")) {
            final String selector = (String) selected;
            final int arguments = selector.indexOf('(');
            final String name = arguments < 0 ? selector : selector.substring(0, arguments);
            final List<MethodNode> methods = type.methods.stream()
                    .filter(method -> method.name.equals(name) && (arguments < 0 || method.desc.equals(selector.substring(arguments)))).toList();
            if (methods.isEmpty()) {
                this.misses(type.name, "." + selector);
            }
            for (final MethodNode method : methods) {
                if (annotation.desc.equals(MIXIN + "injection/Inject;") && !takes(handler, method)) {
                    this.misses(type.name, "." + method.name + " with the arguments of " + handler.name);
                }
                for (final AbstractInsnNode instruction : method.instructions) {
                    if (instruction instanceof final MethodInsnNode call && wanted.contains("L" + call.owner + ";" + call.name + call.desc)) {
                        found++;
                    }
                }
            }
        }
        if (!wanted.isEmpty() && found == 0) {
            this.misses(type.name, " where it calls " + String.join(", ", wanted));
        }
    }

    /**
     * @return whether a handler can be called with the arguments of a method: with all of them, or with none
     */
    private static boolean takes(final MethodNode handler, final MethodNode method) {
        final Type[] taken = Type.getArgumentTypes(handler.desc);
        final Type[] given = Type.getArgumentTypes(method.desc);
        if (taken.length > 0 && taken[0].getInternalName().startsWith("org/spongepowered/asm/mixin/injection/callback/")) {
            return true;
        }
        if (taken.length <= given.length) {
            return false;
        }
        for (int i = 0; i < given.length; i++) {
            if (!taken[i].equals(given[i])) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------------------------------------------------

    private static @Nullable AnnotationNode annotation(@Nullable final List<AnnotationNode> visible, @Nullable final List<AnnotationNode> invisible, final String desc) {
        return Stream.of(Optional.ofNullable(visible), Optional.ofNullable(invisible)).flatMap(Optional::stream).flatMap(Collection::stream)
                .filter(annotation -> annotation.desc.equals(desc)).findFirst().orElse(null);
    }

    /**
     * @return what an annotation says there, as a list: empty if it says nothing
     */
    @SuppressWarnings("unchecked")
    private static List<Object> values(final AnnotationNode annotation, final String name) {
        for (int i = 0; annotation.values != null && i < annotation.values.size(); i += 2) {
            if (annotation.values.get(i).equals(name)) {
                return annotation.values.get(i + 1) instanceof final List<?> list ? (List<Object>) list : List.of(annotation.values.get(i + 1));
            }
        }
        return List.of();
    }
}
