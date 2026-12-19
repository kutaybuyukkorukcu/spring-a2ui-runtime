package com.kutaybuyukkorukcu.a2ui.showcase.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.kutaybuyukkorukcu.a2ui.showcase.A2UiShowcaseApplication;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Local runs keep the provider key in {@code .env}. The showcase must load that
 * file into the Spring Environment so {@code spring.ai.openai.api-key} is set.
 */
class ShowcaseDotenvLoadsEnvironmentTest {

    @TempDir
    Path dotenvDir;

    @Test
    void loadsDotenvFileIntoTheSpringEnvironment() throws Exception {
        Files.writeString(
                dotenvDir.resolve(".env"),
                """
                A2UI_DOTENV_PROBE=from-fixture
                OPENAI_API_KEY=dotenv-fixture-openai-key
                """);

        SpringApplication application = new SpringApplication(A2UiShowcaseApplication.class);
        application.setWebApplicationType(WebApplicationType.NONE);

        try (ConfigurableApplicationContext context = application.run(
                "--spring.profiles.active=keyless",
                "--springdotenv.directory=" + dotenvDir.toAbsolutePath())) {
            assertThat(context.getEnvironment().getProperty("A2UI_DOTENV_PROBE"))
                    .isEqualTo("from-fixture");
            if (System.getenv("OPENAI_API_KEY") == null && System.getenv("GROQ_API_KEY") == null) {
                assertThat(context.getEnvironment().getProperty("spring.ai.openai.api-key"))
                        .isEqualTo("dotenv-fixture-openai-key");
            }
        }
    }
}
