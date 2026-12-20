package analyzer;

import static analyzer.Project.Layer.*;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.*;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import analyzer.Project.*;
import com.tngtech.archunit.core.domain.*;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.GeneralCodingRules;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.*;

/** Builds the rules that make sense for a project, and counts what breaks each of them. */
final class Rules {
    static final String ARCHITECTURE = "Clean Architecture", DDD = "DDD", SOLID = "SOLID", CLEAN_CODE = "Clean Code", KISS = "KISS", TESTS = "Tests";
    private static final String SYNTAX = "static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.", REST = "org.springframework.web.bind.annotation.RestController", CONTROLLER = "org.springframework.stereotype.Controller",
        TRANSACTIONAL = "org.springframework.transaction.annotation.Transactional";
    private static final List<String> ENTITIES = List.of("jakarta.persistence.Entity", "javax.persistence.Entity");
    private static final String[] TECHNOLOGY = {"org.springframework..", "jakarta.persistence..", "javax.persistence..", "org.hibernate.."};

    private final Project p;
    private final List<Rule> out = new ArrayList<>();
    private String family;

    private Rules(Project p) { this.p = p; }

    static List<Rule> of(Project p) { Rules r = new Rules(p); r.build(); return r.out; }

    private void build() {
        boolean hexagonal = p.style == Style.HEXAGONAL;
        family = ARCHITECTURE;
        forbid("controllers_sans_repositories", List.of(WEB), List.of(PERSISTENCE), "Les contrôleurs n'utilisent pas directement les repositories", "Un contrôleur qui lit la base saute les contrôles et les transactions des services.");
        forbid("services_sans_web", List.of(SERVICE), List.of(WEB), "Les services ne dépendent pas de la couche web", "Un service doit pouvoir être appelé par une tâche planifiée ou un message, sans requête HTTP.");
        forbid("repositories_sans_services", List.of(PERSISTENCE), List.of(SERVICE, WEB), "Les repositories ne dépendent ni des services ni du web", "L'accès aux données est la couche la plus basse : elle ne doit pas connaître celles qui l'utilisent.");
        forbid("domaine_independant", List.of(DOMAIN), List.of(WEB, APPLICATION, SERVICE, PERSISTENCE, INFRASTRUCTURE), "Le domaine ne dépend d'aucune autre couche", "Les règles métier restent stables quand l'API, la base ou un fournisseur change.");
        forbid("application_sans_infrastructure", List.of(APPLICATION), List.of(INFRASTRUCTURE, WEB), "L'application ne dépend pas de l'infrastructure", "Les cas d'usage passent par des interfaces, que l'infrastructure implémente.");
        if (p.patterns.containsKey(DOMAIN)) {
            String[] from = packages(List.of(DOMAIN));
            add("domaine_sans_framework", "Le domaine n'utilise ni Spring ni JPA", "Le métier se teste sans démarrer de framework, et survit à un changement de technologie.",
                noClasses().that().resideInAnyPackage(from).should().dependOnClassesThat().resideInAnyPackage(TECHNOLOGY),
                "noClasses().that().resideInAnyPackage(" + list(from) + ")\n.should().dependOnClassesThat().resideInAnyPackage(" + list(TECHNOLOGY) + ")", Set.of(SYNTAX + "noClasses"), null, c -> p.layer(c) == DOMAIN, hexagonal);
        }
        long modules = p.classes.stream().map(p::module).filter(m -> !m.isEmpty()).distinct().count();
        if (modules > 1) {
            String slice = p.base.isEmpty() ? "(*).." : p.base + ".(*)..";
            ArchRule cycles = slices().matching(slice).should().beFreeOfCycles();
            Rule r = new Rule("aucun_cycle", "Aucun cycle entre les packages principaux", "Deux packages qui dépendent l'un de l'autre ne peuvent plus être compris, testés ou séparés l'un sans l'autre.", cycles,
                "slices().matching(" + quote(slice) + ").should().beFreeOfCycles()", Set.of("static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices"), null, modules, true, p.classes);
            r.offenders = 0; // A cycle is worth fixing whatever their number.
            r.family = family;
            out.add(r);
        }
        family = DDD;
        if (p.modulesWithRepositories().size() > 1) {
            String[] repositories = packages(List.of(PERSISTENCE));
            add("repositories_prives_au_module", "Un module n'utilise pas les repositories d'un autre module", "Chaque module garde la maîtrise de ses données. Les autres passent par son service.",
                classes().should(Conditions.ownRepositories(p, resideInAnyPackage(repositories))), "classes().should(UTILISER_SES_PROPRES_REPOSITORIES)",
                imports("classes", "core.domain.Dependency", "core.domain.JavaClass", "base.DescribedPredicate"), Conditions.ownRepositories(p.base, list(repositories), p.modulesWithRepositories()), c -> p.modulesWithRepositories().contains(p.module(c)), true);
            out.get(out.size() - 1).imports.add("java.util.Set");
        }
        family = ARCHITECTURE;
        Predicate<JavaClass> rest = c -> c.isAnnotatedWith(REST), controller = c -> rest.test(c) || c.isAnnotatedWith(CONTROLLER);
        if (any(rest)) {
            if (any(c -> c.isAnnotatedWith("jakarta.persistence.Entity") || c.isAnnotatedWith("javax.persistence.Entity")))
                add("api_sans_entites", "L'API REST n'expose pas d'entité JPA", "Une entité renvoyée telle quelle publie des champs internes et déclenche des chargements en cascade. Un DTO choisit ce qui sort.",
                    methods().that().areDeclaredInClassesThat().areAnnotatedWith(REST).and().arePublic().should(Conditions.noEntity()),
                    "methods().that().areDeclaredInClassesThat().areAnnotatedWith(" + quote(REST) + ").and().arePublic()\n.should(NE_PAS_EXPOSER_D_ENTITE)",
                    imports("methods", "core.domain.JavaMethod"), Conditions.NO_ENTITY, rest, true);
            family = CLEAN_CODE;
            add("controllers_bien_nommes", "Les contrôleurs REST finissent par « Controller »", "Un nom régulier permet de trouver une classe sans la chercher.",
                classes().that().areAnnotatedWith(REST).should().haveSimpleNameEndingWith("Controller"), "classes().that().areAnnotatedWith(" + quote(REST) + ")\n.should().haveSimpleNameEndingWith(\"Controller\")", Set.of(SYNTAX + "classes"), null, rest, true);
        }
        family = ARCHITECTURE;
        if (any(controller) && any(c -> c.getMethods().stream().anyMatch(m -> m.isAnnotatedWith(TRANSACTIONAL)) || c.isAnnotatedWith(TRANSACTIONAL)))
            add("transactions_hors_controllers", "Pas de transaction ouverte par un contrôleur REST", "La transaction durerait pendant tout le traitement de la requête. Sa place est dans le service.",
                noMethods().that().areDeclaredInClassesThat().areAnnotatedWith(REST).should().beAnnotatedWith(TRANSACTIONAL), "noMethods().that().areDeclaredInClassesThat().areAnnotatedWith(" + quote(REST) + ")\n.should().beAnnotatedWith(" + quote(TRANSACTIONAL) + ")", Set.of(SYNTAX + "noMethods"), null, rest, any(rest));
        family = SOLID;
        general("injection_par_constructeur", "Pas d'injection dans les champs", "Avec un constructeur, les dépendances sont visibles et la classe se teste sans Spring.", "NO_CLASSES_SHOULD_USE_FIELD_INJECTION", GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION);
        family = CLEAN_CODE;
        general("pas_de_system_out", "Pas d'écriture dans la console", "System.out et printStackTrace échappent aux réglages des logs.", "NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS", GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS);
        general("exceptions_precises", "Pas d'exception générique", "Lancer Exception ou RuntimeException empêche de traiter chaque erreur correctement.", "NO_CLASSES_SHOULD_THROW_GENERIC_EXCEPTIONS", GeneralCodingRules.NO_CLASSES_SHOULD_THROW_GENERIC_EXCEPTIONS);
        domainDesign(hexagonal);
        design();
        cleanCode();
        if (p.withTests != null) tests();
    }

