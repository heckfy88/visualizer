package com.demo.integrationmap.bytecode;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Small pattern checks on class bytes: which constructor parameter sets a field, and whether a method
 * is a trivial getter (only returns a field, as Kotlin and Lombok generate).
 */
public final class FieldOrigins {

    /** A constructor parameter that is stored into a field. */
    public record ConstructorParameter(String constructorDescriptor, int parameterIndex) {
    }

    private final ClassBytesSource source;
    private final Map<String, Optional<ClassNode>> nodes = new ConcurrentHashMap<>();

    public FieldOrigins(ClassBytesSource source) {
        this.source = source;
    }

    private Optional<ClassNode> node(String internalName) {
        return nodes.computeIfAbsent(internalName, name -> {
            byte[] bytes = source.read(name);
            if (bytes == null) {
                return Optional.empty();
            }
            ClassNode node = new ClassNode();
            new ClassReader(bytes).accept(node, ClassReader.SKIP_FRAMES);
            return Optional.of(node);
        });
    }

    /** Constructor parameters assigned straight to {@code owner.field} ({@code this.field = param}). */
    public List<ConstructorParameter> constructorParameters(String owner, String field) {
        List<ConstructorParameter> result = new ArrayList<>();
        Optional<ClassNode> node = node(owner);
        if (node.isEmpty()) {
            return result;
        }
        for (MethodNode method : node.get().methods) {
            if (!"<init>".equals(method.name)) {
                continue;
            }
            for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn.getOpcode() != Opcodes.PUTFIELD) {
                    continue;
                }
                FieldInsnNode put = (FieldInsnNode) insn;
                if (!put.owner.equals(owner) || !put.name.equals(field)) {
                    continue;
                }
                AbstractInsnNode value = previous(insn);
                if (value != null && value.getOpcode() == Opcodes.CHECKCAST) {
                    value = previous(value);
                }
                AbstractInsnNode target = value == null ? null : previous(value);
                if (value instanceof VarInsnNode load && isLoad(load.getOpcode())
                        && target instanceof VarInsnNode self && self.getOpcode() == Opcodes.ALOAD && self.var == 0) {
                    int param = parameterIndex(method.desc, load.var);
                    if (param >= 0) {
                        result.add(new ConstructorParameter(method.desc, param));
                    }
                }
            }
        }
        return result;
    }

    /**
     * @return the field a no-argument method only returns ({@code return this.field}), if it is that simple
     */
    public Optional<String> trivialGetterField(String owner, String name, String descriptor) {
        Optional<ClassNode> node = node(owner);
        if (node.isEmpty()) {
            return Optional.empty();
        }
        for (MethodNode method : node.get().methods) {
            if (!method.name.equals(name) || !method.desc.equals(descriptor)) {
                continue;
            }
            List<AbstractInsnNode> real = new ArrayList<>();
            for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn.getOpcode() >= 0) {
                    real.add(insn);
                }
            }
            if (real.size() == 3 && real.get(0) instanceof VarInsnNode self && self.var == 0
                    && real.get(1) instanceof FieldInsnNode get && get.getOpcode() == Opcodes.GETFIELD
                    && get.owner.equals(owner) && real.get(2).getOpcode() == Opcodes.ARETURN) {
                return Optional.of(get.name);
            }
            return Optional.empty();
        }
        return Optional.empty();
    }

    private static boolean isLoad(int opcode) {
        return opcode >= Opcodes.ILOAD && opcode <= Opcodes.ALOAD;
    }

    private static AbstractInsnNode previous(AbstractInsnNode insn) {
        AbstractInsnNode p = insn.getPrevious();
        while (p != null && p.getOpcode() < 0) {
            p = p.getPrevious();
        }
        return p;
    }

    private static int parameterIndex(String descriptor, int slot) {
        Type[] args = Type.getArgumentTypes(descriptor);
        int current = 1;
        for (int i = 0; i < args.length; i++) {
            if (current == slot) {
                return i;
            }
            current += args[i].getSize();
        }
        return -1;
    }
}
