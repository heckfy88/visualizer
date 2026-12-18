package com.demo.integrationmap.bytecode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Walks the static call graph of app code from an entry method and records which outgoing operations
 * it reaches, in bytecode order. Over-approximates: a virtual call goes to every app override.
 */
public final class TriggerWalker {

    public static final int DEFAULT_MAX_DEPTH = 20;

    /**
     * @param triggers outgoing operation ids, in order, without duplicates
     * @param complete false when the depth limit was hit or the walk could not start
     * @param problem  why it is incomplete, or null
     */
    public record Result(List<String> triggers, boolean complete, String problem) {
    }

    private final BytecodeIndex index;
    private final Map<MethodRef, List<String>> callTargets;
    private final Map<SendSite.Key, String> sendOperations;
    private final int maxDepth;

    /**
     * @param callTargets    operation ids to record when a call to the method is reached (Feign methods)
     * @param sendOperations operation id per send site
     */
    public TriggerWalker(BytecodeIndex index, Map<MethodRef, List<String>> callTargets,
                         Map<SendSite.Key, String> sendOperations, int maxDepth) {
        this.index = index;
        this.callTargets = callTargets;
        this.sendOperations = sendOperations;
        this.maxDepth = maxDepth;
    }

    public Result walk(MethodRef entry) {
        if (index.method(entry) == null) {
            return new Result(List.of(), false, "the bytecode of " + entry + " was not found");
        }
        Walk walk = new Walk();
        walk.visit(entry, 0);
        return new Result(new ArrayList<>(walk.triggers), !walk.depthHit,
                walk.depthHit ? "the call graph is deeper than " + maxDepth + " calls" : null);
    }

    private final class Walk {
        private final Set<String> triggers = new LinkedHashSet<>();
        private final Map<MethodRef, Integer> bestDepth = new HashMap<>();
        private boolean depthHit;

        void visit(MethodRef method, int depth) {
            Integer seen = bestDepth.get(method);
            if (seen != null && seen <= depth) {
                return;
            }
            bestDepth.put(method, depth);
            BytecodeIndex.MethodModel model = index.method(method);
            if (model == null || !model.hasCode()) {
                return;
            }
            for (BytecodeIndex.Step step : model.steps()) {
                if (step instanceof BytecodeIndex.Invoke call) {
                    if (call.sendOrdinal() >= 0) {
                        String id = sendOperations.get(new SendSite.Key(method, call.sendOrdinal()));
                        if (id != null) {
                            triggers.add(id);
                        }
                        continue;
                    }
                    List<String> targets = callTargets.get(call.ref());
                    if (targets != null) {
                        triggers.addAll(targets);
                        continue;
                    }
                    for (MethodRef target : index.resolve(call)) {
                        follow(target, depth + 1);
                    }
                } else if (step instanceof BytecodeIndex.Instantiate created) {
                    BytecodeIndex.ClassModel type = index.appClass(created.type());
                    if (type != null && type.isNested()) {
                        for (BytecodeIndex.MethodModel nested : type.methods()) {
                            follow(nested.ref(), depth + 1);
                        }
                    }
                }
            }
        }

        private void follow(MethodRef target, int depth) {
            if (depth > maxDepth) {
                depthHit = true;
                return;
            }
            visit(target, depth);
        }
    }
}