    private void domainDesign(boolean hexagonal) {
        family = DDD;
        Predicate<JavaClass> value = c -> c.isAnnotatedWith("jakarta.persistence.Embeddable") || c.isAnnotatedWith("javax.persistence.Embeddable");
        String setter = "set[A-Z].*";
        if (any(value))
            add("objets_valeur_immuables", "Un objet valeur n'a pas de setter", "Un montant ou une adresse se remplace en entier. Le modifier en place change aussi ceux qui le partagent.",
                noMethods().that().areDeclaredInClassesThat().areAnnotatedWith("jakarta.persistence.Embeddable").or().areDeclaredInClassesThat().areAnnotatedWith("javax.persistence.Embeddable").should().haveNameMatching(setter),
                "noMethods().that().areDeclaredInClassesThat().areAnnotatedWith(\"jakarta.persistence.Embeddable\")\n.or().areDeclaredInClassesThat().areAnnotatedWith(\"javax.persistence.Embeddable\")\n.should().haveNameMatching(" + quote(setter) + ")", Set.of(SYNTAX + "noMethods"), null, value, true);
        if (p.patterns.containsKey(DOMAIN)) {
            String[] from = packages(List.of(DOMAIN));
            add("domaine_sans_setters", "Le domaine n'a pas de setter public", "Une méthode comme payer() vérifie les règles métier. Un setter laisse n'importe qui les contourner.",
                noMethods().that().areDeclaredInClassesThat().resideInAnyPackage(from).and().arePublic().should().haveNameMatching(setter),
                "noMethods().that().areDeclaredInClassesThat().resideInAnyPackage(" + list(from) + ").and().arePublic()\n.should().haveNameMatching(" + quote(setter) + ")", Set.of(SYNTAX + "noMethods"), null, c -> p.layer(c) == DOMAIN, hexagonal);
        }
        Predicate<JavaClass> event = c -> c.getSimpleName().endsWith("Event") && ENTITIES.stream().noneMatch(c::isAnnotatedWith);
        if (any(event))
            add("evenements_immuables", "Un événement ne change plus après sa création", "Un événement décrit un fait passé, souvent lu par plusieurs classes. Ses champs doivent être final.",
                classes().that().haveSimpleNameEndingWith("Event").and().areNotAnnotatedWith(ENTITIES.get(0)).and().areNotAnnotatedWith(ENTITIES.get(1)).should().haveOnlyFinalFields(),
                "classes().that().haveSimpleNameEndingWith(\"Event\")\n.and().areNotAnnotatedWith(" + quote(ENTITIES.get(0)) + ")\n.and().areNotAnnotatedWith(" + quote(ENTITIES.get(1)) + ")\n.should().haveOnlyFinalFields()", Set.of(SYNTAX + "classes"), null, event, true);
    }

