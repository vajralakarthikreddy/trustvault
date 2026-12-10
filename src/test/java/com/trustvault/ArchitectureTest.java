package com.trustvault;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RestController;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.trustvault.vault.DocumentRepository;

/**
 * Rules about the code itself, checked on every build. They make the security design
 * hard to erode by accident (for example by a future AI-generated "quick fix").
 */
class ArchitectureTest {

    private static final JavaClasses CODE = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.trustvault");

    private static final Pattern MUTATORS = Pattern.compile(
            "(save|remove|update.*|upsert|findAndModify|findAndRemove|findAllAndRemove|findAndReplace|delete.*|replace.*"
                    + "|findOneAnd.*|drop.*|bulk.*)");

    private static final DescribedPredicate<JavaMethodCall> MUTATING_DATABASE_CALL =
            new DescribedPredicate<>("a MongoDB call that updates, replaces or deletes") {
                @Override
                public boolean test(JavaMethodCall call) {
                    JavaClass owner = call.getTargetOwner();
                    boolean database = owner.isAssignableTo(MongoOperations.class)
                            || owner.getPackageName().startsWith("com.mongodb");
                    return database && MUTATORS.matcher(call.getName()).matches();
                }
            };

    @Test
    void controllersNeverTouchRepositoriesOrTheDatabaseDirectly() {
        noClasses().that().resideInAPackage("..web..")
                .should().dependOnClassesThat().haveSimpleNameEndingWith("Repository")
                .orShould().dependOnClassesThat().resideInAnyPackage("org.springframework.data.mongodb..", "com.mongodb..")
                .because("all data access goes through services that call the Gatekeeper first")
                .check(CODE);
    }

    @Test
    void onlyTheGatekeeperMayLoadADocumentWithoutAPermissionCheck() {
        noClasses().that().doNotHaveSimpleName("Gatekeeper")
                .should().callMethod(DocumentRepository.class, "findActive", String.class)
                .because("every single-document access must go through Gatekeeper.require (G1)")
                .check(CODE);
    }

    @Test
    void theLedgerOnlyEverInserts() {
        noClasses().that().resideInAPackage("..ledger..")
                .should().callMethodWhere(MUTATING_DATABASE_CALL)
                .because("the audit trail is append-only (G5)")
                .check(CODE);
    }

    @Test
    void controllersLiveInTheWebLayer() {
        classes().that().areAnnotatedWith(Controller.class).or().areAnnotatedWith(RestController.class)
                .should().resideInAPackage("..web..")
                .check(CODE);
    }
}
