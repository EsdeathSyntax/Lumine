package com.lumine.runtime;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

final class Lib {

    static void load() {
        String override = System.getProperty("lumine.native");
        if (override != null) {
            System.load(Path.of(override).toAbsolutePath().toString());
            return;
        }
        String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch").toLowerCase(Locale.ROOT);
        os = os.contains("win")
            ? "windows"
            : os.contains("mac")
              ? "macos"
              : os.contains("linux")
                ? "linux"
                : "unsupported";
        arch = switch (arch) {
            case "amd64", "x86_64" -> "x86_64";
            case "aarch64", "arm64" -> "aarch64";
            default -> arch;
        };
        String name = System.mapLibraryName("lumine_jni");
        String resource = "/natives/" + os + "-" + arch + "/" + name;
        try (InputStream stream = Lib.class.getResourceAsStream(resource)) {
            if (stream == null) throw new IllegalStateException(
                "Native binary missing: " + resource + "."
            );
            Path dir = Files.createTempDirectory("lumine-native-");
            dir.toFile().deleteOnExit();
            Path target = dir.resolve(name);
            Files.copy(stream, target, StandardCopyOption.REPLACE_EXISTING);
            target.toFile().deleteOnExit();
            System.load(target.toAbsolutePath().toString());
        } catch (IOException e) {
            throw new IllegalStateException("Cannot extract Luau runtime", e);
        }
    }
}