    private void design() {
        family = SOLID;
        if (any(c -> c.getSimpleName().endsWith("Impl")))
            add("interfaces_plutot_que_impl", "Aucune classe ne dépend d'une implémentation « Impl »", "Dépendre de l'interface permet de changer l'implémentation, ou de la remplacer dans un test.",
                noClasses().should().dependOnClassesThat().haveSimpleNameEndingWith("Impl"), "noClasses().should().dependOnClassesThat().haveSimpleNameEndingWith(\"Impl\")", Set.of(SYNTAX + "noClasses"), null, c -> true, true);
        List<String> beans = Stream.of("Service", "Component", "Repository", "Controller").map(s -> "org.springframework.stereotype." + s).collect(Collectors.toCollection(ArrayList::new));
        beans.add(REST);
        if (any(c -> beans.stream().anyMatch(c::isAnnotatedWith))) {
            var that = classes().that().areAnnotatedWith(beans.get(0));
            StringBuilder code = new StringBuilder("classes().that().areAnnotatedWith(" + quote(beans.get(0)) + ")");
            for (String b : beans.subList(1, beans.size())) { that = that.or().areAnnotatedWith(b); code.append("\n.or().areAnnotatedWith(").append(quote(b)).append(")"); }
            limit("dependances_injectees", "Au plus 7 dépendances injectées par classe", "Une classe qui a besoin de beaucoup d'autres fait souvent plusieurs métiers à la fois.", 7, "dépendances injectées", that, code.toString(),
                type -> type.getConstructors().stream().mapToInt(c -> c.getRawParameterTypes().size()).max().orElse(0) + (int) type.getFields().stream().filter(f -> f.isAnnotatedWith("org.springframework.beans.factory.annotation.Autowired")).count(),
                "type.getConstructors().stream().mapToInt(c -> c.getRawParameterTypes().size()).max().orElse(0)\n    + (int) type.getFields().stream().filter(f -> f.isAnnotatedWith(\"org.springframework.beans.factory.annotation.Autowired\")).count()", c -> beans.stream().anyMatch(c::isAnnotatedWith));
        }
        Predicate<JavaClass> api = c -> c.isInterface() && !c.isAnnotation();
        if (any(api))
            limit("interfaces_courtes", "Au plus 10 méthodes par interface", "Une petite interface n'oblige personne à dépendre de méthodes inutiles.", 10, "méthodes", classes().that().areInterfaces().and().areNotAnnotations(), "classes().that().areInterfaces().and().areNotAnnotations()",
                type -> type.getMethods().size(), "type.getMethods().size()", api);
    }

