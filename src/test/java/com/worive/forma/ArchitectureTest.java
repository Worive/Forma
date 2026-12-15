package com.worive.forma;

import static org.junit.Assert.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.Test;

/** Enforces the package dependencies documented in docs/ARCHITECTURE.md. */
public class ArchitectureTest {

    private static final Path SOURCES = Paths.get("src/main/java/com/worive/forma");
    private static final Pattern FORMA_IMPORT = Pattern
        .compile("^import (?:static )?com\\.worive\\.forma\\.((?:[a-z]+\\.)*)[A-Z]", Pattern.MULTILINE);
    private static final Pattern GAME_IMPORT = Pattern
        .compile("^import (net\\.minecraft|net\\.minecraftforge|cpw\\.mods|org\\.lwjgl)\\.", Pattern.MULTILINE);
    /** Packages that must not touch Minecraft, Forge, or LWJGL, so their tests run without a game. */
    private static final Set<String> GAME_FREE = new HashSet<>(
        Arrays.asList(
            "common.core",
            "common.api",
            "client.editor",
            "client.ui.core",
            "client.ui.widget",
            "client.ui.workspace"));
    private static final Map<String, Set<String>> ALLOWED = new HashMap<>();

    static {
        // Common: shared by both sides. Never imports client or server code.
        allow("common.core");
        allow("common.api", "common.core");
        allow("common.world", "common.core");
        // Server: logical-server world edits. Never imports client code.
        allow("server", "common.api", "common.core", "common.world", "network");
        allow("network");
        // Client: pure editor logic and UI first, then the Minecraft adapters.
        allow("client.editor", "common.api", "common.core");
        allow("client.ui.core");
        allow("client.ui.widget", "client.ui.core");
        allow(
            "client.ui.workspace",
            "client.editor",
            "client.ui.widget",
            "client.ui.core",
            "common.api",
            "common.core");
        allow("client.render", "client.editor", "client.ui.core");
        allow(
            "client.viewport",
            "client.render",
            "client.editor",
            "client.ui.core",
            "common.api",
            "common.core",
            "common.world");
        // The integrated backend is the only client code that runs server edits.
        allow("client.integrated", "common.api", "server");
        allow(
            "client",
            "client.editor",
            "client.ui.core",
            "client.ui.widget",
            "client.ui.workspace",
            "client.render",
            "client.viewport",
            "client.integrated",
            "network",
            "common.api",
            "common.core");
        // Mixins delegate to their side immediately. Server mixins also load on the client's integrated server.
        allow("mixin.client", "client");
        allow("mixin.server", "server");
    }

    private static void allow(String pkg, String... dependencies) {
        Set<String> allowed = new HashSet<>(Arrays.asList(dependencies));
        allowed.add(pkg);
        // The mod entry points and generated build constants live in the root package.
        allowed.add("");
        ALLOWED.put(pkg, allowed);
    }

    @Test
    public void packagesOnlyDependOnTheLayersBelowThem() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path file : sources()) {
            String pkg = packageOf(file);
            if (pkg.isEmpty()) continue;
            Set<String> allowed = ALLOWED.get(pkg);
            if (allowed == null) {
                violations.add(file + ": package " + pkg + " is missing from ArchitectureTest and ARCHITECTURE.md");
                continue;
            }
            String source = new String(Files.readAllBytes(file), "UTF-8");
            Matcher forma = FORMA_IMPORT.matcher(source);
            while (forma.find()) {
                String dependency = forma.group(1)
                    .isEmpty() ? ""
                        : forma.group(1)
                            .substring(
                                0,
                                forma.group(1)
                                    .length() - 1);
                if (!allowed.contains(dependency)) violations.add(file + " imports " + dependency);
            }
            Matcher game = GAME_IMPORT.matcher(source);
            if (GAME_FREE.contains(pkg) && game.find()) violations.add(file + " imports " + game.group(1));
        }
        assertEquals("", String.join("\n", violations));
    }

    private static List<Path> sources() throws IOException {
        try (Stream<Path> files = Files.walk(SOURCES)) {
            return files.filter(
                file -> file.toString()
                    .endsWith(".java"))
                .collect(Collectors.toList());
        }
    }

    private static String packageOf(Path file) {
        Path dir = SOURCES.relativize(file)
            .getParent();
        return dir == null ? ""
            : dir.toString()
                .replace(
                    file.getFileSystem()
                        .getSeparator(),
                    ".");
    }
}
