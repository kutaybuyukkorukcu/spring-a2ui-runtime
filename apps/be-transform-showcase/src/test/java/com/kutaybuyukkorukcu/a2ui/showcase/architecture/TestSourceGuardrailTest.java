package com.kutaybuyukkorukcu.a2ui.showcase.architecture;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Build-enforced test-source rules from past flakes: a JVM-wide thread scan
 * sees other cached Spring contexts, and MockMvc returns before an SSE
 * {@code Flux} finishes unless the test waits with {@code asyncDispatch}.
 */
class TestSourceGuardrailTest {

    @Test
    void testsMustNotScanAllJvmThreads() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : testSources()) {
            if (file.getFileName().toString().equals("TestSourceGuardrailTest.java")) {
                continue;
            }
            String source = Files.readString(file);
            if (source.contains("Thread.getAllStackTraces")) {
                offenders.add(repoRoot().relativize(file).toString());
            }
        }
        assertThat(offenders)
                .as("assert the executor this test created; do not scan every JVM thread")
                .isEmpty();
    }

    @Test
    void sseMockMvcTestsMustAwaitAsyncDispatch() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : testSources()) {
            if (file.getFileName().toString().equals("TestSourceGuardrailTest.java")) {
                continue;
            }
            String source = Files.readString(file);
            if (usesMockMvcSse(source) && !source.contains("asyncDispatch")) {
                offenders.add(repoRoot().relativize(file).toString());
            }
        }
        assertThat(offenders)
                .as("SSE MockMvc tests must call asyncDispatch so the body includes every event")
                .isEmpty();
    }

    private static boolean usesMockMvcSse(String source) {
        return source.contains("MockMvc")
                && source.contains("TEXT_EVENT_STREAM")
                && source.contains("mockMvc.perform");
    }

    private static List<Path> testSources() throws IOException {
        Path root = repoRoot();
        List<Path> files = new ArrayList<>();
        for (String tree : List.of("packages", "apps")) {
            Path start = root.resolve(tree);
            if (!Files.isDirectory(start)) {
                continue;
            }
            try (Stream<Path> walk = Files.walk(start)) {
                walk.filter(path -> path.toString().endsWith("Test.java"))
                        .filter(path -> path.toString().contains("/src/test/java/"))
                        .forEach(files::add);
            }
        }
        return files;
    }

    private static Path repoRoot() {
        Path dir = Path.of("").toAbsolutePath();
        while (dir != null) {
            if (Files.isDirectory(dir.resolve("docs/guides"))
                    && Files.isRegularFile(dir.resolve("README.md"))
                    && Files.isRegularFile(dir.resolve("pom.xml"))) {
                return dir;
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("repo root not found from " + Path.of("").toAbsolutePath());
    }
}
