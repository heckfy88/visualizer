package com.demo.integrationmap.bytecode;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A cheap, one-pass index of app classes: per method, the calls it makes in bytecode order, the
 * lambdas it creates, the nested classes it instantiates, and which calls are Kafka sends.
 * <p>
 * Classes are read as bytes through a {@link ClassBytesSource}, never loaded.
 */
public final class BytecodeIndex {

    public static final String KAFKA_OPERATIONS = "org/springframework/kafka/core/KafkaOperations";

    /** One thing a method does that matters for the call graph, in bytecode order. */
    public sealed interface Step permits Invoke, Instantiate {
    }

    /**
     * A method call, or a lambda/method reference (as a call to its implementation method).
     *
     * @param sendOrdinal index among the method's Kafka sends, or -1 when this isn't a send
     */
    public record Invoke(int opcode, String owner, String name, String descriptor, boolean itf, int line,
                         int sendOrdinal) implements Step {
        public MethodRef ref() {
            return new MethodRef(owner, name, descriptor);
        }
    }

    /** {@code new X} or {@code X.INSTANCE} of a class; nested app classes are followed into. */
    public record Instantiate(String type, int line) implements Step {
    }

    /** What the index knows about one class. */
    public static final class ClassModel {
        private final String name;
        private final String superName;
        private final List<String> interfaces;
        private final int access;
        private boolean anonymous;
        private final Map<String, MethodModel> methods = new LinkedHashMap<>();

        ClassModel(String name, String superName, List<String> interfaces, int access) {
            this.name = name;
            this.superName = superName;
            this.interfaces = interfaces;
            this.access = access;
        }

        public String name() {
            return name;
        }

        public String superName() {
            return superName;
        }

        public List<String> interfaces() {
            return interfaces;
        }

        public boolean isInterface() {
            return (access & Opcodes.ACC_INTERFACE) != 0;
        }

        public boolean isAnonymous() {
            return anonymous;
        }

        /** Nested, local, anonymous or synthetic classes (Java inner classes, Kotlin lambdas, coroutines). */
        public boolean isNested() {
            return name.indexOf('$') >= 0 || anonymous || (access & Opcodes.ACC_SYNTHETIC) != 0;
        }

        public Collection<MethodModel> methods() {
            return Collections.unmodifiableCollection(methods.values());
        }

        public MethodModel method(String methodName, String descriptor) {
            return methods.get(methodName + descriptor);
        }
    }

    /** What the index knows about one method. */
    public static final class MethodModel {
        private final MethodRef ref;
        private final int access;
        private int firstLine = -1;
        private int sendCount;
        private final List<Step> steps = new ArrayList<>();

        MethodModel(MethodRef ref, int access) {
            this.ref = ref;
            this.access = access;
        }

        public MethodRef ref() {
            return ref;
        }

        public int firstLine() {
            return firstLine;
        }

        public int sendCount() {
            return sendCount;
        }

        public List<Step> steps() {
            return Collections.unmodifiableList(steps);
        }

        public boolean hasCode() {
            return (access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0;
        }

        public boolean isStatic() {
            return (access & Opcodes.ACC_STATIC) != 0;
        }
    }

    private final ClassBytesSource source;
    private final TypeHierarchy hierarchy;
    private final Map<String, ClassModel> classes = new LinkedHashMap<>();
    private final Map<String, List<ClassModel>> subtypeCache = new ConcurrentHashMap<>();
    private final List<String> failures = new ArrayList<>();

    private BytecodeIndex(ClassBytesSource source) {
        this.source = source;
        this.hierarchy = new TypeHierarchy(source);
    }

    /**
     * Indexes the given app classes.
     *
     * @param appClassNames binary names ({@code com.demo.Foo$Bar}) of the classes that count as app code
     */
    public static BytecodeIndex build(ClassBytesSource source, Collection<String> appClassNames) {
        BytecodeIndex index = new BytecodeIndex(source);
        for (String className : appClassNames) {
            String internal = className.replace('.', '/');
            try {
                byte[] bytes = source.read(internal);
                if (bytes == null) {
                    index.failures.add(className + ": class file not found");
                    continue;
                }
                new ClassReader(bytes).accept(index.new Indexer(), ClassReader.SKIP_FRAMES);
            } catch (RuntimeException e) {
                index.failures.add(className + ": " + e);
            }
        }
        return index;
    }

    public ClassBytesSource source() {
        return source;
    }

    public TypeHierarchy hierarchy() {
        return hierarchy;
    }

    /** Classes that could not be read, with the reason. */
    public List<String> failures() {
        return Collections.unmodifiableList(failures);
    }

    public Collection<ClassModel> classes() {
        return Collections.unmodifiableCollection(classes.values());
    }

    public ClassModel appClass(String internalName) {
        return classes.get(internalName);
    }

    public boolean isApp(String internalName) {
        return classes.containsKey(internalName);
    }

    public MethodModel method(MethodRef ref) {
        ClassModel model = classes.get(ref.owner());
        return model == null ? null : model.method(ref.name(), ref.descriptor());
    }

    /** Methods that contain at least one Kafka send. */
    public List<MethodModel> methodsWithSends() {
        List<MethodModel> result = new ArrayList<>();
        for (ClassModel model : classes.values()) {
            for (MethodModel method : model.methods.values()) {
                if (method.sendCount > 0) {
                    result.add(method);
                }
            }
        }
        return result;
    }

