package com.demo.integrationmap.bytecode;

import org.objectweb.asm.Type;

import java.lang.reflect.Method;

/**
 * A method in bytecode terms.
 *
 * @param owner      internal name of the declaring class, e.g. {@code com/demo/Foo}
 * @param name       method name
 * @param descriptor JVM method descriptor
 */
public record MethodRef(String owner, String name, String descriptor) {

    public static MethodRef of(Method method) {
        return new MethodRef(Type.getInternalName(method.getDeclaringClass()), method.getName(),
                Type.getMethodDescriptor(method));
    }

    /** Same name and descriptor, different owner (e.g. the client interface instead of a super interface). */
    public MethodRef withOwner(Class<?> type) {
        return new MethodRef(Type.getInternalName(type), name, descriptor);
    }

    public String ownerClassName() {
        return owner.replace('/', '.');
    }

    @Override
    public String toString() {
        return ownerClassName() + "#" + name + descriptor;
    }
}
