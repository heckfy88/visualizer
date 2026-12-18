package com.demo.integrationmap.starter;

import com.demo.integrationmap.bytecode.MethodRef;
import com.demo.integrationmap.bytecode.SendSite;
import com.demo.integrationmap.model.Operation;
import com.demo.integrationmap.model.OperationKind;
import com.demo.integrationmap.model.WarningCode;

import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

/**
 * An operation while it is being collected. Ids are assigned at the end, once all short class names
 * are known; types become schema references once all types are known.
 */
public final class OperationDraft {

    public final OperationKind kind;
    public final Operation.Builder op;

    /** Class the id is named after (controller, client, listener, sender, job). Null for REST_IN. */
    public Class<?> ownerClass;
    /** Method name used in the id. */
    public String methodName;
    /** Parameter types, to tell overloads apart. */
    public List<String> parameterTypeNames = List.of();
    /** True when the owner class has more than one method with this name. */
    public boolean overloaded;
    /** Text after {@code Class#method} in the id (":topic" for KAFKA_OUT) or the whole tail for REST_IN. */
    public String idTail = "";

    /** The handler method, for entries. */
    public Method method;
    /** Where to start the call-graph walk (entries). */
    public MethodRef entryMethod;
    /** Bytecode keys a call to this operation can appear under (REST_OUT). */
    public final List<MethodRef> callKeys = new ArrayList<>();
    /** Send sites that make up this operation (KAFKA_OUT). */
    public final List<SendSite> sendSites = new ArrayList<>();

    public Type requestType;
    public Type responseType;
    public Type payloadType;
    /** Payload type is known to carry no structure (String, byte[]) or couldn't be found. */
    public boolean payloadUnknown;

    /** Warnings about this operation, emitted once its id is known. */
    public final List<PendingWarning> warnings = new ArrayList<>();

    /** A warning waiting for the operation id. */
    public record PendingWarning(WarningCode code, String location, String message) {
    }

    public void warn(WarningCode code, String location, String message) {
        warnings.add(new PendingWarning(code, location, message));
    }

    public OperationDraft(OperationKind kind) {
        this.kind = kind;
        this.op = Operation.builder(kind);
    }

    public String id() {
        return op.id;
    }
}
