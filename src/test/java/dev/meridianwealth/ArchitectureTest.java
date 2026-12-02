package dev.meridianwealth;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;

/**
 * Regras executáveis do ADR 001 (hexagonal estrita) e do ADR 004 (dados 100% reais).
 * Uma violação quebra o {@code mvn verify}.
 */
@AnalyzeClasses(packages = "dev.meridianwealth", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {
    private static final String DOMAIN = "dev.meridianwealth.domain..";
    private static final String APPLICATION = "dev.meridianwealth.application..";
    private static final String INFRASTRUCTURE = "dev.meridianwealth.infrastructure..";
    private static final String WEB = "dev.meridianwealth.web..";
    private static final String CONFIG = "dev.meridianwealth.config..";

    @ArchTest
    static final ArchRule domainDependsOnlyOnTheJdk = classes().that().resideInAPackage(DOMAIN)
            .should().onlyDependOnClassesThat().resideInAnyPackage(DOMAIN, "java..")
            .because("o domínio é puro: só JDK e o próprio domínio (ADR 001)");

    @ArchTest
    static final ArchRule applicationDependsOnlyOnDomainAndJdk = classes().that().resideInAPackage(APPLICATION)
            .should().onlyDependOnClassesThat().resideInAnyPackage(APPLICATION, DOMAIN, "java..")
            .because("casos de uso são POJOs sem Spring, Jackson ou adaptadores (ADR 001)");

    @ArchTest
    static final ArchRule webDoesNotTouchInfrastructure = noClasses().that().resideInAPackage(WEB)
            .should().dependOnClassesThat().resideInAnyPackage(INFRASTRUCTURE, CONFIG)
            .because("adaptadores de entrada falam com a aplicação por portas (ADR 001)");

    @ArchTest
    static final ArchRule infrastructureDoesNotTouchWeb = noClasses().that().resideInAPackage(INFRASTRUCTURE)
            .should().dependOnClassesThat().resideInAnyPackage(WEB, CONFIG)
            .because("adaptadores de saída não conhecem a borda de entrada (ADR 001)");

    @ArchTest
    static final ArchRule noSimulatorInProduction = noClasses()
            .should().haveSimpleNameContaining("Simulat")
            .orShould().haveSimpleNameContaining("Synthetic")
            .orShould().haveSimpleNameContaining("Fake")
            .because("dados sintéticos só existem em src/test (ADR 004)");

    @ArchTest
    static final ArchRule randomnessOnlyForRetryJitter = noClasses().that()
            .resideOutsideOfPackage("dev.meridianwealth.infrastructure.resilience..")
            .should().dependOnClassesThat().haveFullyQualifiedName("java.util.Random")
            .orShould().dependOnClassesThat().haveFullyQualifiedName("java.util.concurrent.ThreadLocalRandom")
            .because("aleatoriedade sem semente só no jitter do retry; nunca para gerar preços (ADR 004)");

    @ArchTest
    static final ArchRule seededRandomnessOnlyForRetryJitterAndMonteCarlo = noClasses().that()
            .resideOutsideOfPackages("dev.meridianwealth.infrastructure.resilience..", "dev.meridianwealth.domain.montecarlo..", "dev.meridianwealth.domain.validation..")
            .should().dependOnClassesThat().haveFullyQualifiedName("java.util.SplittableRandom")
            .because("o único sorteio com semente explícita fora do jitter é o do Monte Carlo e o do bootstrap da validação do motor, que medem incerteza com semente fixa e nunca geram preços (ADR 020 e ADR 049)");

    @ArchTest
    static final ArchRule monteCarloIsPureDomain = classes().that().resideInAPackage("dev.meridianwealth.domain.montecarlo..")
            .should().onlyDependOnClassesThat().resideInAnyPackage("dev.meridianwealth.domain.montecarlo..", "java..")
            .because("o motor de projeção é puro e reprodutível: só JDK e ele mesmo (ADR 020)");

    /** Teto de métodos públicos de um caso de uso: passou disso, ele tem responsabilidades demais e vale quebrá-lo (item #57). */
    static final int MAX_PUBLIC_METHODS_PER_SERVICE = 20;
    /** Teto de parâmetros do construtor de classes do domínio e da aplicação (records e enums ficam de fora: o construtor é a lista de campos de um dado). */
    static final int MAX_CONSTRUCTOR_PARAMETERS = 8;

    private static ArchCondition<JavaClass> haveAtMostPublicMethods(int max) {
        return new ArchCondition<>("ter no máximo " + max + " métodos públicos") {
            @Override
            public void check(JavaClass c, ConditionEvents events) {
                long n = c.getMethods().stream().filter(m -> m.getModifiers().contains(JavaModifier.PUBLIC)).count();
                events.add(new SimpleConditionEvent(c, n <= max, c.getName() + " tem " + n + " métodos públicos (teto " + max + ")"));
            }
        };
    }

    private static ArchCondition<JavaClass> haveConstructorsWithAtMostParameters(int max) {
        return new ArchCondition<>("ter construtores com no máximo " + max + " parâmetros") {
            @Override
            public void check(JavaClass c, ConditionEvents events) {
                int worst = c.getConstructors().stream().mapToInt(k -> k.getRawParameterTypes().size()).max().orElse(0);
                events.add(new SimpleConditionEvent(c, worst <= max, c.getName() + " tem um construtor com " + worst + " parâmetros (teto " + max + ")"));
            }
        };
    }

    @ArchTest
    static final ArchRule domainSubjectsHaveNoCycles = slices().matching("dev.meridianwealth.domain.(*)..").should().beFreeOfCycles()
            .because("assuntos do domínio (carteira, risco, perfil...) não podem depender uns dos outros em círculo (item #57)");

    @ArchTest
    static final ArchRule applicationSubjectsHaveNoCycles = slices().matching("dev.meridianwealth.application.(auth|portfolio|privacy|risk)..").should().beFreeOfCycles()
            .because("assuntos da aplicação não podem depender uns dos outros em círculo; o pacote port fica de fora porque as portas citam os tipos de cada assunto (item #57)");

    @ArchTest
    static final ArchRule servicesStayCohesive = classes().that().resideInAPackage(APPLICATION).and().haveSimpleNameEndingWith("Service").should(haveAtMostPublicMethods(MAX_PUBLIC_METHODS_PER_SERVICE))
            .because("um caso de uso com métodos demais tem razões demais para mudar (item #57)");

    @ArchTest
    static final ArchRule constructorsStayShort = classes().that().resideInAnyPackage(DOMAIN, APPLICATION).and().areNotRecords().and().areNotEnums().should(haveConstructorsWithAtMostParameters(MAX_CONSTRUCTOR_PARAMETERS))
            .because("construtor com muitos parâmetros é sinal de classe fazendo coisa demais (item #57)");
}
