package com.demo.integrationmap.bytecode;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LineNumberNode;
import org.objectweb.asm.tree.LocalVariableNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.Frame;
import org.objectweb.asm.tree.analysis.SourceInterpreter;
import org.objectweb.asm.tree.analysis.SourceValue;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Works out, for each Kafka send in app code, where the topic and the payload come from. Runs the ASM
 * {@link Analyzer} with a {@link SourceInterpreter} only on methods the index found sends in.
 */
public final class SendSiteAnalyzer {

    private static final String PRODUCER_RECORD = "org/apache/kafka/clients/producer/ProducerRecord";
    private static final String MESSAGE = "org/springframework/messaging/Message";
    private static final String STRING = "java/lang/String";

    private final BytecodeIndex index;

    public SendSiteAnalyzer(BytecodeIndex index) {
        this.index = index;
    }

    /** Analyzes every send the index found. Problems per method are returned in {@code failures}. */
    public List<SendSite> analyzeAll(List<String> failures) {
        Map<String, List<BytecodeIndex.MethodModel>> byClass = new LinkedHashMap<>();
        for (BytecodeIndex.MethodModel method : index.methodsWithSends()) {
            byClass.computeIfAbsent(method.ref().owner(), k -> new ArrayList<>()).add(method);
        }
        List<SendSite> result = new ArrayList<>();
        for (Map.Entry<String, List<BytecodeIndex.MethodModel>> entry : byClass.entrySet()) {
            byte[] bytes = index.source().read(entry.getKey());
            if (bytes == null) {
                failures.add(entry.getKey() + ": class file not found");
                continue;
            }
            ClassNode classNode = new ClassNode();
            new ClassReader(bytes).accept(classNode, 0);
            for (BytecodeIndex.MethodModel model : entry.getValue()) {
                MethodNode methodNode = find(classNode, model.ref());
                if (methodNode == null) {
                    failures.add(model.ref() + ": method not found");
                    continue;
                }
                try {
                    result.addAll(analyze(classNode.name, methodNode, model.ref()));
                } catch (AnalyzerException | RuntimeException e) {
                    failures.add(model.ref() + ": " + e.getMessage());
                }
            }
        }
        return result;
    }

    private static MethodNode find(ClassNode classNode, MethodRef ref) {
        for (MethodNode m : classNode.methods) {
            if (m.name.equals(ref.name()) && m.desc.equals(ref.descriptor())) {
                return m;
            }
        }
        return null;
    }

