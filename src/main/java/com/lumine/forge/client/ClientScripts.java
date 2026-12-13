package com.lumine.forge.client;

import com.lumine.compat.view.RecipeViewerBindings;
import com.lumine.compat.view.RecipeViewerRegistry;
import com.lumine.compat.view.RecipeViewerReload;
import com.lumine.forge.Lumine;
import com.lumine.runtime.ScriptFiles;
import com.lumine.runtime.VM;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.loading.FMLPaths;

public final class ClientScripts {

    private record Script(VM vm, ClientHost host, String name) {}

    public record Definition(String op, List<String> args) {
        public Definition {
            args = List.copyOf(args);
        }

        void apply() {
            Lumine.LOGGER.info("[RecipeViewer] Applying {} {}", op, args);

            RecipeViewerBindings.call(op, args.toArray(String[]::new), true);
        }
    }

    private static final ClientScripts INSTANCE = new ClientScripts();

    private List<Script> scripts = List.of();
    private List<Definition> viewerDefinitions = List.of();

    private boolean loaded;
    private boolean dispatching;
    private boolean loading;

    private long sequence;

    private ClientScripts() {}

    public static ClientScripts get() {
        return INSTANCE;
    }

    public boolean isLoaded() {
        return loaded;
    }

    public boolean isLoading() {
        return loading;
    }

    public void ensureLoaded() {
        if (!loaded) {
            reload();
        }
    }

    public int reload() {
        Minecraft minecraft = Minecraft.getInstance();

        if (!minecraft.isSameThread()) {
            throw new IllegalStateException(
                "Client scripts must run on client thread"
            );
        }

        if (dispatching || loading) {
            throw new IllegalStateException("Client runtime busy");
        }

        loading = true;

        long started = System.nanoTime();

        List<Script> next = new ArrayList<>();
        List<Definition> definitions = new ArrayList<>();

        Lumine.LOGGER.info(
            "[ClientScripts] {} client scripts",
            loaded ? "Reloading" : "Loading"
        );

        try {
            Path root = FMLPaths.GAMEDIR.get()
                .resolve("lumine")
                .toAbsolutePath()
                .normalize();

            Files.createDirectories(root.resolve("client_scripts"));

            ScriptFiles files = new ScriptFiles(root);

            Path directory = root.resolve("client_scripts").toRealPath();

            if (!directory.startsWith(root.toRealPath())) {
                throw new java.io.IOException("Client directory escapes root");
            }

            List<Path> paths;

            try (var stream = Files.walk(directory)) {
                paths = stream
                    .filter(path ->
                        Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                    )
                    .filter(path -> path.toString().endsWith(".luau"))
                    .sorted()
                    .limit(257)
                    .toList();
            }

            if (paths.size() > 256) {
                throw new java.io.IOException("Too many client scripts");
            }

            for (Path path : paths) {
                String name = root.relativize(path.toAbsolutePath()).toString();

                ClientHost host = new ClientHost(files, name, definitions);

                VM vm = new VM(host, "client");

                next.add(new Script(vm, host, name));

                try {
                    vm.run("@" + name, files.read(path));

                    host.finishLoading();
                } catch (Exception | LinkageError e) {
                    throw new IllegalStateException(
                        "Failed to load script '" +
                            name +
                            "': " +
                            e.getMessage(),
                        e
                    );
                }
            }

            boolean viewerChanged = !viewerDefinitions.equals(definitions);

            if (!loaded || viewerChanged) {
                applyViewerDefinitions(definitions);

                Lumine.LOGGER.info(
                    "[RecipeViewer] Applied {} definitions",
                    definitions.size()
                );
            }

            List<Script> previous = scripts;

            scripts = List.copyOf(next);
            viewerDefinitions = List.copyOf(definitions);

            loaded = true;

            close(previous);

            Lumine.LOGGER.info(
                "[ClientScripts] Loaded {} scripts in {}ms",
                scripts.size(),
                (System.nanoTime() - started) / 1_000_000
            );
        } catch (Exception | LinkageError e) {
            close(next);

            Lumine.LOGGER.error("[ClientScripts] Reload failed", e);

            throw new IllegalStateException("Client script reload failed", e);
        } finally {
            loading = false;
        }

        RecipeViewerReload.reload();

        return scripts.size();
    }

    private void applyViewerDefinitions(List<Definition> definitions) {
        List<Definition> previous = viewerDefinitions;

        synchronized (RecipeViewerRegistry.class) {
            try {
                RecipeViewerRegistry.clear();

                for (Definition definition : definitions) {
                    definition.apply();
                }
            } catch (RuntimeException | LinkageError e) {
                Lumine.LOGGER.error(
                    "[RecipeViewer] Failed to apply definitions, restoring previous rules",
                    e
                );

                try {
                    RecipeViewerRegistry.clear();

                    for (Definition definition : previous) {
                        definition.apply();
                    }
                } catch (RuntimeException | LinkageError rollback) {
                    e.addSuppressed(rollback);
                }

                throw new IllegalStateException(
                    "Failed to apply recipe viewer definitions",
                    e
                );
            }
        }
    }

    public void emit(
        String event,
        Map<String, String> fields,
        Consumer<ClientHost> context
    ) {
        if (!loaded || dispatching || loading) {
            return;
        }

        dispatching = true;

        try {
            for (Script script : scripts) {
                if (script.host.disabled) {
                    continue;
                }

                var data = new HashMap<>(fields);

                String token = Long.toString(++sequence);

                data.put("token", token);

                script.host.begin(event, token);

                try {
                    context.accept(script.host);

                    script.vm.emit(event, data);
                } catch (RuntimeException e) {
                    script.host.disabled = true;

                    Lumine.LOGGER.error(
                        "Client script disabled: " + script.name,
                        e
                    );
                } finally {
                    script.host.end();
                }
            }
        } finally {
            dispatching = false;
        }
    }

    private static void close(List<Script> scripts) {
        for (Script script : scripts) {
            try {
                script.vm.close();
            } catch (RuntimeException e) {
                Lumine.LOGGER.error(
                    "Failed to close client script: " + script.name,
                    e
                );
            }
        }
    }

    public void shutdown() {
        close(scripts);

        scripts = List.of();
        viewerDefinitions = List.of();

        RecipeViewerRegistry.clear();

        loaded = false;
        dispatching = false;
        loading = false;
        sequence = 0;
    }
}
