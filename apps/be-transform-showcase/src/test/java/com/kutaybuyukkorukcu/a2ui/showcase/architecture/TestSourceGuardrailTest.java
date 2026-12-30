package com.kutaybuyukkorukcu.a2ui.showcase.architecture;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Build-enforced test-source rules from past flakes: a JVM-wide thread scan
 * sees other cached Spring contexts, and MockMvc returns before an SSE
 * {@code Flux} finishes unless the test waits with {@code asyncDispatch}.
 */
class TestSourceGuardrailTest {

    private static final Pattern TEST_METHOD = Pattern.compile(
            "(?m)^\\s*(?:@\\w+(?:\\([^)]*\\))?\\s*)*@Test\\b");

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
            if (!source.contains("MockMvc")) {
                continue;
            }
            for (String method : testMethods(source)) {
                if (readsMockMvcSseBody(method) && !method.contains("asyncDispatch")) {
                    offenders.add(repoRoot().relativize(file) + " :: " + methodName(method));
                }
            }
        }
        assertThat(offenders)
                .as("each SSE MockMvc test must call asyncDispatch so the body includes every event")
                .isEmpty();
    }

    private static boolean readsMockMvcSseBody(String method) {
        boolean performs = method.contains(".perform(");
        boolean sse = method.contains("TEXT_EVENT_STREAM") || method.contains("/a2ui/surface/stream");
        boolean readsBody = method.contains("getContentAsString")
                || method.contains("content()")
                || method.contains("andExpect(content");
        return performs && sse && readsBody;
    }

    private static List<String> testMethods(String source) {
        List<String> methods = new ArrayList<>();
        Matcher matcher = TEST_METHOD.matcher(source);
        List<Integer> starts = new ArrayList<>();
        while (matcher.find()) {
            starts.add(matcher.start());
        }
        for (int i = 0; i < starts.size(); i++) {
            int end = i + 1 < starts.size() ? starts.get(i + 1) : source.length();
            methods.add(source.substring(starts.get(i), end));
        }
        return methods;
    }

    private static String methodName(String method) {
        Matcher matcher = Pattern.compile("void\\s+(\\w+)\\s*\\(").matcher(method);
        return matcher.find() ? matcher.group(1) : "unknown";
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
