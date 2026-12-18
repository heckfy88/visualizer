package com.demo.integrationmap.bytecode;

/**
 * Where a value comes from, worked out from bytecode. The runtime (which has live beans) turns it
 * into an actual value.
 */
public sealed interface ValueExpr {

    /** A string constant: {@code LDC}, which also covers compile-time constants and Kotlin const val. */
    record Constant(String value) implements ValueExpr {
    }

    /** {@code this} inside an instance method of {@code type} (internal name). */
    record This(String type) implements ValueExpr {
    }

    /** A field read. {@code target} is null for static fields. */
    record Field(ValueExpr target, String owner, String name, String descriptor) implements ValueExpr {
    }

    /** A call without arguments (a getter or record accessor). {@code target} is null for static calls. */
    record Call(ValueExpr target, String owner, String name, String descriptor) implements ValueExpr {
    }

    /** A parameter of the method the value is used in (0-based, {@code this} not counted). */
    record Param(int index, String descriptor) implements ValueExpr {
    }

    /** Can't be known from code alone; {@code reason} says why. */
    record Unknown(String reason) implements ValueExpr {
    }
}