    /**
     * App methods a call can land in. Static and special calls go to the declaration (searching up
     * the app superclasses); virtual and interface calls also go to every override in app subtypes.
     * Calls on non-app types are not followed.
     */
    public Set<MethodRef> resolve(Invoke call) {
        Set<MethodRef> targets = new LinkedHashSet<>();
        ClassModel owner = classes.get(call.owner());
        if (owner == null) {
            return targets;
        }
        MethodModel declared = findDeclared(owner, call.name(), call.descriptor());
        if (declared != null && declared.hasCode()) {
            targets.add(declared.ref());
        }
        if (call.opcode() == Opcodes.INVOKEVIRTUAL || call.opcode() == Opcodes.INVOKEINTERFACE) {
            for (ClassModel sub : appSubtypes(call.owner())) {
                MethodModel override = sub.method(call.name(), call.descriptor());
                if (override != null && override.hasCode()) {
                    targets.add(override.ref());
                }
            }
        }
        return targets;
    }

    private MethodModel findDeclared(ClassModel start, String name, String descriptor) {
        ClassModel current = start;
        int guard = 0;
        while (current != null && guard++ < 50) {
            MethodModel method = current.method(name, descriptor);
            if (method != null) {
                return method;
            }
            current = current.superName == null ? null : classes.get(current.superName);
        }
        // default methods of app interfaces
        for (String itf : start.interfaces) {
            ClassModel itfModel = classes.get(itf);
            if (itfModel != null) {
                MethodModel method = findDeclared(itfModel, name, descriptor);
                if (method != null) {
                    return method;
                }
            }
        }
        return null;
    }

    /** App classes (other than the type itself) that extend or implement the type. */
    public List<ClassModel> appSubtypes(String internalName) {
        return subtypeCache.computeIfAbsent(internalName, type -> {
            List<ClassModel> result = new ArrayList<>();
            for (ClassModel model : classes.values()) {
                if (!model.name.equals(type) && hierarchy.isSubtypeOf(model.name, type)) {
                    result.add(model);
                }
            }
            return result;
        });
    }

    private boolean isKafkaSend(String owner, String name) {
        return ("send".equals(name) || "sendDefault".equals(name)) && hierarchy.isSubtypeOf(owner, KAFKA_OPERATIONS);
    }

    private final class Indexer extends ClassVisitor {
        private ClassModel model;

        Indexer() {
            super(Opcodes.ASM9);
        }

        @Override
        public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
            model = new ClassModel(name, superName, interfaces == null ? List.of() : List.of(interfaces), access);
            classes.put(name, model);
            hierarchy.register(new TypeHierarchy.Header(name, superName, model.interfaces, access));
        }

        @Override
        public void visitInnerClass(String name, String outerName, String innerName, int access) {
            if (name.equals(model.name) && innerName == null) {
                model.anonymous = true;
            }
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
            MethodModel method = new MethodModel(new MethodRef(model.name, name, descriptor), access);
            model.methods.put(name + descriptor, method);
            return new MethodVisitor(Opcodes.ASM9) {
                private int line = -1;

                @Override
                public void visitLineNumber(int lineNumber, Label start) {
                    line = lineNumber;
                    if (method.firstLine < 0 || lineNumber < method.firstLine) {
                        method.firstLine = lineNumber;
                    }
                }

                @Override
                public void visitMethodInsn(int opcode, String owner, String callName, String callDescriptor, boolean itf) {
                    int ordinal = -1;
                    if (isKafkaSend(owner, callName)) {
                        ordinal = method.sendCount++;
                    }
                    method.steps.add(new Invoke(opcode, owner, callName, callDescriptor, itf, line, ordinal));
                }

                @Override
                public void visitInvokeDynamicInsn(String indyName, String indyDescriptor, Handle bootstrap, Object... args) {
                    if (!"java/lang/invoke/LambdaMetafactory".equals(bootstrap.getOwner())) {
                        return;
                    }
                    for (Object arg : args) {
                        if (arg instanceof Handle handle) {
                            method.steps.add(new Invoke(opcodeOf(handle), handle.getOwner(), handle.getName(),
                                    handle.getDesc(), handle.isInterface(), line, -1));
                        }
                    }
                }

                @Override
                public void visitTypeInsn(int opcode, String type) {
                    if (opcode == Opcodes.NEW) {
                        method.steps.add(new Instantiate(type, line));
                    }
                }

                @Override
                public void visitFieldInsn(int opcode, String owner, String fieldName, String fieldDescriptor) {
                    // Kotlin non-capturing lambdas and objects are singletons: Foo$bar$1.INSTANCE
                    if (opcode == Opcodes.GETSTATIC && "INSTANCE".equals(fieldName) && owner.indexOf('$') >= 0) {
                        method.steps.add(new Instantiate(owner, line));
                    }
                }
            };
        }
    }

    private static int opcodeOf(Handle handle) {
        return switch (handle.getTag()) {
            case Opcodes.H_INVOKESTATIC -> Opcodes.INVOKESTATIC;
            case Opcodes.H_INVOKESPECIAL, Opcodes.H_NEWINVOKESPECIAL -> Opcodes.INVOKESPECIAL;
            case Opcodes.H_INVOKEINTERFACE -> Opcodes.INVOKEINTERFACE;
            default -> Opcodes.INVOKEVIRTUAL;
        };
    }
}
