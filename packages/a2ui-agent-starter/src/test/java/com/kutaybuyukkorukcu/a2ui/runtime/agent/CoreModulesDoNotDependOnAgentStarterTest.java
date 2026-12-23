package com.kutaybuyukkorukcu.a2ui.runtime.agent;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class CoreModulesDoNotDependOnAgentStarterTest {

    @Test
    void coreRuntimePomsDoNotDependOnAgentStarter() throws Exception {
        Path packages = repoRoot().resolve("packages");
        for (String module : new String[] {
            "a2ui-runtime-core",
            "a2ui-runtime-spring-starter",
            "a2ui-runtime-spring-web-starter"
        }) {
            String pom = Files.readString(packages.resolve(module).resolve("pom.xml"));
            assertThat(pom)
                    .as(module + " pom")
                    .doesNotContain("a2ui-agent-starter");
        }
    }

    private static Path repoRoot() {
        Path current = Path.of("").toAbsolutePath();
        while (current != null) {
            if (Files.isRegularFile(current.resolve("BACKLOG.md"))
                    && Files.isDirectory(current.resolve("packages"))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Could not find repository root from " + Path.of("").toAbsolutePath());
    }
}
