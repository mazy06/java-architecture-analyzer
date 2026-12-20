package analyzer;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.*;
import com.tngtech.archunit.lang.*;
import java.util.Collection;

/** Conditions that ArchUnit does not provide. Generated tests get a copy of their source: keep both the same. */
final class Conditions {
    private Conditions() {}

    static final String NO_ENTITY = """
            /** Regarde aussi les types génériques : List<Commande>, ResponseEntity<Commande>… */
            private static final ArchCondition<JavaMethod> NE_PAS_EXPOSER_D_ENTITE = new ArchCondition<>("ne pas exposer d'entité JPA") {
                @Override
                public void check(JavaMethod method, ConditionEvents events) {
                    Stream.concat(Stream.of(method.getReturnType()), method.getParameterTypes().stream())
                        .flatMap(type -> type.getAllInvolvedRawTypes().stream())
                        .filter(type -> type.isAnnotatedWith("jakarta.persistence.Entity") || type.isAnnotatedWith("javax.persistence.Entity"))
                        .distinct()
                        .forEach(type -> events.add(SimpleConditionEvent.violated(method, method.getFullName() + " expose l'entité " + type.getName())));
                }
            };
        """;

    static final String AT_MOST = """
            /** Les messages ne donnent pas la valeur : une classe mise de côté peut s'améliorer sans être signalée. */
            private static ArchCondition<JavaClass> auPlus(int limite, String unite, ToIntFunction<JavaClass> mesure) {
                return new ArchCondition<>("avoir au plus " + limite + " " + unite) {
                    @Override
                    public void check(JavaClass type, ConditionEvents events) {
                        if (mesure.applyAsInt(type) > limite) {
                            events.add(SimpleConditionEvent.violated(type, type.getName() + " dépasse " + limite + " " + unite));
                        }
                    }
                };
            }
        """;

    static ArchCondition<JavaClass> atMost(int limit, String unit, java.util.function.ToIntFunction<JavaClass> measure) {
        return new ArchCondition<>("avoir au plus " + limit + " " + unit) {
            @Override public void check(JavaClass type, ConditionEvents events) {
                if (measure.applyAsInt(type) > limit) events.add(SimpleConditionEvent.violated(type, type.getName() + " dépasse " + limit + " " + unit));
            }
        };
    }

    static final String TEST_NAME = ".*(Test|Tests|TestCase|IT|ITCase|Spec)(\\$.*)?";

    static final String TESTED = """
            private static final ArchCondition<JavaClass> ETRE_UTILISE_PAR_UN_TEST = new ArchCondition<>("être utilisé par un test") {
                @Override
                public void check(JavaClass type, ConditionEvents events) {
                    if (type.getDirectDependenciesToSelf().stream().noneMatch(d -> d.getOriginClass().getName().matches("%NAME%"))) {
                        events.add(SimpleConditionEvent.violated(type, type.getName() + " n'est utilisé par aucun test"));
                    }
                }
            };
        """.replace("%NAME%", TEST_NAME.replace("\\", "\\\\"));

    static ArchCondition<JavaClass> tested() {
        return new ArchCondition<>("être utilisé par un test") {
            @Override public void check(JavaClass type, ConditionEvents events) {
                if (type.getDirectDependenciesToSelf().stream().noneMatch(d -> d.getOriginClass().getName().matches(TEST_NAME))) events.add(SimpleConditionEvent.violated(type, type.getName() + " n'est utilisé par aucun test"));
            }
        };
    }

    static ArchCondition<JavaMethod> noEntity() {
        return new ArchCondition<>("ne pas exposer d'entité JPA") {
            @Override public void check(JavaMethod method, ConditionEvents events) {
                java.util.stream.Stream.concat(java.util.stream.Stream.of(method.getReturnType()), method.getParameterTypes().stream())
                    .flatMap(type -> type.getAllInvolvedRawTypes().stream())
                    .filter(type -> type.isAnnotatedWith("jakarta.persistence.Entity") || type.isAnnotatedWith("javax.persistence.Entity"))
                    .distinct()
                    .forEach(type -> events.add(SimpleConditionEvent.violated(method, method.getFullName() + " expose l'entité " + type.getName())));
            }
        };
    }

    static String ownRepositories(String base, String patterns, Collection<String> modules) {
        return """
                /** Modules qui ont leurs propres repositories. Le module d'une classe est le premier package après %BASE%. */
                private static final Set<String> MODULES = Set.of(%MODULES%);

                private static final ArchCondition<JavaClass> UTILISER_SES_PROPRES_REPOSITORIES = new ArchCondition<>("utiliser seulement les repositories de leur module") {
                    private final DescribedPredicate<JavaClass> repositories = JavaClass.Predicates.resideInAnyPackage(%PATTERNS%);

                    @Override
                    public void check(JavaClass origin, ConditionEvents events) {
                        for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                            JavaClass target = dependency.getTargetClass();
                            if (repositories.test(target) && MODULES.contains(module(origin)) && MODULES.contains(module(target)) && !module(origin).equals(module(target))) {
                                events.add(SimpleConditionEvent.violated(dependency, dependency.getDescription()));
                            }
                        }
                    }

                    private String module(JavaClass type) {
                        return type.getPackageName().substring(Math.min(%LENGTH%, type.getPackageName().length())).split("\\\\.")[0];
                    }
                };
            """.replace("%BASE%", base.isEmpty() ? "la racine" : base).replace("%PATTERNS%", patterns).replace("%MODULES%", modules.stream().map(Rules::quote).collect(java.util.stream.Collectors.joining(", "))).replace("%LENGTH%", String.valueOf(base.isEmpty() ? 0 : base.length() + 1));
    }

    static ArchCondition<JavaClass> ownRepositories(Project p, DescribedPredicate<JavaClass> repositories) {
        java.util.Set<String> modules = p.modulesWithRepositories();
        return new ArchCondition<>("utiliser seulement les repositories de leur module") {
            @Override public void check(JavaClass origin, ConditionEvents events) {
                for (Dependency d : origin.getDirectDependenciesFromSelf())
                    if (repositories.test(d.getTargetClass()) && modules.contains(p.module(origin)) && modules.contains(p.module(d.getTargetClass())) && !p.module(origin).equals(p.module(d.getTargetClass()))) events.add(SimpleConditionEvent.violated(d, d.getDescription()));
            }
        };
    }
}
