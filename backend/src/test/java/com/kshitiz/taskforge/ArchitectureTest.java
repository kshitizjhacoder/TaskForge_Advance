package com.kshitiz.taskforge;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import jakarta.persistence.Entity;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static com.tngtech.archunit.base.DescribedPredicate.alwaysTrue;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

/**
 * Architecture rules checked on every build (ArchUnit).
 *
 * <p>Each feature package ({@code task}, {@code project}, ...) is split into three layers:
 * {@code domain} (pure business rules), {@code application} (use cases) and {@code adapter}
 * (REST, JPA, S3, Gemini). Dependencies may only point inwards: adapter → application → domain.
 * These rules turn that convention into a failing test, so it can't erode silently.
 */
@AnalyzeClasses(packages = "com.kshitiz.taskforge", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    private static final String BASE = "com.kshitiz.taskforge";
    private static final List<String> FEATURES = List.of("auth", "master", "user", "project", "task", "ai");

    /** The domain is plain Java: no Spring, no JPA, no validation annotations, no outer layers. */
    @ArchTest
    static final ArchRule domainIsFrameworkFree = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "org.springframework..", "jakarta..", "org.hibernate..", "..application..", "..adapter..")
            .because("business rules must be testable without Spring and survive a framework change");

    /** Use cases talk to the outside world only through domain ports, never adapter classes. */
    @ArchTest
    static final ArchRule applicationDoesNotUseAdapters = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAPackage("..adapter..")
            .because("services depend on ports; adapters implement them");

    /** Services signal problems with common.exception types; HTTP details belong to the REST adapter. */
    @ArchTest
    static final ArchRule coreDoesNotKnowHttp = noClasses()
            .that().resideInAnyPackage("..domain..", "..application..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.http..", "org.springframework.web..")
            .because("GlobalExceptionHandler maps exceptions to HTTP status codes");

    /** Shared code is used by every feature, so it must not depend on any one of them. */
    @ArchTest
    static final ArchRule commonDependsOnNoFeature = noClasses()
            .that().resideInAPackage(BASE + ".common..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    FEATURES.stream().map(f -> BASE + "." + f + "..").toArray(String[]::new));

    /**
     * A feature may use another feature's services or domain, but never its adapters.
     * The shared helpers in {@code common.adapter} (BaseJpaEntity, PageParams, ...) are meant to be reused.
     */
    @ArchTest
    static final ArchRule adaptersArePrivateToTheirFeature = slices()
            .matching(BASE + ".(*).adapter..")
            .should().notDependOnEachOther()
            .ignoreDependency(alwaysTrue(), resideInAPackage(BASE + ".common.."))
            .because("controllers, JPA entities and repositories are implementation details of one feature");

    /** No feature may (directly or indirectly) depend on itself; e.g. task → project → task. */
    @ArchTest
    static final ArchRule featuresAreFreeOfCycles = slices()
            .matching(BASE + ".(*)..")
            .should().beFreeOfCycles();

    /** Domain ports are interfaces, implemented by adapters. */
    @ArchTest
    static final ArchRule portsAreInterfaces = classes()
            .that().resideInAPackage("..domain.port..")
            .should().beInterfaces();

    /** REST controllers live in the REST adapter of their feature. */
    @ArchTest
    static final ArchRule controllersLiveInRestAdapters = classes()
            .that().areAnnotatedWith(RestController.class)
            .should().resideInAPackage("..adapter.rest..");

    /** JPA entities live in the persistence adapter; the domain has its own model classes. */
    @ArchTest
    static final ArchRule entitiesLiveInPersistenceAdapters = classes()
            .that().areAnnotatedWith(Entity.class)
            .should().resideInAPackage("..adapter.persistence..");
}
