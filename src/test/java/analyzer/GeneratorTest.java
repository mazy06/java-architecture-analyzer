package analyzer;

import static org.junit.jupiter.api.Assertions.*;

import com.tngtech.archunit.lang.ArchRule;
import java.io.*;
import java.lang.reflect.Field;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

class GeneratorTest {
    private static final String[][] STUBS = {
        {"org.springframework.web.bind.annotation", "RestController"}, {"org.springframework.stereotype", "Service"}, {"org.springframework.stereotype", "Repository"},
        {"org.springframework.beans.factory.annotation", "Autowired"}, {"org.springframework.transaction.annotation", "Transactional"}, {"jakarta.persistence", "Entity"}, {"jakarta.persistence", "Embeddable"}};

    @TempDir Path dir;
    private Path stubs, shopClasses;

    @BeforeEach void stubs() throws IOException {
        stubs = dir.resolve("stubs");
        Map<String, String> sources = new HashMap<>();
        for (String[] s : STUBS) sources.put(s[0] + "." + s[1], "@java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME) public @interface " + s[1] + " {}");
        compile(sources, stubs);
    }

    private void compile(Map<String, String> sources, Path out) throws IOException {
        Path src = Files.createTempDirectory(dir, "src");
        List<String> args = new ArrayList<>(List.of("-proc:none", "-encoding", "UTF-8", "-d", Files.createDirectories(out).toString(), "-cp", (shopClasses == null ? "" : shopClasses + File.pathSeparator) + stubs + File.pathSeparator + out + File.pathSeparator + System.getProperty("java.class.path")));
        for (var e : sources.entrySet()) {
            int dot = e.getKey().lastIndexOf('.');
            Path f = src.resolve(e.getKey().replace('.', '/') + ".java");
            Files.createDirectories(f.getParent());
            Files.writeString(f, (e.getValue().startsWith("package ") ? "" : "package " + e.getKey().substring(0, dot) + "; ") + e.getValue());
            args.add(f.toString());
        }
        ByteArrayOutputStream errors = new ByteArrayOutputStream();
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, errors, args.toArray(String[]::new)), () -> errors.toString(StandardCharsets.UTF_8));
    }

    /** sources: name, body, name, body… */
    private Project project(String... sources) throws IOException {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < sources.length; i += 2) m.put(sources[i], sources[i + 1]);
        Path root = Files.createTempDirectory(dir, "project");
        compile(m, root.resolve("target/classes"));
        return new Project(root, null, null);
    }

    private Path shop() throws IOException {
        Path root = dir.resolve("boutique");
        shopClasses = root.resolve("target/classes");
        for (String kind : List.of("main", "test")) {
            Path src = Path.of("examples/boutique/src", kind, "java");
            Map<String, String> m = new TreeMap<>();
            try (Stream<Path> files = Files.walk(src)) {
                for (Path f : files.filter(f -> f.toString().endsWith(".java")).toList()) m.put(src.relativize(f).toString().replace(".java", "").replace(File.separatorChar, '.'), Files.readString(f));
            }
            compile(m, root.resolve(kind.equals("main") ? "target/classes" : "target/test-classes"));
        }
        return root;
    }

    private static Map<String, Integer> counts(List<Rule> rules) { return rules.stream().collect(Collectors.toMap(r -> r.id, r -> r.violations, (a, b) -> a, LinkedHashMap::new)); }
    private static Rule rule(Project p, String id) { return Rules.of(p).stream().filter(r -> r.id.equals(id)).findFirst().orElseThrow(() -> new AssertionError(id)); }

    /** The promise of the tool: the generated test compiles and finds what the report shows. */
    private void sameResults(Project p, Path classes) throws Exception {
        List<Rule> rules = Rules.of(p);
        Path out = Files.createTempDirectory(dir, "test");
        compile(Map.of((p.base.isEmpty() ? "x" : p.base) + ".ArchitectureTest", TestSource.of(p.base, rules, false)), out);
        compile(Map.of((p.base.isEmpty() ? "x" : p.base) + ".ArchitectureTest", TestSource.of(p.base, rules, true)), Files.createTempDirectory(dir, "frozen"));
        try (URLClassLoader loader = new URLClassLoader(new URL[] {out.toUri().toURL(), classes.toUri().toURL(), stubs.toUri().toURL()}, getClass().getClassLoader())) {
            Map<String, Integer> found = new LinkedHashMap<>();
            for (Rule r : rules) {
                Field f = loader.loadClass(p.base + (r.onTests ? ".TestingRulesTest" : ".ArchitectureTest")).getDeclaredField(r.id);
                f.setAccessible(true);
                found.put(r.id, ((ArchRule) f.get(null)).evaluate(r.onTests ? p.withTests : p.classes).getFailureReport().getDetails().size());
            }
            assertEquals(counts(rules), found);
        }
    }

    @Test void theGeneratedTestFindsTheSameViolations() throws Exception {
        Path root = shop();
        Project p = new Project(root, null, null);
        assertEquals("com.exemple.boutique", p.base);
        assertEquals(Project.Style.FEATURE, p.style);
        Map<String, Integer> found = counts(Rules.of(p));
        assertEquals(2, found.get("controllers_sans_repositories"));
        assertEquals(1, found.get("aucun_cycle"));
        assertEquals(1, found.get("api_sans_entites"));
        assertEquals(3, found.get("repositories_prives_au_module"));
        assertEquals(0, found.get("domaine_independant"));
        assertEquals(1, found.get("objets_valeur_immuables"));
        assertEquals(1, found.get("tests_bien_nommes"));
        assertEquals(4, found.get("services_testes"));
        assertFalse(rule(p, "domaine_sans_framework").suggested());
        sameResults(p, root.resolve("target/classes"));
    }

    @Test void readsAHexagonalProject() throws Exception {
        Project p = project("com.acme.domain.Order", "public class Order {}", "com.acme.application.Pay", "public class Pay { com.acme.domain.Order o; com.acme.infrastructure.Db db; }",
            "com.acme.infrastructure.Db", "public class Db { com.acme.domain.Order o; }");
        assertEquals(Project.Style.HEXAGONAL, p.style);
        assertTrue(rule(p, "domaine_sans_framework").suggested());
        assertEquals(1, rule(p, "application_sans_infrastructure").violations);
        assertEquals(List.of(List.of("com.acme.application.Pay", "com.acme.infrastructure.Db")), List.copyOf(rule(p, "application_sans_infrastructure").links.keySet()));
    }

    @Test void aLayerNameInsideAnotherLayerDoesNotMixThem() throws Exception {
        Project p = project("com.acme.web.model.Form", "public class Form {}", "com.acme.web.Page", "public class Page { com.acme.web.model.Form f; }", "com.acme.model.Item", "public class Item {}", "com.acme.service.Items", "public class Items { com.acme.model.Item i; }");
        assertEquals(Project.Style.LAYERED, p.style);
        assertEquals(List.of("com.acme.model.."), p.patterns.get(Project.Layer.DOMAIN));
        assertEquals(0, rule(p, "domaine_independant").violations);
        assertEquals(1, rule(p, "domaine_independant").subjects);
    }

    @Test void signalsShowTheirLimitButStayOutOfTheTest() throws Exception {
        Project p = project("com.acme.a.Big", "public class Big { public void six(int a, int b, int c, int d, int e, int f) {} }", "com.acme.b.Small", "public class Small extends com.acme.a.Big {}");
        Rule r = rule(p, "peu_de_parametres");
        assertEquals(1, r.violations);
        assertEquals(Map.of("com.acme.a.Big", 6, "com.acme.b.Small", 0), r.highest);
        assertFalse(r.suggested());
        assertEquals(0, rule(p, "heritage_court").violations);
        assertTrue(Rules.of(p).stream().noneMatch(x -> x.family.equals(Rules.TESTS)));
    }

    @Test void findsEveryCycleOnce() throws Exception {
        Project p = project("com.acme.a.A", "public class A { com.acme.b.B b; }", "com.acme.b.B", "public class B { com.acme.c.C c; com.acme.a.A a; }", "com.acme.c.C", "public class C { com.acme.a.A a; }", "com.acme.d.D", "public class D { com.acme.a.A a; }");
        Graph g = new Graph(p.classes, c -> p.module(c).isEmpty() ? null : p.module(c));
        assertEquals(List.of(List.of("a", "b"), List.of("a", "b", "c")), g.cycles());
        assertEquals(2, rule(p, "aucun_cycle").violations);
    }

    @Test void entitiesAreFoundInsideGenerics() throws Exception {
        Project p = project("com.acme.web.Api", "@org.springframework.web.bind.annotation.RestController public class Api { public java.util.Map<String, java.util.List<com.acme.model.E>> all() { return null; } public String name(com.acme.model.E e) { return null; } private com.acme.model.E hidden() { return null; } }",
            "com.acme.model.E", "@jakarta.persistence.Entity public class E {}");
        assertEquals(2, rule(p, "api_sans_entites").violations);
    }

    @Test void writesTheTestOnlyOnce() throws Exception {
        Path root = shop(), java = dir.resolve("out/src/test/java"), html = dir.resolve("out.html");
        String[] args = {root.toString(), "--test", java.toString(), "--output", html.toString()};
        assertEquals(0, run(args));
        assertTrue(Files.readString(java.resolve("com/exemple/boutique/ArchitectureTest.java")).contains("freeze(classes().should("));
        assertTrue(Files.exists(dir.resolve("out/src/test/resources/archunit.properties")));
        assertFalse(Files.readString(html).contains("{{data}}"));
        assertEquals(2, run(args));
    }

    @Test void comparesWithAnOlderReport() throws Exception {
        String api = "@org.springframework.web.bind.annotation.RestController public class %s { com.acme.repository.Stock s; }", stock = "@org.springframework.stereotype.Repository public class Stock {}";
        Path before = project("com.acme.web.AController", api.formatted("AController"), "com.acme.web.BController", api.formatted("BController"), "com.acme.repository.Stock", stock, "com.acme.service.S", "public class S {}").root;
        Path after = project("com.acme.web.AController", api.formatted("AController"), "com.acme.web.CController", "public class CController {}", "com.acme.repository.Stock", stock, "com.acme.service.S", "public class S { com.acme.web.AController a; }").root;
        Path html = dir.resolve("rapport.html"), newer = dir.resolve("plus-tard.html");
        assertEquals(0, run(before.toString(), "--output", html.toString()));
        Snapshot old = Snapshot.read(html);
        assertEquals(Set.of("com.acme.web.AController", "com.acme.web.BController"), old.rules.get("controllers_sans_repositories").offenders());
        assertEquals(1, run(after.toString(), "--output", newer.toString(), "--compare", html.toString(), "--no-regression"), "un service utilise le web : c'est nouveau");
        assertTrue(Files.readString(newer).contains("\"linksAdded\":[\"service → web\"]"));
        Map<String, Snapshot.Change> changes = Snapshot.read(newer).since(old).stream().collect(Collectors.toMap(Snapshot.Change::id, c -> c));
        assertEquals(List.of("com.acme.web.BController"), changes.get("controllers_sans_repositories").fixed());
        assertEquals(List.of("com.acme.service.S"), changes.get("services_sans_web").added());
        assertEquals(0, run(after.toString(), "--output", newer.toString(), "--compare", newer.toString(), "--no-regression"), "même projet : rien ne change");
        assertEquals(2, run(after.toString(), "--compare", Files.writeString(dir.resolve("autre.html"), "<html>").toString()));
    }

    @Test void explainsWhatIsMissing() throws Exception {
        Path empty = Files.createDirectories(dir.resolve("empty/src"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> new Project(empty.getParent(), null, null)).getMessage().contains("mvn compile"));
        assertEquals(2, run(dir.resolve("nowhere").toString()));
        assertEquals(2, run("--style", "ronde"));
    }

    @Test void aPackageNameCannotInjectCode() throws Exception {
        Path root = project("com.acme.good.A", "public class A {}", "com.acme.good.B", "public class B {}", "com.acme.evil.service.C", "public class C {}").root;
        Path c = root.resolve("target/classes/com/acme/evil/service/C.class");
        // A compiler refuses such a name, a hand-made class file does not.
        Files.write(c, new String(Files.readAllBytes(c), StandardCharsets.ISO_8859_1).replace("com/acme/evil/", "com/acme/e\"<l/").getBytes(StandardCharsets.ISO_8859_1));
        Project p = new Project(root, "com.acme", null);
        assertEquals(2, p.classes.size());
        assertEquals(1, p.ignored);
        assertThrows(IllegalArgumentException.class, () -> new Project(root, "com.acme\"; }", null));
        assertEquals("\"a\\\"\\\\\"", Rules.quote("a\"\\"));
    }

    @Test void theReportCannotBeBrokenByItsData() { assertEquals("{\"a\":[\"\\\"\\\\\\u000a\",1,true]}", Report.json(Map.of("a", List.of("\"\\\n", 1, true)))); }

    private static int run(String... args) { PrintStream none = new PrintStream(OutputStream.nullOutputStream()); return Main.run(args, none, none); }
}
