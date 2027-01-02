package com.kutaybuyukkorukcu.a2ui.showcase.docs;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Vite demo posts actions and streams with the runtime correlation header.
 * {@code X-Request-Id} is ignored, so a generated UUID replaces the id the page sent.
 */
class DemoClientContractTest {

    @Test
    void demoClientSendsRuntimeRequestIdHeader() throws IOException {
        Path api = repoRoot().resolve("apps/fe-a2ui-demo/src/services/api.ts");
        String source = Files.readString(api);
        assertThat(source)
                .as("fe-a2ui-demo must send X-A2UI-Request-Id, the header RequestCorrelationService reads")
                .contains("X-A2UI-Request-Id");
        assertThat(source)
                .as("X-Request-Id is not the runtime correlation header")
                .doesNotContain("'X-Request-Id'");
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