    private void cleanCode() {
        family = CLEAN_CODE;
        add("champs_publics_final", "Aucun champ public modifiable", "Un champ public modifiable peut être changé de partout, sans aucun contrôle.", noFields().that().areNotFinal().should().bePublic(), "noFields().that().areNotFinal().should().bePublic()", Set.of(SYNTAX + "noFields"), null, c -> true, true);
        String dates = "java.util.(Date|Calendar|GregorianCalendar)|java.text.SimpleDateFormat";
        add("dates_modernes", "Les dates utilisent java.time", "Date et Calendar sont modifiables et gèrent mal les fuseaux horaires. java.time corrige les deux.", noClasses().should().dependOnClassesThat().haveNameMatching(dates), "noClasses().should().dependOnClassesThat().haveNameMatching(" + quote(dates) + ")", Set.of(SYNTAX + "noClasses"), null, c -> true, true);
        Predicate<JavaClass> logger = c -> c.getFields().stream().anyMatch(f -> f.getRawType().getName().equals("org.slf4j.Logger"));
        if (any(logger))
            add("loggers_prives", "Un logger est privé, statique et final", "Chaque classe garde son propre logger : le journal indique alors la bonne source.", fields().that().haveRawType("org.slf4j.Logger").should().bePrivate().andShould().beStatic().andShould().beFinal(),
                "fields().that().haveRawType(\"org.slf4j.Logger\")\n.should().bePrivate().andShould().beStatic().andShould().beFinal()", Set.of(SYNTAX + "fields"), null, logger, true);
        limit("peu_de_parametres", "Au plus 5 paramètres par méthode", "Au-delà, on confond facilement l'ordre des valeurs. Un objet ou un record regroupe celles qui vont ensemble.", 5, "paramètres", classes(), "classes()",
            type -> type.getMethods().stream().filter(m -> !m.getModifiers().contains(JavaModifier.SYNTHETIC)).mapToInt(m -> m.getRawParameterTypes().size()).max().orElse(0),
            "type.getMethods().stream().filter(m -> !m.getModifiers().contains(JavaModifier.SYNTHETIC)).mapToInt(m -> m.getRawParameterTypes().size()).max().orElse(0)", c -> true);
        String[] tools = {"org.junit..", "org.mockito..", "org.assertj.."};
        family = CLEAN_CODE;
        add("production_sans_outils_de_test", "Le code de production n'utilise pas les outils de test", "JUnit ou Mockito se retrouveraient dans l'application livrée.", noClasses().should().dependOnClassesThat().resideInAnyPackage(tools), "noClasses().should().dependOnClassesThat().resideInAnyPackage(" + list(tools) + ")", Set.of(SYNTAX + "noClasses"), null, c -> true, true);
        family = KISS;
        String base = p.base;
        limit("peu_de_liens", "Au plus 20 classes du projet utilisées par classe", "Une classe liée à tout le projet change tout le temps et se comprend difficilement.", 20, "classes utilisées", classes(), "classes()",
            type -> (int) type.getDirectDependenciesFromSelf().stream().map(d -> d.getTargetClass().getBaseComponentType()).filter(t -> !t.equals(type) && t.getPackageName().startsWith(base)).distinct().count(),
            "(int) type.getDirectDependenciesFromSelf().stream().map(d -> d.getTargetClass().getBaseComponentType())\n    .filter(t -> !t.equals(type) && t.getPackageName().startsWith(" + quote(base) + ")).distinct().count()", c -> true);
        limit("classes_courtes", "Au plus 30 méthodes par classe", "Une longue classe cache souvent plusieurs rôles. Les getters et les setters ne comptent pas.", 30, "méthodes", classes(), "classes()",
            type -> (int) type.getMethods().stream().filter(m -> !m.getModifiers().contains(JavaModifier.SYNTHETIC) && !m.getName().matches("(get|is|set)[A-Z].*")).count(),
            "(int) type.getMethods().stream()\n    .filter(m -> !m.getModifiers().contains(JavaModifier.SYNTHETIC) && !m.getName().matches(\"(get|is|set)[A-Z].*\")).count()", c -> true);
        limit("heritage_court", "Au plus 2 classes parentes du projet", "Avec un héritage profond, il faut lire tous les parents pour comprendre un enfant.", 2, "classes parentes", classes(), "classes()",
            type -> (int) type.getAllRawSuperclasses().stream().filter(t -> t.getPackageName().startsWith(base)).count(), "(int) type.getAllRawSuperclasses().stream().filter(t -> t.getPackageName().startsWith(" + quote(base) + ")).count()", c -> true);
    }

