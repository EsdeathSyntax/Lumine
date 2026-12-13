package com.lumine.compat;

import com.lumine.bindings.PlatformBindings;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;

// collection of utilities for mod integrations
// classes must be registered in the luau runtime

public final class CompatibilityLoader {

    public interface Bridge {
        String call(String operation, String[] arguments, boolean startup);

        default void drain(BiConsumer<String, Map<String, String>> sink) {}

        default void clearEvents() {}

        default void beginReload() {}

        default void prepareReload() {}

        default void commitReload() {}

        default void abortReload() {}

        default void clearRuntime() {}
    }

    private record Integration(
        String namespace,
        String modId,
        String implementation
    ) {}

    private static final Map<String, Integration> integrations =
        new LinkedHashMap<>();

    private static final Map<String, Bridge> bridges = new LinkedHashMap<>();

    private static boolean installed;

    static {
        register("gtceu", "gtceu", "com.lumine.compat.gtceu.GTCEuBindings");
    }

    private CompatibilityLoader() {}

    public static void register(
        String namespace,
        String modId,
        String implementation
    ) {
        if (installed) {
            throw new IllegalStateException(
                "Compatibility registry is already installed"
            );
        }

        Objects.requireNonNull(namespace);
        Objects.requireNonNull(modId);
        Objects.requireNonNull(implementation);

        if (!namespace.matches("[a-z][a-z0-9_]*")) {
            throw new IllegalArgumentException(
                "Invalid compatibility namespace: " + namespace
            );
        }

        Integration integration = new Integration(
            namespace,
            modId,
            implementation
        );

        if (integrations.putIfAbsent(namespace, integration) != null) {
            throw new IllegalArgumentException(
                "Duplicate compatibility namespace: " + namespace
            );
        }
    }

    public static void install(IEventBus modBus) {
        Objects.requireNonNull(modBus);

        if (installed) {
            return;
        }

        installed = true;

        for (Integration integration : integrations.values()) {
            if (!PlatformBindings.isModLoaded(integration.modId())) {
                continue;
            }

            try {
                Class<?> implementation = Class.forName(
                    integration.implementation()
                );

                Bridge bridge = implementation
                    .asSubclass(Bridge.class)
                    .getConstructor(IEventBus.class)
                    .newInstance(modBus);

                bridges.put(integration.namespace(), bridge);
            } catch (ReflectiveOperationException | LinkageError e) {
                throw new IllegalStateException(
                    "Failed to initialize compatibility for " +
                        integration.modId(),
                    e
                );
            }
        }
    }

    private static String namespace(String operation) {
        Objects.requireNonNull(operation);

        int separator = operation.indexOf('.');

        if (separator <= 0) {
            return operation;
        }

        return operation.substring(0, separator);
    }

    public static boolean handles(String operation) {
        return integrations.containsKey(namespace(operation));
    }

    public static boolean isLoaded(String namespace) {
        return bridges.containsKey(namespace);
    }

    public static boolean isRegistered(String namespace) {
        return integrations.containsKey(namespace);
    }

    public static Set<String> getRegisteredIntegrations() {
        return Set.copyOf(integrations.keySet());
    }

    public static Set<String> getLoadedIntegrations() {
        return Set.copyOf(bridges.keySet());
    }

    public static String call(
        String operation,
        String[] arguments,
        boolean startup
    ) {
        String namespace = namespace(operation);

        Bridge bridge = bridges.get(namespace);

        if (bridge == null) {
            throw new IllegalStateException(
                "Compatibility integration is unavailable: " + namespace
            );
        }

        return bridge.call(operation, arguments, startup);
    }

    public static void drain(BiConsumer<String, Map<String, String>> sink) {
        Objects.requireNonNull(sink);

        for (Bridge bridge : List.copyOf(bridges.values())) {
            bridge.drain(sink);
        }
    }

    public static void clearEvents() {
        for (Bridge bridge : bridges.values()) {
            bridge.clearEvents();
        }
    }

    public static boolean isAvailable(String modId) {
        return ModList.get().isLoaded(modId) && bridges.containsKey(modId);
    }

    public static void beginReload() {
        for (Bridge bridge : bridges.values()) {
            bridge.beginReload();
        }
    }

    public static void prepareReload() {
        for (Bridge bridge : bridges.values()) {
            bridge.prepareReload();
        }
    }

    public static void commitReload() {
        for (Bridge bridge : bridges.values()) {
            bridge.commitReload();
        }
    }

    public static void abortReload() {
        for (Bridge bridge : bridges.values()) {
            bridge.abortReload();
        }
    }

    public static void clearRuntime() {
        for (Bridge bridge : bridges.values()) {
            bridge.clearRuntime();
        }
    }
}
