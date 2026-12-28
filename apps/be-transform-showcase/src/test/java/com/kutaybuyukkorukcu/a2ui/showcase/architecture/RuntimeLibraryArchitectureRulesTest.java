package com.kutaybuyukkorukcu.a2ui.showcase.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Dependency guardrails for published runtime modules (ADR 005, verification plan step 7).
 * Runs from the showcase test module because it already depends on every library artifact.
 */
class RuntimeLibraryArchitectureRulesTest {

    private static final String RUNTIME_ROOT = "com.kutaybuyukkorukcu.a2ui.runtime";

    private static final JavaClasses RUNTIME_CLASSES = new ClassFileImporter()
            .withImportOption(new ImportOption.DoNotIncludeTests())
            .importPackages(RUNTIME_ROOT);

    private static final ArchRule CORE_SHOULD_NOT_DEPEND_ON_SPRING = noClasses()
            .that().resideInAPackage(RUNTIME_ROOT + "..")
            .and().resideOutsideOfPackage(RUNTIME_ROOT + ".starter..")
            .and().resideOutsideOfPackage(RUNTIME_ROOT + ".webstarter..")
            .and().resideOutsideOfPackage(RUNTIME_ROOT + ".agent..")
            .should().dependOnClassesThat().resideInAPackage("org.springframework..")
            .because("a2ui-runtime-core stays framework-agnostic; add Spring wiring in "
                    + RUNTIME_ROOT + ".starter, " + RUNTIME_ROOT + ".webstarter, or "
                    + RUNTIME_ROOT + ".agent instead");

    private static final ArchRule SPRING_STARTER_SHOULD_NOT_DEPEND_ON_WEB_STARTER = noClasses()
            .that().resideInAPackage(RUNTIME_ROOT + ".starter..")
            .should().dependOnClassesThat().resideInAPackage(RUNTIME_ROOT + ".webstarter..")
            .because("a2ui-runtime-spring-starter is the non-web layer; put HTTP/SSE endpoints in "
                    + "a2ui-runtime-spring-web-starter instead");

    private static final ArchRule WEB_STARTER_SHOULD_NOT_DEPEND_ON_SHOWCASE = noClasses()
            .that().resideInAPackage(RUNTIME_ROOT + ".webstarter..")
            .should().dependOnClassesThat().resideInAPackage("com.kutaybuyukkorukcu.a2ui.showcase..")
            .because("published library modules must not depend on the sample host; register catalog "
                    + "contributions with A2UiCatalogContribution or keep host-only code in the showcase app");

    private static final ArchRule CORE_ARTIFACTS_SHOULD_NOT_DEPEND_ON_AGENT_STARTER = noClasses()
            .that().resideInAPackage(RUNTIME_ROOT + "..")
            .and().resideOutsideOfPackage(RUNTIME_ROOT + ".agent..")
            .should().dependOnClassesThat().resideInAPackage(RUNTIME_ROOT + ".agent..")
            .because("core runtime artifacts stay a UI runtime and must not depend on "
                    + "a2ui-agent-starter; the facts hop is an optional companion module");

    private static final ArchRule WEB_STARTER_SECURITY_TYPES_STAY_IN_SECURITY_PACKAGE = noClasses()
            .that().resideInAPackage(RUNTIME_ROOT + ".webstarter..")
            .and().resideOutsideOfPackage(RUNTIME_ROOT + ".webstarter.security..")
            .should().dependOnClassesThat().resideInAPackage("org.springframework.security..")
            .because("Spring Security stays optional; only "
                    + RUNTIME_ROOT + ".webstarter.security may import it, and auto-configuration "
                    + "loads that package only when SecurityContextHolder is present");

    private static final ArchRule AGENT_STARTER_SHOULD_NOT_DEPEND_ON_SHOWCASE = noClasses()
            .that().resideInAPackage(RUNTIME_ROOT + ".agent..")
            .should().dependOnClassesThat().resideInAPackage("com.kutaybuyukkorukcu.a2ui.showcase..")
            .because("a2ui-agent-starter is a published companion module and must not depend on the sample host");

    @Test
    void coreShouldNotDependOnSpring() {
        CORE_SHOULD_NOT_DEPEND_ON_SPRING.check(RUNTIME_CLASSES);
    }

    @Test
    void springStarterShouldNotDependOnWebStarter() {
        SPRING_STARTER_SHOULD_NOT_DEPEND_ON_WEB_STARTER.check(RUNTIME_CLASSES);
    }

    @Test
    void webStarterShouldNotDependOnShowcase() {
        WEB_STARTER_SHOULD_NOT_DEPEND_ON_SHOWCASE.check(RUNTIME_CLASSES);
    }

    @Test
    void coreArtifactsShouldNotDependOnAgentStarter() {
        CORE_ARTIFACTS_SHOULD_NOT_DEPEND_ON_AGENT_STARTER.check(RUNTIME_CLASSES);
    }

    @Test
    void agentStarterShouldNotDependOnShowcase() {
        AGENT_STARTER_SHOULD_NOT_DEPEND_ON_SHOWCASE.check(RUNTIME_CLASSES);
    }

    @Test
    void webStarterSecurityTypesStayInSecurityPackage() {
        WEB_STARTER_SECURITY_TYPES_STAY_IN_SECURITY_PACKAGE.check(RUNTIME_CLASSES);
    }
}