    private void tests() {
        family = TESTS;
        String service = "org.springframework.stereotype.Service", junit = "org.junit.jupiter.api.Test", names = ".*(Test|Tests|TestCase|IT|ITCase|Spec)";
        if (p.withTests.stream().anyMatch(c -> c.isAnnotatedWith(service)))
            add("services_testes", "Chaque service est utilisé par un test", "Les services portent le métier : c'est là qu'un test manquant coûte le plus cher.", classes().that().areAnnotatedWith(service).should(Conditions.tested()), "classes().that().areAnnotatedWith(" + quote(service) + ")\n.should(ETRE_UTILISE_PAR_UN_TEST)",
                imports("classes", "core.domain.JavaClass"), Conditions.TESTED, c -> c.isAnnotatedWith(service), true);
        Predicate<JavaClass> test = c -> c.isTopLevelClass() && c.getMethods().stream().anyMatch(m -> m.isAnnotatedWith(junit));
        if (p.withTests.stream().anyMatch(test))
            add("tests_bien_nommes", "Une classe de test porte un nom reconnu par le build", "Maven ignore en silence une classe de test dont le nom ne finit pas par Test, Tests ou IT : elle n'est jamais lancée.",
                classes().that().areTopLevelClasses().and().containAnyMethodsThat(com.tngtech.archunit.core.domain.properties.CanBeAnnotated.Predicates.annotatedWith(junit)).should().haveNameMatching(names),
                "classes().that().areTopLevelClasses().and().containAnyMethodsThat(annotatedWith(" + quote(junit) + "))\n.should().haveNameMatching(" + quote(names) + ")", Set.of(SYNTAX + "classes", "static com.tngtech.archunit.core.domain.properties.CanBeAnnotated.Predicates.annotatedWith"), null, test, true);
        add("tests_meme_package", "Un test est dans le même package que sa classe", "On le trouve tout de suite, et il peut appeler les méthodes du package.", GeneralCodingRules.testClassesShouldResideInTheSamePackageAsImplementation(), "GeneralCodingRules.testClassesShouldResideInTheSamePackageAsImplementation()",
            Set.of("com.tngtech.archunit.library.GeneralCodingRules"), null, c -> c.getSimpleName().endsWith("Test"), true);
        String disabled = "org.junit.jupiter.api.Disabled";
        add("tests_desactives", "Aucun test désactivé", "Un test désactivé ne protège plus rien, et on oublie vite de le réactiver.", noMethods().should().beAnnotatedWith(disabled), "noMethods().should().beAnnotatedWith(" + quote(disabled) + ")", Set.of(SYNTAX + "noMethods"), null, test, true);
        out.get(out.size() - 1).signal = true;
    }