    private List<SendSite> analyze(String owner, MethodNode method, MethodRef ref) throws AnalyzerException {
        Frame<SourceValue>[] frames = new Analyzer<>(new SourceInterpreter()).analyze(owner, method);
        Tracer tracer = new Tracer(owner, method, frames);
        List<SendSite> sites = new ArrayList<>();
        int ordinal = 0;
        int line = -1;
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof LineNumberNode lineNode) {
                line = lineNode.line;
                continue;
            }
            if (!(insn instanceof MethodInsnNode call)) {
                continue;
            }
            if (!("send".equals(call.name) || "sendDefault".equals(call.name))
                    || !index.hierarchy().isSubtypeOf(call.owner, BytecodeIndex.KAFKA_OPERATIONS)) {
                continue;
            }
            sites.add(tracer.site(ref, ordinal++, line, call));
        }
        return sites;
    }

    /** Traces values within one analyzed method. */
    private static final class Tracer {
        private final String owner;
        private final MethodNode method;
        private final Frame<SourceValue>[] frames;
        private final boolean isStatic;

        Tracer(String owner, MethodNode method, Frame<SourceValue>[] frames) {
            this.owner = owner;
            this.method = method;
            this.frames = frames;
            this.isStatic = (method.access & Opcodes.ACC_STATIC) != 0;
        }

        SendSite site(MethodRef ref, int ordinal, int line, MethodInsnNode call) {
            Frame<SourceValue> frame = frame(call);
            Type[] args = Type.getArgumentTypes(call.desc);
            if (frame == null) {
                return new SendSite(ref, ordinal, line, call.name, call.desc,
                        new ValueExpr.Unknown("unreachable code"), new ValueExpr.Unknown("unreachable code"), null);
            }
            int size = frame.getStackSize();
            SourceValue receiver = frame.getStack(size - args.length - 1);
            ValueExpr template = trace(receiver, 0);

            ValueExpr topic;
            String payloadType = null;
            if ("sendDefault".equals(call.name)) {
                topic = new ValueExpr.Unknown("sendDefault uses the template's default topic");
                if (args.length > 0) {
                    payloadType = className(typeOf(frame.getStack(size - 1), 0));
                }
            } else if (args.length >= 2 && args[0].getSort() == Type.OBJECT && STRING.equals(args[0].getInternalName())) {
                topic = trace(frame.getStack(size - args.length), 0);
                payloadType = className(typeOf(frame.getStack(size - 1), 0));
            } else if (args.length == 1 && PRODUCER_RECORD.equals(args[0].getInternalName())) {
                ProducerRecordArgs record = producerRecord(frame.getStack(size - 1));
                if (record == null) {
                    topic = new ValueExpr.Unknown("the ProducerRecord is built somewhere else");
                } else {
                    topic = record.topic;
                    payloadType = record.payloadType;
                }
            } else if (args.length == 1 && MESSAGE.equals(args[0].getInternalName())) {
                topic = new ValueExpr.Unknown("send(Message): the topic is in a message header");
            } else {
                topic = new ValueExpr.Unknown("unsupported send overload " + call.desc);
            }
            return new SendSite(ref, ordinal, line, call.name, call.desc, topic, template, payloadType);
        }

        private record ProducerRecordArgs(ValueExpr topic, String payloadType) {
        }

        /** Finds {@code new ProducerRecord(...)} behind the value and reads its topic and value arguments. */
        private ProducerRecordArgs producerRecord(SourceValue value) {
            AbstractInsnNode newInsn = findNew(value, PRODUCER_RECORD, 0);
            if (newInsn == null) {
                return null;
            }
            for (AbstractInsnNode insn = newInsn.getNext(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode init && init.getOpcode() == Opcodes.INVOKESPECIAL
                        && PRODUCER_RECORD.equals(init.owner) && "<init>".equals(init.name)) {
                    Frame<SourceValue> frame = frame(init);
                    if (frame == null) {
                        continue;
                    }
                    Type[] args = Type.getArgumentTypes(init.desc);
                    int size = frame.getStackSize();
                    SourceValue receiver = frame.getStack(size - args.length - 1);
                    if (!comesFrom(receiver, newInsn, 0)) {
                        continue;
                    }
                    ValueExpr topic = trace(frame.getStack(size - args.length), 0);
                    int valueIndex = args.length - 1;
                    if (args[valueIndex].getSort() == Type.OBJECT && "java/lang/Iterable".equals(args[valueIndex].getInternalName())) {
                        valueIndex--; // trailing headers
                    }
                    String payloadType = className(typeOf(frame.getStack(size - args.length + valueIndex), 0));
                    return new ProducerRecordArgs(topic, payloadType);
                }
            }
            return null;
        }

        private AbstractInsnNode findNew(SourceValue value, String type, int depth) {
            if (value == null || depth > 12) {
                return null;
            }
            for (AbstractInsnNode insn : value.insns) {
                switch (insn.getOpcode()) {
                    case Opcodes.NEW -> {
                        if (type.equals(((TypeInsnNode) insn).desc)) {
                            return insn;
                        }
                    }
                    case Opcodes.DUP, Opcodes.CHECKCAST, Opcodes.ASTORE -> {
                        AbstractInsnNode found = findNew(stackTop(insn), type, depth + 1);
                        if (found != null) {
                            return found;
                        }
                    }
                    case Opcodes.ALOAD -> {
                        Frame<SourceValue> frame = frame(insn);
                        if (frame != null) {
                            AbstractInsnNode found = findNew(frame.getLocal(((VarInsnNode) insn).var), type, depth + 1);
                            if (found != null) {
                                return found;
                            }
                        }
                    }
                    default -> {
                    }
                }
            }
            return null;
        }

        private boolean comesFrom(SourceValue value, AbstractInsnNode target, int depth) {
            if (value == null || depth > 6) {
                return false;
            }
            for (AbstractInsnNode insn : value.insns) {
                if (insn == target) {
                    return true;
                }
                if (insn.getOpcode() == Opcodes.DUP && comesFrom(stackTop(insn), target, depth + 1)) {
                    return true;
                }
            }
            return false;
        }

        ValueExpr trace(SourceValue value, int depth) {
            if (value == null || value.insns.isEmpty()) {
                return new ValueExpr.Unknown("no source");
            }
            if (depth > 16) {
                return new ValueExpr.Unknown("the value is too far from where it is set");
            }
            if (value.insns.size() > 1) {
                ValueExpr first = null;
                for (AbstractInsnNode insn : value.insns) {
                    ValueExpr expr = traceInsn(insn, depth + 1);
                    if (first == null) {
                        first = expr;
                    } else if (!first.equals(expr)) {
                        return new ValueExpr.Unknown("the value depends on a branch");
                    }
                }
                return first;
            }
            return traceInsn(value.insns.iterator().next(), depth + 1);
        }

        private ValueExpr traceInsn(AbstractInsnNode insn, int depth) {
            switch (insn.getOpcode()) {
                case Opcodes.LDC: {
                    Object cst = ((LdcInsnNode) insn).cst;
                    return cst instanceof String s ? new ValueExpr.Constant(s) : new ValueExpr.Unknown("not a string constant");
                }
                case Opcodes.ACONST_NULL:
                    return new ValueExpr.Unknown("null");
                case Opcodes.GETSTATIC: {
                    FieldInsnNode field = (FieldInsnNode) insn;
                    return new ValueExpr.Field(null, field.owner, field.name, field.desc);
                }
                case Opcodes.GETFIELD: {
                    FieldInsnNode field = (FieldInsnNode) insn;
                    return new ValueExpr.Field(trace(stackTop(insn), depth), field.owner, field.name, field.desc);
                }
                case Opcodes.ALOAD: {
                    int var = ((VarInsnNode) insn).var;
                    if (!isStatic && var == 0) {
                        return new ValueExpr.This(owner);
                    }
                    Frame<SourceValue> frame = frame(insn);
                    if (frame == null) {
                        return new ValueExpr.Unknown("unreachable code");
                    }
                    SourceValue local = frame.getLocal(var);
                    if (local.insns.isEmpty()) {
                        int param = parameterIndex(var);
                        if (param >= 0) {
                            return new ValueExpr.Param(param, Type.getArgumentTypes(method.desc)[param].getDescriptor());
                        }
                        return new ValueExpr.Unknown("uninitialized local variable");
                    }
                    return trace(local, depth);
                }
                case Opcodes.ASTORE:
                case Opcodes.CHECKCAST:
                case Opcodes.DUP:
                    return trace(stackTop(insn), depth);
                case Opcodes.INVOKEVIRTUAL:
                case Opcodes.INVOKEINTERFACE:
                case Opcodes.INVOKESPECIAL:
                case Opcodes.INVOKESTATIC: {
                    MethodInsnNode call = (MethodInsnNode) insn;
                    Type returnType = Type.getReturnType(call.desc);
                    if (returnType.getSort() != Type.OBJECT) {
                        return new ValueExpr.Unknown("not an object value");
                    }
                    if (isConcatenation(call)) {
                        return new ValueExpr.Unknown("string concatenation");
                    }
                    if (Type.getArgumentTypes(call.desc).length > 0) {
                        return new ValueExpr.Unknown("result of a method call with arguments (" + simple(call.owner) + "." + call.name + ")");
                    }
                    if (call.getOpcode() == Opcodes.INVOKESTATIC) {
                        return new ValueExpr.Call(null, call.owner, call.name, call.desc);
                    }
                    return new ValueExpr.Call(trace(stackTop(insn), depth), call.owner, call.name, call.desc);
                }
                case Opcodes.INVOKEDYNAMIC: {
                    InvokeDynamicInsnNode indy = (InvokeDynamicInsnNode) insn;
                    if ("java/lang/invoke/StringConcatFactory".equals(indy.bsm.getOwner())) {
                        return new ValueExpr.Unknown("string concatenation");
                    }
                    return new ValueExpr.Unknown("dynamic call");
                }
                case Opcodes.NEW:
                    return new ValueExpr.Unknown("a new object");
                default:
                    return new ValueExpr.Unknown("a computed value");
            }
        }

        private static boolean isConcatenation(MethodInsnNode call) {
            return "java/lang/StringBuilder".equals(call.owner) || "java/lang/StringBuffer".equals(call.owner)
                    || ("java/lang/String".equals(call.owner) && ("concat".equals(call.name) || "format".equals(call.name)
                    || "formatted".equals(call.name) || "join".equals(call.name)))
                    || ("kotlin/jvm/internal/Intrinsics".equals(call.owner) && "stringPlus".equals(call.name));
        }

        /** Static type of a value: from NEW, CHECKCAST, a call's return type, a field, a parameter or a local. */
        Type typeOf(SourceValue value, int depth) {
            if (value == null || value.insns.isEmpty() || depth > 16) {
                return null;
            }
            Type result = null;
            for (AbstractInsnNode insn : value.insns) {
                Type type = typeOfInsn(insn, depth + 1);
                if (type == null) {
                    return null;
                }
                if (result == null) {
                    result = type;
                } else if (!result.equals(type)) {
                    return null;
                }
            }
            return result;
        }

        private Type typeOfInsn(AbstractInsnNode insn, int depth) {
            switch (insn.getOpcode()) {
                case Opcodes.NEW:
                case Opcodes.CHECKCAST:
                    return Type.getObjectType(((TypeInsnNode) insn).desc);
                case Opcodes.LDC:
                    return ((LdcInsnNode) insn).cst instanceof String ? Type.getObjectType(STRING) : null;
                case Opcodes.INVOKEVIRTUAL:
                case Opcodes.INVOKEINTERFACE:
                case Opcodes.INVOKESPECIAL:
                case Opcodes.INVOKESTATIC:
                    return Type.getReturnType(((MethodInsnNode) insn).desc);
                case Opcodes.INVOKEDYNAMIC:
                    return Type.getReturnType(((InvokeDynamicInsnNode) insn).desc);
                case Opcodes.GETFIELD:
                case Opcodes.GETSTATIC:
                    return Type.getType(((FieldInsnNode) insn).desc);
                case Opcodes.ASTORE:
                case Opcodes.DUP:
                    return typeOf(stackTop(insn), depth);
                case Opcodes.ALOAD: {
                    int var = ((VarInsnNode) insn).var;
                    if (!isStatic && var == 0) {
                        return Type.getObjectType(owner);
                    }
                    Frame<SourceValue> frame = frame(insn);
                    Type traced = null;
                    if (frame != null) {
                        SourceValue local = frame.getLocal(var);
                        if (local.insns.isEmpty()) {
                            int param = parameterIndex(var);
                            if (param >= 0) {
                                traced = Type.getArgumentTypes(method.desc)[param];
                            }
                        } else {
                            traced = typeOf(local, depth);
                        }
                    }
                    if (traced == null || isObject(traced)) {
                        Type declared = declaredLocalType(var, insn);
                        if (declared != null) {
                            return declared;
                        }
                    }
                    return traced;
                }
                default:
                    return null;
            }
        }

        private Type declaredLocalType(int var, AbstractInsnNode insn) {
            if (method.localVariables == null) {
                return null;
            }
            int at = method.instructions.indexOf(insn);
            for (LocalVariableNode local : method.localVariables) {
                if (local.index == var && method.instructions.indexOf(local.start) <= at
                        && at < method.instructions.indexOf(local.end)) {
                    return Type.getType(local.desc);
                }
            }
            return null;
        }

        /** Maps a local variable slot to a parameter index, or -1. */
        private int parameterIndex(int var) {
            Type[] args = Type.getArgumentTypes(method.desc);
            int slot = isStatic ? 0 : 1;
            for (int i = 0; i < args.length; i++) {
                if (slot == var) {
                    return i;
                }
                slot += args[i].getSize();
            }
            return -1;
        }

        private Frame<SourceValue> frame(AbstractInsnNode insn) {
            return frames[method.instructions.indexOf(insn)];
        }

        private SourceValue stackTop(AbstractInsnNode insn) {
            Frame<SourceValue> frame = frame(insn);
            if (frame == null || frame.getStackSize() == 0) {
                return null;
            }
            return frame.getStack(frame.getStackSize() - 1);
        }
    }

    private static boolean isObject(Type type) {
        return type.getSort() == Type.OBJECT && "java/lang/Object".equals(type.getInternalName());
    }

    /** Binary class name of a type, or null for Object, primitives and unknown. */
    static String className(Type type) {
        if (type == null) {
            return null;
        }
        if (type.getSort() == Type.ARRAY) {
            return type.getClassName(); // e.g. byte[]
        }
        if (type.getSort() != Type.OBJECT || isObject(type)) {
            return null;
        }
        return type.getClassName();
    }

    private static String simple(String internalName) {
        return internalName.substring(internalName.lastIndexOf('/') + 1);
    }

    /** Groups send sites by method, in order. */
    public static Map<MethodRef, List<SendSite>> byMethod(Collection<SendSite> sites) {
        Map<MethodRef, List<SendSite>> result = new HashMap<>();
        for (SendSite site : sites) {
            result.computeIfAbsent(site.method(), k -> new ArrayList<>()).add(site);
        }
        return result;
    }
}
