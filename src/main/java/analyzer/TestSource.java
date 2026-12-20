package analyzer;

import java.util.*;
import java.util.stream.Collectors;

/** Source of the generated test. The report builds the same text in the browser from the same parts. */
final class TestSource {
    static final String VERSION = "1.4.1";
    static final String PROPERTIES = "# Les erreurs déjà présentes sont enregistrées dans archunit_store, à ajouter à Git.\nfreeze.store.default.allowStoreCreation=true\n";
    static final List<String> IMPORTS = List.of("com.tngtech.archunit.core.importer.ImportOption", "com.tngtech.archunit.junit.AnalyzeClasses", "com.tngtech.archunit.junit.ArchTest", "com.tngtech.archunit.lang.ArchRule");
    static final String FREEZE = "static com.tngtech.archunit.library.freeze.FreezingArchRule.freeze";

    private TestSource() {}

    static String field(Rule r, boolean freeze) {
        String code = r.code.replace("\n", "\n            ") + "\n            .as(" + Rules.quote(r.title) + ")" + (r.code.contains("resideInAnyPackage(") ? "" : "\n            .allowEmptyShould(true)");
        return "    @ArchTest\n    static final ArchRule " + r.id + " =\n        " + (freeze ? "freeze(" + code + ")" : code) + ";\n";
    }

    static String helper(Rule r) { return r.helper == null ? "" : r.helper.stripTrailing().stripIndent().indent(4); }

    /** @param freeze puts today's violations aside for the rules that have some */
    static String of(String base, List<Rule> rules, boolean freeze) {
        Set<String> imports = new TreeSet<>(IMPORTS);
        rules.forEach(r -> imports.addAll(r.imports));
        if (freeze && rules.stream().anyMatch(r -> r.violations > 0)) imports.add(FREEZE);
        String statics = imports.stream().filter(i -> i.startsWith("static ")).map(i -> "import " + i + ";\n").collect(Collectors.joining()), others = imports.stream().filter(i -> !i.startsWith("static ")).map(i -> "import " + i + ";\n").collect(Collectors.joining());
        List<Rule> main = rules.stream().filter(r -> !r.onTests).toList(), tests = rules.stream().filter(r -> r.onTests).toList();
        // Conditions come first: a static field must exist before the rule that uses it.
        return (base.isEmpty() ? "" : "package " + base + ";\n\n") + statics + "\n" + others + type(main, freeze, "@AnalyzeClasses(packages = \"" + base + "\", importOptions = ImportOption.DoNotIncludeTests.class)\nclass ArchitectureTest")
            + type(tests, freeze, "/** Ces règles lisent aussi les tests. */\n@AnalyzeClasses(packages = \"" + base + "\")\nclass TestingRulesTest");
    }

    private static String type(List<Rule> rules, boolean freeze, String header) {
        if (rules.isEmpty()) return "";
        return "\n" + header + " {\n" + rules.stream().map(TestSource::helper).filter(h -> !h.isEmpty()).distinct().map(h -> h + "\n").collect(Collectors.joining())
            + rules.stream().map(r -> field(r, freeze && r.violations > 0)).collect(Collectors.joining("\n")) + "}\n";
    }
}
