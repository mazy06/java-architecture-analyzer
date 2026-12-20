package analyzer;

import com.tngtech.archunit.core.domain.*;
import com.tngtech.archunit.core.importer.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;

/** Compiled classes of a project, its root package and the layer of each class. */
final class Project {
    enum Layer {
        WEB("Web", "controller", "controllers", "web", "rest", "resource", "resources", "endpoint", "endpoints"),
        APPLICATION("Application", "application", "usecase", "usecases"),
        SERVICE("Services", "service", "services"),
        PERSISTENCE("Données", "repository", "repositories", "dao", "daos", "persistence"),
        DOMAIN("Domaine", "domain", "model", "models", "entity", "entities"),
        INFRASTRUCTURE("Infrastructure", "infrastructure", "infra", "adapter", "adapters");

        final Set<String> names;
        final String label;
        Layer(String label, String... names) { this.label = label; this.names = Set.of(names); }

        static Layer of(String segment) { return Arrays.stream(values()).filter(l -> l.names.contains(segment)).findFirst().orElse(null); }
    }

    enum Style {
        LAYERED("en couches"), HEXAGONAL("hexagonale"), FEATURE("par fonctionnalité"), MODULES("par modules, sans couches reconnues");

        final String label;
        Style(String label) { this.label = label; }
    }

    private Set<String> owners;
    final JavaClasses classes;
    /** The same classes with the tests, or null when the tests are not compiled. */
    final JavaClasses withTests;
    final Path root;
    final String base;
    final Style style;
    /** Classes outside the root package: they are not analysed. */
    final int ignored;
    /** Package patterns of each layer, as ArchUnit understands them. */
    final Map<Layer, List<String>> patterns = new EnumMap<>(Layer.class);

    /** Package names end up in the generated test. A JAR can hold any name, so others are left out. */
    private static final String NAME = "([\\p{L}_$][\\p{L}\\p{N}_$]*(\\.[\\p{L}_$][\\p{L}\\p{N}_$]*)*)?";

    Project(Path root, String base, Style style) throws IOException {
        this.root = root;
        List<Path> places = places(root, "main"), tests = places(root, "test");
        if (places.isEmpty()) throw new IllegalArgumentException("Aucune classe compilée dans " + root + ". Compile d'abord le projet : mvn compile ou gradle classes");
        JavaClasses all = new ClassFileImporter().withImportOption(new ImportOption.DoNotIncludeTests()).importPaths(places.stream().filter(Files::isDirectory).toList());
        if (Files.isRegularFile(places.get(0))) try (java.util.jar.JarFile jar = new java.util.jar.JarFile(places.get(0).toFile())) { all = new ClassFileImporter().withImportOption(new ImportOption.DoNotIncludeTests()).importJar(jar); }
        this.base = base != null ? base : commonPackage(all);
        if (!this.base.matches(NAME)) throw new IllegalArgumentException("Nom de package invalide : " + this.base);
        String prefix = this.base.isEmpty() ? "" : this.base + ".";
        var ours = new com.tngtech.archunit.base.DescribedPredicate<JavaClass>("project classes") {
            @Override public boolean test(JavaClass c) { return (c.getPackageName().equals(Project.this.base) || c.getPackageName().startsWith(prefix)) && c.getPackageName().matches(NAME); }
        };
        classes = all.that(ours);
        withTests = tests.isEmpty() ? null : new ClassFileImporter().importPaths(Stream.concat(places.stream(), tests.stream()).toList()).that(ours);
        if (classes.isEmpty()) throw new IllegalArgumentException("Aucune classe dans le package " + this.base);
        ignored = all.size() - classes.size();
        findPatterns();
        this.style = style != null ? style : findStyle();
    }

