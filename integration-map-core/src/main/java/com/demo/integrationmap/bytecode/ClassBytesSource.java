package com.demo.integrationmap.bytecode;

import java.io.IOException;
import java.io.InputStream;

/**
 * Where class bytes come from: a class loader at runtime (works inside Spring Boot fat jars), or a
 * classes directory at build time.
 */
@FunctionalInterface
public interface ClassBytesSource {

    /**
     * @param internalName e.g. {@code com/demo/Foo}
     * @return the class file bytes, or null when there is no such class
     */
    byte[] read(String internalName);

    static ClassBytesSource of(ClassLoader loader) {
        return internalName -> {
            try (InputStream in = loader.getResourceAsStream(internalName + ".class")) {
                return in == null ? null : in.readAllBytes();
            } catch (IOException e) {
                return null;
            }
        };
    }
}
