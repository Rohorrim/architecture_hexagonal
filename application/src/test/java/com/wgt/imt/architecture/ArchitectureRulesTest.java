package com.wgt.imt.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Tests d'architecture : ils transforment les règles du wiki (page « Règles d'architecture »)
 * en vérifications automatiques exécutées à chaque {@code mvn test}.
 * <p>
 * Ils vivent dans le module {@code application} car c'est le seul qui voit tous les autres modules
 * (c'est aussi le seul endroit autorisé à les connaître tous : c'est le point de composition).
 * <p>
 * Pour mesurer leur utilité, essayez de casser une règle (par exemple injecter {@code ClientsBddService}
 * dans {@code ClientsController}) puis relancez les tests.
 */
@AnalyzeClasses(packages = "com.wgt.imt.architecture", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureRulesTest {

    // Packages racines de chaque module Maven
    private static final String DOMAIN = "com.wgt.imt.architecture.business..";
    private static final String REST = "com.wgt.imt.architecture.rest..";
    private static final String MCP = "com.wgt.imt.architecture.mcp..";
    private static final String LISTENERS = "com.wgt.imt.architecture.listeners..";
    private static final String BDD = "com.wgt.imt.architecture.bdd..";
    private static final String WRITERS = "com.wgt.imt.architecture.writers..";

    // ------------------------------------------------------------------------------------------
    // Règle 1 : le domain ne dépend de rien (ni framework, ni adaptateur)
    // ------------------------------------------------------------------------------------------

    @ArchTest
    static final ArchRule domain_ne_depend_que_du_jdk_et_de_quelques_api_neutres =
            classes().that().resideInAPackage(DOMAIN)
                    .should().onlyDependOnClassesThat().resideInAnyPackage(
                            DOMAIN, "java..", "jakarta.validation..", "org.slf4j..", "lombok..")
                    .because("le domain doit rester utilisable sans Spring, sans MongoDB et sans HTTP");

    @ArchTest
    static final ArchRule domain_ne_connait_aucun_adaptateur =
            noClasses().that().resideInAPackage(DOMAIN)
                    .should().dependOnClassesThat().resideInAnyPackage(REST, MCP, LISTENERS, BDD, WRITERS)
                    .because("les dépendances pointent toujours vers le domain, jamais depuis lui");

    @ArchTest
    static final ArchRule domain_sans_annotation_spring =
            noClasses().that().resideInAPackage(DOMAIN)
                    .should().beAnnotatedWith("org.springframework.stereotype.Component")
                    .orShould().beAnnotatedWith("org.springframework.stereotype.Service")
                    .orShould().beAnnotatedWith("org.springframework.stereotype.Repository")
                    .orShould().beAnnotatedWith("org.springframework.context.annotation.Configuration")
                    .because("les services du domain sont instanciés par le module application (ControllerConfiguration)");

    // ------------------------------------------------------------------------------------------
    // Règle 2 : les adaptateurs d'entrée (IN) ne connaissent pas les adaptateurs de sortie (OUT)
    // ------------------------------------------------------------------------------------------

    @ArchTest
    static final ArchRule adaptateurs_in_ne_dependent_pas_des_adaptateurs_out =
            noClasses().that().resideInAnyPackage(REST, MCP, LISTENERS)
                    .should().dependOnClassesThat().resideInAnyPackage(BDD, WRITERS)
                    .because("un adaptateur IN passe par les services du domain, jamais par une implémentation OUT");

    @ArchTest
    static final ArchRule adaptateurs_out_ne_dependent_pas_des_adaptateurs_in =
            noClasses().that().resideInAnyPackage(BDD, WRITERS)
                    .should().dependOnClassesThat().resideInAnyPackage(REST, MCP, LISTENERS)
                    .because("la persistance et la publication d'événements ne savent pas qui les appelle");

    // ------------------------------------------------------------------------------------------
    // Règle 3 : les adaptateurs d'un même sens sont indépendants entre eux
    // ------------------------------------------------------------------------------------------

    @ArchTest
    static final ArchRule rest_ne_depend_ni_du_mcp_ni_des_listeners =
            noClasses().that().resideInAPackage(REST)
                    .should().dependOnClassesThat().resideInAnyPackage(MCP, LISTENERS)
                    .because("chaque adaptateur IN est une porte d'entrée autonome vers le domain");

    @ArchTest
    static final ArchRule mcp_ne_depend_pas_de_rest_ni_des_listeners =
            noClasses().that().resideInAPackage(MCP)
                    .should().dependOnClassesThat().resideInAnyPackage(REST, LISTENERS)
                    .because("chaque adaptateur IN est une porte d'entrée autonome vers le domain");

    @ArchTest
    static final ArchRule bdd_et_writers_sont_independants =
            noClasses().that().resideInAPackage(BDD)
                    .should().dependOnClassesThat().resideInAPackage(WRITERS)
                    .because("chaque adaptateur OUT n'est branché que sur un besoin du domain");

    // ------------------------------------------------------------------------------------------
    // Règle 4 : le détail technique d'un adaptateur ne fuit pas dans les autres couches
    // ------------------------------------------------------------------------------------------

    @ArchTest
    static final ArchRule seul_l_adaptateur_bdd_connait_mongodb =
            noClasses().that().resideOutsideOfPackage(BDD)
                    .should().dependOnClassesThat().resideInAnyPackage("org.springframework.data.mongodb..", "com.mongodb..")
                    .because("MongoDB est un détail d'implémentation de adapters-out-bdd");

    @ArchTest
    static final ArchRule seuls_les_adaptateurs_rest_et_mcp_connaissent_spring_web =
            noClasses().that().resideOutsideOfPackages(REST, MCP)
                    .should().dependOnClassesThat().resideInAnyPackage("org.springframework.web..", "jakarta.servlet..")
                    .because("HTTP est un détail d'implémentation des adaptateurs REST et MCP");
}
