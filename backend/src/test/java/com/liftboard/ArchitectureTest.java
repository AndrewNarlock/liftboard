package com.liftboard;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideOutsideOfPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RestController;

/**
 * Keeps the package structure from docs/PLAN.md section 3 from rotting.
 *
 * <p>Each top-level package under {@code com.liftboard} is a feature (plus {@code common} and
 * {@code config}). Inside a feature the layers are {@code api}, {@code service}, {@code domain}
 * and {@code repository}. Several rules pass trivially while the feature packages are still
 * empty; they start to bite as each phase adds code.
 */
class ArchitectureTest {

    private static final String ROOT = "com.liftboard";

    /** Packages that are shared infrastructure rather than product features. */
    private static final Set<String> SHARED = Set.of("common", "config");

    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_JARS)
            .importPackages(ROOT);

    @Test
    void productionClassesWereFound() {
        // Guards every rule below: an empty import would make them all pass without checking anything.
        assertThat(CLASSES).isNotEmpty();
        assertThat(CLASSES.contain(LiftboardApplication.class)).isTrue();
    }

    @Test
    void featuresDoNotDependOnEachOtherInCycles() {
        slices().matching(ROOT + ".(*)..").should().beFreeOfCycles().check(CLASSES);
    }

    @Test
    void commonDependsOnNoFeature() {
        classes().that().resideInAPackage(ROOT + ".common..")
                .should().onlyDependOnClassesThat(
                        resideOutsideOfPackage(ROOT + "..").or(resideInAPackage(ROOT + ".common..")))
                .because("common is shared by every feature, so it cannot know about any of them")
                .check(CLASSES);
    }

    @Test
    void aFeatureUsesAnotherFeatureOnlyThroughItsServiceOrDomain() {
        classes().that().resideInAPackage(ROOT + "..")
                .should(notReachIntoAnotherFeaturesInternals())
                .because("another feature's controllers, DTOs and repositories are its private details "
                        + "(for example, feed may not read leaderboard tables directly)")
                .check(CLASSES);
    }

    @Test
    void onlyTheApiLayerKnowsAboutTheApiLayer() {
        noClasses().that().resideInAnyPackage(ROOT + ".*.service..", ROOT + ".*.domain..", ROOT + ".*.repository..")
                .should().dependOnClassesThat().resideInAPackage(ROOT + ".*.api..")
                .because("business logic must not depend on controllers or DTOs")
                .allowEmptyShould(true)
                .check(CLASSES);
    }

    @Test
    void controllersDoNotTalkToRepositories() {
        noClasses().that().resideInAPackage(ROOT + ".*.api..")
                .should().dependOnClassesThat().resideInAPackage(ROOT + ".*.repository..")
                .because("controllers hold no business logic; they call a service")
                .allowEmptyShould(true)
                .check(CLASSES);
    }

    @Test
    void domainDoesNotDependOnServicesOrRepositories() {
        noClasses().that().resideInAPackage(ROOT + ".*.domain..")
                .should().dependOnClassesThat().resideInAnyPackage(ROOT + ".*.service..", ROOT + ".*.repository..")
                .because("domain rules are plain code that can be tested without a database")
                .allowEmptyShould(true)
                .check(CLASSES);
    }

    @Test
    void businessLogicDoesNotTouchHttpTypes() {
        noClasses().that().resideInAnyPackage(ROOT + ".*.service..", ROOT + ".*.domain..", ROOT + ".*.repository..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "jakarta.servlet..", "org.springframework.http..", "org.springframework.web..")
                .because("services do not touch HTTP types; they throw ApiException with an ErrorCode")
                .allowEmptyShould(true)
                .check(CLASSES);
    }

    @Test
    void entitiesNeverReachTheApiLayer() {
        noClasses().that().resideInAPackage(ROOT + ".*.api..")
                .should().dependOnClassesThat().areAnnotatedWith(jakarta.persistence.Entity.class)
                .because("the API returns DTOs, so a new database column can never leak by accident")
                .allowEmptyShould(true)
                .check(CLASSES);
    }

    @Test
    void controllersLiveInAnApiPackage() {
        classes().that().areAnnotatedWith(RestController.class).or().areAnnotatedWith(Controller.class)
                .should().resideInAnyPackage(ROOT + ".*.api..", ROOT + ".common.error..")
                .because("endpoints are only defined in a feature's api package "
                        + "(the shared error page is the one exception)")
                .check(CLASSES);
    }

    @Test
    void dependenciesAreInjectedThroughConstructors() {
        noFields().should().beAnnotatedWith(Autowired.class)
                .because("constructor injection keeps classes testable without Spring")
                .check(CLASSES);
    }

    @Test
    void nothingWritesToStandardOutputOrUsesJavaUtilLogging() {
        NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS.check(CLASSES);
        NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING.check(CLASSES);
    }

    /** The feature a class belongs to: the package segment right after {@code com.liftboard}. */
    private static Optional<String> featureOf(JavaClass javaClass) {
        String pkg = javaClass.getPackageName();
        if (!pkg.startsWith(ROOT + ".")) {
            return Optional.empty();
        }
        String rest = pkg.substring(ROOT.length() + 1);
        int dot = rest.indexOf('.');
        return Optional.of(dot < 0 ? rest : rest.substring(0, dot));
    }

    private static boolean isInternalLayer(JavaClass javaClass, String feature) {
        String pkg = javaClass.getPackageName() + ".";
        String base = ROOT + "." + feature + ".";
        return pkg.startsWith(base + "api.") || pkg.startsWith(base + "repository.");
    }

    private static ArchCondition<JavaClass> notReachIntoAnotherFeaturesInternals() {
        return new ArchCondition<>("not depend on the api or repository package of another feature") {
            @Override
            public void check(JavaClass origin, ConditionEvents events) {
                Optional<String> originFeature = featureOf(origin);
                for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                    JavaClass target = dependency.getTargetClass();
                    Optional<String> targetFeature = featureOf(target);
                    if (targetFeature.isEmpty() || SHARED.contains(targetFeature.get())
                            || targetFeature.equals(originFeature)) {
                        continue;
                    }
                    if (isInternalLayer(target, targetFeature.get())) {
                        events.add(SimpleConditionEvent.violated(dependency, dependency.getDescription()));
                    }
                }
            }
        };
    }
}