    private void limit(String id, String title, String why, int max, String unit, com.tngtech.archunit.lang.syntax.elements.GivenClasses given, String code, java.util.function.ToIntFunction<JavaClass> measure, String source, Predicate<JavaClass> subjects) {
        limit(id, title, why, max, unit, given.should(Conditions.atMost(max, unit, measure)), code, measure, source, subjects);
    }

    private void limit(String id, String title, String why, int max, String unit, com.tngtech.archunit.lang.syntax.elements.GivenClassesConjunction given, String code, java.util.function.ToIntFunction<JavaClass> measure, String source, Predicate<JavaClass> subjects) {
        limit(id, title, why, max, unit, given.should(Conditions.atMost(max, unit, measure)), code, measure, source, subjects);
    }

    private void limit(String id, String title, String why, int max, String unit, ArchRule rule, String code, java.util.function.ToIntFunction<JavaClass> measure, String source, Predicate<JavaClass> subjects) {
        Set<String> imports = imports("classes", "core.domain.JavaClass");
        imports.add("java.util.function.ToIntFunction");
        if (source.contains("JavaModifier")) imports.add("com.tngtech.archunit.core.domain.JavaModifier");
        add(id, title, why, rule, code + "\n.should(auPlus(" + max + ", " + quote(unit) + ", type ->\n    " + source + "))", imports, Conditions.AT_MOST, subjects, true);
        Rule r = out.get(out.size() - 1);
        r.signal = true;
        r.limit = max;
        r.unit = unit;
        p.classes.stream().filter(subjects).sorted(Comparator.<JavaClass>comparingInt(c -> -measure.applyAsInt(c)).thenComparing(JavaClass::getName)).limit(6).forEach(c -> r.highest.put(c.getName(), measure.applyAsInt(c)));
    }

    private void forbid(String id, List<Layer> from, List<Layer> to, String title, String why) {
        String[] a = packages(from), b = packages(to);
        if (a.length == 0 || b.length == 0) return;
        add(id, title, why, noClasses().that().resideInAnyPackage(a).should().dependOnClassesThat().resideInAnyPackage(b),
            "noClasses().that().resideInAnyPackage(" + list(a) + ")\n.should().dependOnClassesThat().resideInAnyPackage(" + list(b) + ")", Set.of(SYNTAX + "noClasses"), null, c -> p.layer(c) != null && from.contains(p.layer(c)), true);
        for (Layer f : from) for (Layer t : to) if (p.patterns.containsKey(t)) out.get(out.size() - 1).forbidden.add(List.of(f.name(), t.name()));
    }

    private void general(String id, String title, String why, String constant, ArchRule rule) {
        add(id, title, why, rule, "GeneralCodingRules." + constant, Set.of("com.tngtech.archunit.library.GeneralCodingRules"), null, c -> true, true);
    }

    private void add(String id, String title, String why, ArchRule rule, String code, Set<String> imports, String helper, Predicate<JavaClass> subjects, boolean fits) {
        boolean onTests = family.equals(TESTS);
        JavaClasses classes = onTests ? p.withTests : p.classes;
        Rule r = new Rule(id, title, why, rule, code, imports, helper, classes.stream().filter(subjects).count(), fits, classes);
        r.family = family;
        r.onTests = onTests;
        out.add(r);
    }

    private boolean any(Predicate<JavaClass> test) { return p.classes.stream().anyMatch(test); }

    private String[] packages(List<Layer> layers) { return layers.stream().flatMap(l -> p.patterns.getOrDefault(l, List.of()).stream()).toArray(String[]::new); }

    private static Set<String> imports(String syntax, String... more) {
        Set<String> s = new TreeSet<>(List.of(SYNTAX + syntax, "com.tngtech.archunit.lang.ArchCondition", "com.tngtech.archunit.lang.ConditionEvents", "com.tngtech.archunit.lang.SimpleConditionEvent"));
        for (String m : more) s.add("com.tngtech.archunit." + m);
        if (syntax.equals("methods")) s.add("java.util.stream.Stream");
        return s;
    }

    static String quote(String s) { return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r") + "\""; }
    private static String list(String[] s) { return Arrays.stream(s).map(Rules::quote).collect(Collectors.joining(", ")); }
}
