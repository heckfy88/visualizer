package com.demo.integrationmap.bytecode;

import org.objectweb.asm.ClassReader;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Supertypes of any class, read lazily from class file headers without loading classes.
 */
public final class TypeHierarchy {

    /** Header of a class file. */
    public record Header(String name, String superName, List<String> interfaces, int access) {
    }

    private static final Header MISSING = new Header(null, null, List.of(), 0);

    private final ClassBytesSource source;
    private final Map<String, Header> headers = new ConcurrentHashMap<>();
    private final Map<String, Boolean> subtypeCache = new ConcurrentHashMap<>();

    public TypeHierarchy(ClassBytesSource source) {
        this.source = source;
    }

    /** @return the header, or null when the class can't be read */
    public Header header(String internalName) {
        Header header = headers.computeIfAbsent(internalName, this::readHeader);
        return header == MISSING ? null : header;
    }

    void register(Header header) {
        headers.put(header.name(), header);
    }

    private Header readHeader(String internalName) {
        try {
            byte[] bytes = source.read(internalName);
            if (bytes == null) {
                return MISSING;
            }
            ClassReader reader = new ClassReader(bytes);
            return new Header(reader.getClassName(), reader.getSuperName(),
                    Arrays.asList(reader.getInterfaces()), reader.getAccess());
        } catch (RuntimeException e) {
            return MISSING;
        }
    }

    /** True when {@code type} is {@code target} or extends or implements it, directly or not. */
    public boolean isSubtypeOf(String type, String target) {
        if (type == null || target == null) {
            return false;
        }
        if (type.equals(target)) {
            return true;
        }
        if (type.startsWith("java/") && !target.startsWith("java/")) {
            return false; // JDK types never extend library or app types
        }
        String key = type + '>' + target;
        Boolean cached = subtypeCache.get(key);
        if (cached != null) {
            return cached;
        }
        boolean result = false;
        Deque<String> queue = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        queue.add(type);
        while (!queue.isEmpty() && !result) {
            String current = queue.poll();
            if (!seen.add(current)) {
                continue;
            }
            Header header = header(current);
            if (header == null) {
                continue;
            }
            List<String> supers = new ArrayList<>(header.interfaces());
            if (header.superName() != null) {
                supers.add(header.superName());
            }
            for (String s : supers) {
                if (s.equals(target)) {
                    result = true;
                    break;
                }
                if (!(s.startsWith("java/") && !target.startsWith("java/"))) {
                    queue.add(s);
                }
            }
        }
        subtypeCache.put(key, result);
        return result;
    }
}
