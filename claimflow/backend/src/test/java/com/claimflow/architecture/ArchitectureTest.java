package com.claimflow.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

/**
 * Fails the build if the hexagonal layering or the module boundaries are broken. These rules are
 * what keep "modular monolith" from decaying into "big ball of mud", and what make each module
 * extractable later.
 */
@AnalyzeClasses(packages = "com.claimflow", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule layersDependInwardOnly = layeredArchitecture()
            .consideringOnlyDependenciesInLayers()
            .layer("Api").definedBy("com.claimflow.*.api..")
            .layer("Application").definedBy("com.claimflow.*.application..")
            .layer("Domain").definedBy("com.claimflow.*.domain..")
            .layer("Infrastructure").definedBy("com.claimflow.*.infrastructure..")
            .whereLayer("Api").mayNotBeAccessedByAnyLayer()
            .whereLayer("Infrastructure").mayNotBeAccessedByAnyLayer()
            .whereLayer("Application").mayOnlyBeAccessedByLayers("Api", "Infrastructure", "Application")
            .whereLayer("Domain").mayOnlyBeAccessedByLayers("Api", "Application", "Infrastructure", "Domain");

    @ArchTest
    static final ArchRule domainIsPureJava = noClasses()
            .that().resideInAPackage("com.claimflow..domain..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "org.springframework..", "jakarta.persistence..", "org.hibernate..", "org.apache.kafka..",
                    "com.fasterxml.jackson..", "com.claimflow.contract..", "com.claimflow..application..",
                    "com.claimflow..infrastructure..", "com.claimflow..api..")
            .because("the domain holds the business rules and must not know about frameworks or transport");

    @ArchTest
    static final ArchRule eventsArePureJava = noClasses()
            .that().resideInAPackage("com.claimflow.shared.events..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "com.fasterxml.jackson..",
                    "org.apache.kafka..");

    @ArchTest
    static final ArchRule applicationHasNoInfrastructureOrTransportDetails = noClasses()
            .that().resideInAPackage("com.claimflow..application..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "jakarta.persistence..", "org.hibernate..", "org.apache.kafka..", "org.springframework.kafka..",
                    "org.springframework.jdbc..", "org.springframework.web..", "com.claimflow.contract..",
                    "com.claimflow.shared.messaging..", "com.claimflow.shared.web..");

    @ArchTest
    static final ArchRule generatedContractOnlyAtTheEdge = noClasses()
            .that().resideOutsideOfPackages("com.claimflow..api..", "com.claimflow.contract..",
                    "com.claimflow.shared.security.dev..")
            .should().dependOnClassesThat().resideInAPackage("com.claimflow.contract..")
            .because("generated DTOs are the wire format; the core works with domain types");

    @ArchTest
    static final ArchRule workloadKnowsClaimsOnlyThroughEvents = noClasses()
            .that().resideInAPackage("com.claimflow.workload..")
            .should().dependOnClassesThat().resideInAnyPackage("com.claimflow.claims..", "com.claimflow.policy..",
                    "com.claimflow.notification..");

    @ArchTest
    static final ArchRule notificationKnowsClaimsOnlyThroughEvents = noClasses()
            .that().resideInAPackage("com.claimflow.notification..")
            .should().dependOnClassesThat().resideInAnyPackage("com.claimflow.claims..", "com.claimflow.policy..",
                    "com.claimflow.workload..");

    @ArchTest
    static final ArchRule policyIsIndependent = noClasses()
            .that().resideInAPackage("com.claimflow.policy..")
            .should().dependOnClassesThat().resideInAnyPackage("com.claimflow.claims..", "com.claimflow.workload..",
                    "com.claimflow.notification..");

    @ArchTest
    static final ArchRule claimsUsesOnlyPolicyPublishedApi = noClasses()
            .that().resideInAPackage("com.claimflow.claims..")
            .should().dependOnClassesThat().resideInAnyPackage("com.claimflow.policy.infrastructure..",
                    "com.claimflow.policy.api..", "com.claimflow.workload..", "com.claimflow.notification..");

    @ArchTest
    static final ArchRule sharedKernelDoesNotDependOnModules = noClasses()
            .that().resideInAPackage("com.claimflow.shared..")
            .should().dependOnClassesThat().resideInAnyPackage("com.claimflow.claims..", "com.claimflow.policy..",
                    "com.claimflow.workload..", "com.claimflow.notification..");

    @ArchTest
    static final ArchRule noFieldInjection = noFields().should().beAnnotatedWith(Autowired.class)
            .because("constructor injection makes dependencies explicit and classes testable");

    @ArchTest
    static void domainNeverReadsTheSystemClock(JavaClasses classes) {
        noClasses().that().resideInAPackage("com.claimflow..domain..")
                .should().callMethod(Instant.class, "now")
                .orShould().callMethod(LocalDate.class, "now")
                .orShould().callMethod(LocalDateTime.class, "now")
                .because("time is passed in from an injected Clock so behaviour is deterministic")
                .check(classes);
    }
}
