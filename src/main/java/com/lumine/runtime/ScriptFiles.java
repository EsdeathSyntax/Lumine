package com.lumine.runtime;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

// not sure how to describe this other than it registers all of the user scripts.

public final class ScriptFiles {

    private static final int MAX_BYTES = 1024 * 1024 * 16;
    private static final int MAX_SCRIPTS = 1024;
    private final Path root;

    public ScriptFiles(Path root) throws IOException {
        this.root = root.toAbsolutePath().normalize();
        for (String dir : List.of(
            "startup_scripts",
            "server_scripts",
            "modules"
        ))
            Files.createDirectories(this.root.resolve(dir));
    }

    public List<Path> entries(String phase) throws IOException {
        Path directory = root.resolve(phase + "_scripts").toRealPath();
        if (!directory.startsWith(root.toRealPath())) throw new IOException(
            "Script directory escapes pack root"
        );
        try (Stream<Path> stream = Files.walk(directory)) {
            List<Path> result = stream
                .filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
                .filter(p -> p.getFileName().toString().endsWith(".luau"))
                .sorted()
                .limit(MAX_SCRIPTS + 1L)
                .toList();
            if (result.size() > MAX_SCRIPTS) throw new IOException(
                "More than 1024 entry scripts in " + phase
            );
            return result;
        }
    }

    public String read(Path path) throws IOException {
        Path canonical = path.toRealPath();
        if (!canonical.startsWith(root.toRealPath())) throw new IOException(
            "Script escapes pack root"
        );
        try (InputStream stream = Files.newInputStream(canonical)) {
            byte[] content = stream.readNBytes(MAX_BYTES + 1);
            if (content.length > MAX_BYTES) throw new IOException(
                "Script exceeds 16MiB: " + path
            );
            return new String(content, StandardCharsets.UTF_8);
        }
    }

    public String module(String name) throws IOException {
        if (!name.matches("@modules/[A-Za-z0-9_/-]+")) throw new IOException(
            "Invalid module name"
        );
        Path directory = root.resolve("modules").toRealPath();
        if (!directory.startsWith(root.toRealPath())) throw new IOException(
            "Modules directory escapes pack root"
        );
        String relative = name.substring("@modules/".length());
        for (String segment : relative.split("/", -1))
            if (segment.isEmpty()) throw new IOException("Invalid module path");
        Path target = directory.resolve(relative + ".luau").toRealPath();
        if (!target.startsWith(directory)) throw new IOException(
            "Module escapes module root"
        );
        return read(target);
    }
}
