package com.lumine.api;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class BindingRegistry {

    @FunctionalInterface
    public interface Handler {
        String invoke(String[] arguments) throws Exception;
    }

    private record Binding(
        int argumentCount,
        Handler handler
    ) {}

    private final Map<String, Binding> bindings =
        new LinkedHashMap<>();

    private boolean frozen;

    public void register(
        String operation,
        int argumentCount,
        Handler handler
    ) {
        if (frozen) {
            throw new IllegalStateException(
                "Binding registry is frozen"
            );
        }

        Objects.requireNonNull(operation);
        Objects.requireNonNull(handler);

        if (argumentCount < 0 || argumentCount > 16) {
            throw new IllegalArgumentException(
                "Invalid argument count"
            );
        }

        Binding binding = new Binding(
            argumentCount,
            handler
        );

        if (bindings.putIfAbsent(operation, binding) != null) {
            throw new IllegalArgumentException(
                "Binding already registered: " + operation
            );
        }
    }

    public boolean contains(String operation) {
        return bindings.containsKey(operation);
    }

    public String invoke(
        String operation,
        String[] arguments
    ) throws Exception {

        Binding binding = bindings.get(operation);

        if (binding == null) {
            throw new IllegalArgumentException(
                "Unknown binding: " + operation
            );
        }

        if (arguments.length != binding.argumentCount()) {
            throw new IllegalArgumentException(
                operation + " expected "
                    + binding.argumentCount()
                    + " arguments, got "
                    + arguments.length
            );
        }

        String result = binding.handler().invoke(arguments);

        return result == null ? "" : result;
    }

    public Set<String> getOperations() {
        return Set.copyOf(bindings.keySet());
    }

    public void freeze() {
        frozen = true;
    }
}
