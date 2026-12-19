package com.javadeeplab.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import jakarta.persistence.Entity;

/** Executable version of the rules listed in docs/ARCHITECTURE.md ("Mimari kurallar"). */
@AnalyzeClasses(packages = "com.javadeeplab", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule controllersMustNotAccessRepositories = noClasses()
            .that()
            .resideInAPackage("..controller..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("..repository..")
            .because("controller'lar yalnızca service arayüzleri üzerinden çalışır");

    @ArchTest
    static final ArchRule controllersMustNotExposeEntities = noClasses()
            .that()
            .resideInAPackage("..controller..")
            .should()
            .dependOnClassesThat()
            .areAnnotatedWith(Entity.class)
            .because("API sözleşmesi DTO'lardır; entity serialize etmek lazy loading ve veri sızıntısı demektir");

    @ArchTest
    static final ArchRule serviceImplsAreNotUsedDirectly = noClasses()
            .that()
            .resideOutsideOfPackage("..service.impl..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("..service.impl..")
            .because("çağıranlar service arayüzüne bağımlıdır; implementasyon proxy'lenebilir ve değiştirilebilir");

    @ArchTest
    static final ArchRule sharedDoesNotDependOnFeatures = noClasses()
            .that()
            .resideInAPackage("com.javadeeplab.shared..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(
                    "com.javadeeplab.ecommerce..", "com.javadeeplab.identity..", "com.javadeeplab.laboratory..")
            .because("shared modülü feature modüllerinin altında yer alır");

    @ArchTest
    static final ArchRule noCyclesBetweenModules =
            slices().matching("com.javadeeplab.(*)..").should().beFreeOfCycles();
}
