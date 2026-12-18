package com.ebim.tms.architecture;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.type;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/**
 * Pragmatic hexagonal architecture (ADR-048): guidelines J-01 and J-02.
 *
 * <ul>
 *   <li><b>J-01</b> - four layers per module: {@code api}, {@code application} (with
 *       {@code application.port}), {@code domain} and {@code infrastructure}. What is cross-cutting
 *       goes in {@code shared}.</li>
 *   <li><b>J-02</b> - the application depends on ports, not on infrastructure: an application
 *       service receives interfaces from {@code application.port}; their implementations live in
 *       {@code infrastructure}.</li>
 *   <li><b>Domain</b> - {@code jakarta.persistence} mapping annotations are allowed; Spring, Spring
 *       Data (auditing, {@code Persistable}), Lombok and any {@code api} or {@code infrastructure}
 *       class are not.</li>
 * </ul>
 *
 * <p>The full skeleton is enforced on {@link #HEXAGONAL_MODULES}. The domain rules hold for every
 * module of the code base, because they already do: they are here so nothing regresses. A module
 * joins {@link #HEXAGONAL_MODULES} the day it is brought to the skeleton - a master-data CRUD may
 * keep calling its Spring Data repository from its service (no ports of its own), but then it is
 * not listed here, and ADR-048 says so.
 */
@AnalyzeClasses(packages = HexagonalLayersTest.ROOT, importOptions = ImportOption.DoNotIncludeTests.class)
class HexagonalLayersTest {

    static final String ROOT = "com.ebim.tms";

    /** The modules held to J-01 and J-02 in full. A module missing from here is not checked by them. */
    static final List<String> HEXAGONAL_MODULES = List.of("ai", "appointments", "audit", "costing", "fleet",
            "iam", "integration", "intelligence", "masterdata", "notification", "orders", "planning", "rates",
            "routing", "settlement", "tracking");

    private static final List<String> LAYERS = List.of("api", "application", "domain", "infrastructure");

    // --- J-01: four layers ----------------------------------------------------------------

    @ArchTest
    static final ArchRule every_class_lives_in_one_of_the_four_layers =
            classes()
                    .that().resideInAnyPackage(modulePackages())
                    // The module root keeps its package-info: documentation of the module, not code.
                    .and().doNotHaveSimpleName("package-info")
                    .should().resideInAnyPackage(layerPackages())
                    .because("J-01: a module is api, application (with port), domain and infrastructure - "
                            + "nothing beside them");

    /**
     * Each layer exists in source, even when it holds only a {@code package-info.java} that says why
     * it is empty ({@code ai.api}, {@code routing.api}): the skeleton is the same in every module.
     * Checked on the source tree because a package with no class leaves nothing in the bytecode.
     */
    @ArchTest
    void every_module_has_the_four_layers_and_its_ports(JavaClasses ignored) throws IOException {
        Path sources = Path.of("src", "main", "java").resolve(ROOT.replace('.', '/'));
        assertThat(sources).as("run from backend/tms-api").isDirectory();
        for (String module : HEXAGONAL_MODULES) {
            for (String layer : List.of("api", "application", "application/port", "domain", "infrastructure")) {
                Path folder = sources.resolve(module).resolve(layer);
                assertThat(folder).as("J-01: %s needs %s", module, layer).isDirectory();
                try (Stream<Path> files = Files.list(folder)) {
                    assertThat(files.anyMatch(file -> file.toString().endsWith(".java")))
                            .as("J-01: %s/%s holds at least one source file (a package-info.java at least)",
                                    module, layer)
                            .isTrue();
                }
            }
        }
    }

    // --- J-02: dependencies point inwards, the application sees ports ----------------------

    /**
     * Inside a module: {@code domain} depends on nothing of the module but itself; {@code application}
     * on {@code domain}; {@code api} and {@code infrastructure} on both - and nothing depends on
     * {@code api} or {@code infrastructure}, so the application reaches them only through the
     * interfaces of {@code application.port}, wired by Spring.
     */
    @ArchTest
    void layers_depend_inwards(JavaClasses classes) {
        for (String module : HEXAGONAL_MODULES) {
            String base = ROOT + "." + module;
            layeredArchitecture()
                    .consideringOnlyDependenciesInLayers()
                    .withOptionalLayers(true)
                    .layer("api").definedBy(base + ".api..")
                    .layer("application").definedBy(base + ".application..")
                    .layer("domain").definedBy(base + ".domain..")
                    .layer("infrastructure").definedBy(base + ".infrastructure..")
                    .whereLayer("api").mayNotBeAccessedByAnyLayer()
                    .whereLayer("infrastructure").mayNotBeAccessedByAnyLayer()
                    .whereLayer("application").mayOnlyBeAccessedByLayers("api", "infrastructure")
                    .whereLayer("domain").mayOnlyBeAccessedByLayers("api", "application", "infrastructure")
                    .because("J-02: the application depends on ports, never on infrastructure; "
                            + "the domain depends on nothing outside itself")
                    .check(classes);
        }
    }

    @ArchTest
    static final ArchRule ports_are_interfaces =
            classes()
                    .that().resideInAnyPackage(portPackages())
                    .and().areTopLevelClasses()
                    .should().beInterfaces()
                    .because("J-02: application.port declares what the application needs; "
                            + "records nested in a port are its vocabulary, an implementation is not")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule port_implementations_live_in_infrastructure =
            classes()
                    .that().implement(resideInAnyPackage(portPackages()))
                    .and().areNotInterfaces()
                    .should().resideInAnyPackage(packagesOf(".infrastructure.."))
                    .because("J-02: the implementations of application.port live in infrastructure")
                    .allowEmptyShould(true);

    // --- Domain: every module --------------------------------------------------------------

    @ArchTest
    static final ArchRule domain_is_free_of_spring_spring_data_and_lombok =
            noClasses()
                    .that().resideInAPackage(ROOT + "..domain..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "org.springframework..", "org.springframework.data..", "lombok..")
                    .because("pragmatic hexagonal: a domain class may carry jakarta.persistence mapping "
                            + "annotations and nothing of Spring, Spring Data (auditing, Persistable) or Lombok");

    /**
     * The two exceptions allowed are plain {@code RuntimeException}s of the shared kernel that four
     * domain entities of settlement and fleet throw today. They sit in {@code shared.api} for
     * historical reasons; ADR-048 records moving them as debt, and this list may only shrink.
     */
    @ArchTest
    static final ArchRule domain_does_not_depend_on_api_or_infrastructure =
            noClasses()
                    .that().resideInAPackage(ROOT + "..domain..")
                    .should().dependOnClassesThat(
                            resideInAnyPackage(ROOT + "..api..", ROOT + "..infrastructure..")
                                    .and(not(type(ConflictException.class)))
                                    .and(not(type(InvalidRequestException.class))))
                    .because("pragmatic hexagonal: the domain knows no controller, DTO, repository or adapter");

    private static String[] modulePackages() {
        return HEXAGONAL_MODULES.stream().map(module -> ROOT + "." + module + "..").toArray(String[]::new);
    }

    private static String[] layerPackages() {
        return HEXAGONAL_MODULES.stream()
                .flatMap(module -> LAYERS.stream().map(layer -> ROOT + "." + module + "." + layer + ".."))
                .toArray(String[]::new);
    }

    private static String[] portPackages() {
        return packagesOf(".application.port..");
    }

    private static String[] packagesOf(String suffix) {
        return HEXAGONAL_MODULES.stream().map(module -> ROOT + "." + module + suffix).toArray(String[]::new);
    }
}
