package com.demo.integrationmap.starter;

import com.demo.integrationmap.model.OperationKind;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Operation ids: short class names (with the package only on a clash), parameter types for overloaded
 * methods, and {@code ~2}, {@code ~3} if ids still clash.
 */
final class IdAssigner {

    private IdAssigner() {
    }

    static void assign(List<OperationDraft> drafts) {
        Map<String, Set<Class<?>>> bySimpleName = new HashMap<>();
        for (OperationDraft draft : drafts) {
            if (draft.kind != OperationKind.REST_IN && draft.ownerClass != null) {
                bySimpleName.computeIfAbsent(shortName(draft.ownerClass), k -> new HashSet<>()).add(draft.ownerClass);
            }
        }
        Map<String, Integer> used = new HashMap<>();
        for (OperationDraft draft : drafts) {
            String base;
            if (draft.kind == OperationKind.REST_IN) {
                base = "REST_IN:" + draft.idTail;
            } else {
                String owner = shortName(draft.ownerClass);
                if (bySimpleName.getOrDefault(owner, Set.of()).size() > 1) {
                    owner = draft.ownerClass.getName();
                }
                String method = draft.methodName;
                if (isOverloaded(draft.ownerClass, draft.methodName)) {
                    method = method + "(" + String.join(",", draft.parameterTypeNames) + ")";
                }
                base = draft.kind.name() + ":" + owner + "#" + method + draft.idTail;
            }
            int count = used.merge(base, 1, Integer::sum);
            draft.op.id = count == 1 ? base : base + "~" + count;
        }
    }

    /** Class name without the package; nested classes keep their outer class ({@code Outer$Inner}). */
    static String shortName(Class<?> type) {
        String name = type.getName();
        return name.substring(name.lastIndexOf('.') + 1);
    }

    private static boolean isOverloaded(Class<?> type, String methodName) {
        if (type == null || methodName == null) {
            return false;
        }
        try {
            int count = 0;
            Method[] methods = type.isInterface() ? type.getMethods() : type.getDeclaredMethods();
            for (Method method : methods) {
                if (method.getName().equals(methodName) && !method.isSynthetic() && !method.isBridge()) {
                    count++;
                }
            }
            return count > 1;
        } catch (Throwable e) {
            return false;
        }
    }
}
