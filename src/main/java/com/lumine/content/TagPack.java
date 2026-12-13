package com.lumine.content;

import com.lumine.api.tag.TagRegistry;
import com.lumine.bindings.ItemBindings;
import com.lumine.bindings.TagBindings;
import com.lumine.compat.CompatibilityLoader;
import com.lumine.forge.Lumine;
import com.lumine.runtime.ScriptFiles;
import com.lumine.runtime.VM;
import java.io.IOException;
import java.nio.file.*;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.resource.PathPackResources;

public final class TagPack {

    private static final String PACK_ID = "lumine_generated_tags";
    private static final String DIRECTORY_PREFIX = "tags-";

    private static final Set<Path> generatedPacks = new HashSet<>();

    private static boolean initialized = false;

    private TagPack() {}

    private static Path getRoot() {
        return FMLPaths.GAMEDIR.get()
            .resolve("lumine")
            .toAbsolutePath()
            .normalize();
    }

    private static Path getGeneratedRoot() {
        return getRoot().resolve(".generated");
    }

    private static synchronized void initialize() throws IOException {
        if (initialized) {
            return;
        }

        cleanup();

        Runtime.getRuntime().addShutdownHook(
            new Thread(TagPack::cleanupSession, "Lumine-TagCleanup")
        );

        initialized = true;
    }

    public static void register(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.SERVER_DATA) {
            return;
        }

        event.addRepositorySource(consumer -> {
            Path output = null;

            try {
                initialize();

                output = generate(getRoot());

                final Path packDirectory = output;

                Pack pack = Pack.readMetaAndCreate(
                    PACK_ID,
                    Component.literal("Lumine Generated Tags"),
                    true,
                    id -> new PathPackResources(id, true, packDirectory),
                    PackType.SERVER_DATA,
                    Pack.Position.TOP,
                    PackSource.BUILT_IN
                );

                if (pack == null) {
                    throw new IllegalStateException(
                        "Could not create generated tag pack"
                    );
                }

                consumer.accept(pack);

                synchronized (TagPack.class) {
                    generatedPacks.add(output);
                }
            } catch (Exception | LinkageError e) {
                if (output != null) {
                    deleteSafely(output);
                }

                Lumine.LOGGER.error(
                    "[Tags] Failed to generate tag datapack",
                    e
                );

                throw new IllegalStateException(
                    "Lumine tag script loading failed",
                    e
                );
            }
        });
    }

    public static synchronized void cleanup() throws IOException {
        Path root = getGeneratedRoot();

        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }

        int removed = 0;

        try (var stream = Files.list(root)) {
            for (Path path : stream.toList()) {
                if (!isGeneratedPack(path)) {
                    continue;
                }

                if (generatedPacks.contains(path)) {
                    continue;
                }

                if (deleteSafely(path)) {
                    removed++;
                }
            }
        }

        if (removed > 0) {
            Lumine.LOGGER.info(
                "[Tags] Removed {} obsolete generated packs",
                removed
            );
        }
    }

    private static synchronized void cleanupSession() {
        int removed = 0;

        for (Path path : generatedPacks) {
            if (deleteSafely(path)) {
                removed++;
            }
        }

        generatedPacks.clear();

        if (removed > 0) {
            Lumine.LOGGER.info("[Tags] Cleaned up {} generated packs", removed);
        }
    }

    private static boolean isGeneratedPack(Path path) {
        Path normalized = path.toAbsolutePath().normalize();

        return (
            getGeneratedRoot().equals(normalized.getParent()) &&
            normalized.getFileName().toString().startsWith(DIRECTORY_PREFIX) &&
            Files.isDirectory(normalized, LinkOption.NOFOLLOW_LINKS) &&
            !Files.isSymbolicLink(normalized)
        );
    }

    private static boolean deleteSafely(Path path) {
        if (!isGeneratedPack(path)) {
            return false;
        }

        try {
            deleteDirectory(path);
            return true;
        } catch (IOException e) {
            Lumine.LOGGER.warn(
                "[Tags] Failed to clean generated pack {}",
                path,
                e
            );

            return false;
        }
    }

    private static void deleteDirectory(Path directory) throws IOException {
        try (var stream = Files.walk(directory)) {
            List<Path> paths = stream
                .sorted(Comparator.reverseOrder())
                .toList();

            for (Path path : paths) {
                Files.deleteIfExists(path);
            }
        }
    }

    private static Path generate(Path root) throws Exception {
        Path scriptsDirectory = root.resolve("tag_scripts");

        Files.createDirectories(scriptsDirectory);

        Path realRoot = root.toRealPath();
        Path realDirectory = scriptsDirectory.toRealPath();

        if (!realDirectory.startsWith(realRoot)) {
            throw new IllegalStateException(
                "Tag script directory escapes Lumine root"
            );
        }

        ScriptFiles files = new ScriptFiles(root);

        TagRegistry registry = new TagRegistry();

        List<Path> scripts;

        try (var stream = Files.walk(realDirectory)) {
            scripts = stream
                .filter(path ->
                    Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                )
                .filter(path -> path.toString().endsWith(".luau"))
                .sorted()
                .limit(257)
                .toList();
        }

        if (scripts.size() > 256) {
            throw new IllegalStateException("Too many tag scripts");
        }

        for (Path script : scripts) {
            String name = realRoot.relativize(script).toString();

            VM.Host host = (op, args) -> {
                if (op.equals("mods.loaded")) {
                    return CompatibilityLoader.isAvailable(args[0])
                        ? "true"
                        : "false";
                }

                if (op.equals("item.exists")) {
                    return ItemBindings.call(op, args);
                }

                if (op.startsWith("tag.")) {
                    return TagBindings.mutate(registry, op, args);
                }

                if (op.equals("log")) {
                    Lumine.LOGGER.info(
                        "[Tags/{}] {}",
                        name,
                        String.join(" ", args)
                    );

                    return "";
                }

                throw new IllegalArgumentException(
                    "Unsupported tag script operation: " + op
                );
            };

            try (VM vm = new VM(host, "tags")) {
                vm.run("@" + name, files.read(script));
            }
        }

        Path generated = getGeneratedRoot();

        Files.createDirectories(generated);

        if (
            Files.isSymbolicLink(generated) ||
            !generated.toRealPath().startsWith(realRoot)
        ) {
            throw new IllegalStateException(
                "Generated tag directory escapes Lumine root"
            );
        }

        Path output = Files.createTempDirectory(generated, DIRECTORY_PREFIX);

        boolean success = false;

        try {
            Files.writeString(
                output.resolve("pack.mcmeta"),
                """
                {
                    "pack": {
                        "pack_format": 15,
                        "description": "Lumine Generated Tags"
                    }
                }
                """,
                StandardOpenOption.CREATE_NEW
            );

            registry.write(output);

            Lumine.LOGGER.info(
                "[Tags] Generated {} tags from {} scripts",
                registry.size(),
                scripts.size()
            );

            success = true;

            return output;
        } finally {
            if (!success) {
                deleteSafely(output);
            }
        }
    }
}