    /** Output folders of every Maven or Gradle module, or the path itself when it holds classes. */
    static List<Path> places(Path root, String kind) throws IOException {
        if (Files.isRegularFile(root)) return kind.equals("main") ? List.of(root) : List.of();
        if (!Files.isDirectory(root)) throw new NoSuchFileException(root.toString());
        String folders = "(.*/)?(target/" + (kind.equals("main") ? "" : "test-") + "classes|build/classes/(java|kotlin|groovy|scala)/" + kind + ")";
        List<Path> out = new ArrayList<>();
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override public FileVisitResult preVisitDirectory(Path d, java.nio.file.attribute.BasicFileAttributes a) throws IOException {
                String n = d.getFileName() == null ? "" : d.getFileName().toString(), rel = root.relativize(d).toString().replace('\\', '/');
                if (rel.matches(folders)) { if (hasClasses(d)) out.add(d); return FileVisitResult.SKIP_SUBTREE; }
                return !rel.isEmpty() && (n.startsWith(".") || n.equals("node_modules") || n.equals("src")) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFileFailed(Path f, IOException e) { return FileVisitResult.CONTINUE; }
        });
        if (kind.equals("main") && out.isEmpty() && !Files.exists(root.resolve("pom.xml")) && !Files.exists(root.resolve("src")) && hasClasses(root)) out.add(root);
        return out;
    }

    private static boolean hasClasses(Path d) throws IOException { try (Stream<Path> s = Files.walk(d)) { return s.anyMatch(p -> p.toString().endsWith(".class")); } }

    /** Deepest package that holds nearly every class: a few generated classes elsewhere do not matter. */
    private static String commonPackage(JavaClasses all) {
        String at = "";
        for (;;) {
            String prefix = at.isEmpty() ? "" : at + ".";
            Map<String, Long> next = all.stream().map(JavaClass::getPackageName).filter(p -> p.startsWith(prefix) && p.length() > prefix.length())
                .collect(Collectors.groupingBy(p -> prefix + p.substring(prefix.length()).split("\\.")[0], TreeMap::new, Collectors.counting()));
            var best = next.entrySet().stream().max(Map.Entry.comparingByValue()).orElse(null);
            // Stop before a layer: in com.shop.service, com.shop is the root even if every class is a service.
            if (best == null || best.getValue() < all.size() * 0.9 || Layer.of(best.getKey().substring(prefix.length())) != null) return at;
            at = best.getKey();
        }
    }

    /** Package after the root: "order.web" for com.shop.order.web. */
    String inside(JavaClass c) { return c.getPackageName().equals(base) ? "" : base.isEmpty() ? c.getPackageName() : c.getPackageName().substring(base.length() + 1); }

    /** First package below the root, or "" for the root itself. */
    String module(JavaClass c) { return inside(c).split("\\.")[0]; }

    /** The outermost known name wins: domain.service belongs to the domain. */
    Layer layer(JavaClass c) { return Arrays.stream(inside(c).split("\\.")).map(Layer::of).filter(Objects::nonNull).findFirst().orElse(null); }

    /** Name of a class group inside its layer: "order" for order.web and for web.order, "" for web alone. */
    String room(JavaClass c) { return Arrays.stream(inside(c).split("\\.")).filter(s -> Layer.of(s) == null).findFirst().orElse(""); }

    String pattern(String rest) { return (base.isEmpty() ? "" : base) + rest; }

    private void findPatterns() {
        for (Layer l : Layer.values()) {
            Map<String, Set<String>> byName = new TreeMap<>();
            for (JavaClass c : classes) if (layer(c) == l) {
                String[] s = inside(c).split("\\.");
                for (int i = 0; i < s.length; i++) if (Layer.of(s[i]) == l) { byName.computeIfAbsent(s[i], k -> new TreeSet<>()).add(String.join(".", Arrays.copyOf(s, i + 1))); break; }
            }
            List<String> out = new ArrayList<>();
            byName.forEach((name, packages) -> {
                // "..model.." is short, but it must not catch web.model as well.
                boolean exact = classes.stream().noneMatch(c -> layer(c) != l && List.of(inside(c).split("\\.")).contains(name));
                if (exact || packages.size() > 12) out.add(pattern(".." + name + "..")); else packages.forEach(p -> out.add((base.isEmpty() ? "" : base + ".") + p + ".."));
            });
            if (!out.isEmpty()) patterns.put(l, out);
        }
    }

    private Style findStyle() {
        boolean domain = classes.stream().anyMatch(c -> List.of(inside(c).split("\\.")).contains("domain"));
        if (domain && patterns.containsKey(Layer.INFRASTRUCTURE)) return Style.HEXAGONAL;
        long top = classes.stream().filter(c -> Layer.of(module(c)) != null).count(), nested = classes.stream().filter(c -> layer(c) != null).count() - top;
        return top + nested == 0 ? Style.MODULES : nested > top ? Style.FEATURE : Style.LAYERED;
    }

    /** Modules, other than layers, that have their own repositories. */
    Set<String> modulesWithRepositories() {
        if (owners == null) owners = classes.stream().filter(c -> layer(c) == Layer.PERSISTENCE && !module(c).isEmpty() && Layer.of(module(c)) == null).map(this::module).collect(Collectors.toCollection(TreeSet::new));
        return owners;
    }
}
