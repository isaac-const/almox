package dev.almox;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.RestController;

/** Regras de arquitetura executáveis: se alguém quebrar uma camada, o build quebra. */
@AnalyzeClasses(packages = "dev.almox", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule domainDoesNotKnowTheOuterLayers = noClasses().that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage("..service..", "..api..", "..repo..", "..web..")
            .because("o domínio guarda as regras e não pode depender de quem as usa");

    @ArchTest
    static final ArchRule controllersNeverTouchRepositories = noClasses().that().resideInAnyPackage("..api..", "..web..")
            .should().dependOnClassesThat().resideInAPackage("..repo..")
            .because("controladores falam com serviços; o acesso a dados fica atrás da camada de serviço");

    @ArchTest
    static final ArchRule featureModulesHaveNoCycles = slices().matching("dev.almox.(*)..").should().beFreeOfCycles();

    @ArchTest
    static final ArchRule restControllersLiveInApiPackages = classes().that().areAnnotatedWith(RestController.class)
            .should().resideInAnyPackage("..api..", "..security..");

    @ArchTest
    static final ArchRule servicesLiveInServicePackages = classes().that().areAnnotatedWith(Service.class)
            .should().resideInAnyPackage("..service..", "..idempotency..", "..security..");

    @ArchTest
    static final ArchRule constructorInjectionOnly = noFields().should().beAnnotatedWith(Autowired.class)
            .because("dependências entram pelo construtor: ficam explícitas e testáveis");

    @ArchTest
    static final ArchRule stockDoesNotDependOnReservationOrPurchasing = noClasses().that().resideInAPackage("dev.almox.stock..")
            .should().dependOnClassesThat().resideInAnyPackage("dev.almox.reservation..", "dev.almox.purchasing..")
            .because("reserva e compra usam o estoque, nunca o contrário");
}
