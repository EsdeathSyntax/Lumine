package com.lumine.content;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Comparator;

public final class TagCleanup {

    private TagCleanup() {}

    public static void clean(Path generatedRoot) throws IOException {
        if (!Files.isDirectory(generatedRoot, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }

        try (var entries = Files.list(generatedRoot)) {
            for (Path entry : entries.toList()) {
                if (!entry.getFileName().toString().startsWith("tags-")) {
                    continue;
                }

                if (Files.isSymbolicLink(entry)) {
                    continue;
                }

                delete(entry);
            }
        }
    }

    public static void delete(Path directory) throws IOException {
        if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }

        try (var paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }
}
