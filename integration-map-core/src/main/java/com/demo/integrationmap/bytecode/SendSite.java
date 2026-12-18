package com.demo.integrationmap.bytecode;

/**
 * A call to {@code KafkaOperations#send}/{@code sendDefault} in app code.
 *
 * @param method         method that contains the call
 * @param ordinal        index of this send among the sends of the method, in bytecode order
 * @param line           source line, or -1
 * @param sendName       {@code send} or {@code sendDefault}
 * @param sendDescriptor descriptor of the send overload
 * @param topic          where the topic argument comes from
 * @param template       where the template the send is called on comes from
 * @param payloadType    static type of the value argument as a binary class name, or null when unknown
 *                       or {@code java.lang.Object}
 */
public record SendSite(
        MethodRef method,
        int ordinal,
        int line,
        String sendName,
        String sendDescriptor,
        ValueExpr topic,
        ValueExpr template,
        String payloadType) {

    public Key key() {
        return new Key(method, ordinal);
    }

    /** Identifies a send site. */
    public record Key(MethodRef method, int ordinal) {
    }
}
