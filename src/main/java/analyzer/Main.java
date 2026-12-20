package analyzer;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public final class Main {
    private static final String HELP = """
        Java Architecture Analyzer : montre l'architecture d'un projet Java et écrit son test ArchUnit.

          java -jar java-architecture-analyzer.jar [PROJET | DOSSIER DE CLASSES | JAR] [options]

        --output FICHIER  rapport HTML (par défaut : rapport-architecture.html)
        --test DOSSIER    écrit aussi ArchitectureTest.java, par exemple dans src/test/java
        --package NOM     package racine, s'il est mal reconnu
        --style S         couches, hexagonale ou fonctionnalite, si l'architecture est mal reconnue
        --compare FICHIER rapport plus ancien : montre ce qui progresse et ce qui se dégrade
        --no-regression   avec --compare : code de sortie 1 si une règle est moins respectée qu'avant
        --strict          les erreurs déjà présentes font échouer le test généré

        Compile le projet avant de lancer l'analyse.
        """;

    public static void main(String[] args) {
        System.exit(run(args, new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8), new PrintStream(new FileOutputStream(FileDescriptor.err), true, StandardCharsets.UTF_8)));
    }

    static int run(String[] args, PrintStream out, PrintStream err) {
        try {
            String path = ".", output = "rapport-architecture.html", test = null, base = null, compare = null;
            Project.Style style = null;
            boolean strict = false, guard = false;
            for (int i = 0; i < args.length; i++) {
                if (args[i].matches("-h|--help")) { out.print(HELP); return 0; }
                if (args[i].equals("--strict")) { strict = true; continue; }
                if (args[i].equals("--no-regression")) { guard = true; continue; }
                if (!args[i].startsWith("--")) { path = args[i]; continue; }
                if (i + 1 == args.length) throw new IllegalArgumentException("Valeur manquante après " + args[i]);
                String v = args[++i];
                switch (args[i - 1]) {
                    case "--output" -> output = v;
                    case "--test" -> test = v;
                    case "--compare" -> compare = v;
                    case "--package" -> base = v;
                    case "--style" -> style = switch (v) {
                        case "couches" -> Project.Style.LAYERED;
                        case "hexagonale" -> Project.Style.HEXAGONAL;
                        case "fonctionnalite" -> Project.Style.FEATURE;
                        default -> throw new IllegalArgumentException("--style attend couches, hexagonale ou fonctionnalite");
                    };
                    default -> throw new IllegalArgumentException("Option inconnue : " + args[i - 1]);
                }
            }
            if (guard && compare == null) throw new IllegalArgumentException("--no-regression a besoin de --compare");
            // Read first: the new report may replace the old one.
            Snapshot old = compare == null ? null : Snapshot.read(Path.of(compare));
            Project p = new Project(Path.of(path), base, style);
            List<Rule> rules = Rules.of(p);
            Graph packages = new Graph(p.classes, c -> p.module(c).isEmpty() ? null : p.module(c)), rooms = new Graph(p.classes, c -> p.layer(c) == null ? null : p.layer(c).name() + "/" + p.room(c));
            out.println(Report.text(p, rules, packages));
            Snapshot now = Snapshot.of(p, rules, packages);
            if (old != null) out.println(now.text(old));
            // The test first: if it already exists, nothing is written at all.
            if (test != null) writeTest(Path.of(test), p, rules.stream().filter(Rule::suggested).toList(), !strict, out);
            Files.writeString(Path.of(output), Report.html(p, rules, packages, rooms, now, old));
            out.println("Rapport : " + output);
            return guard && now.worseThan(old) ? 1 : 0;
        } catch (IOException | RuntimeException e) {
            err.println("Erreur : " + (e instanceof NoSuchFileException ? "introuvable : " : "") + e.getMessage());
            return 2;
        }
    }

    private static void writeTest(Path folder, Project p, List<Rule> rules, boolean freeze, PrintStream out) throws IOException {
        Path file = folder.resolve(p.base.replace('.', '/')).resolve("ArchitectureTest.java");
        if (Files.exists(file)) throw new IllegalArgumentException(file + " existe déjà. Supprime-le ou choisis un autre dossier.");
        Files.createDirectories(file.getParent());
        Files.writeString(file, TestSource.of(p.base, rules, freeze));
        out.println("Test : " + file);
        if (!freeze || rules.stream().allMatch(r -> r.violations == 0)) return;
        Path properties = folder.resolveSibling("resources").resolve("archunit.properties");
        if (Files.exists(properties)) { out.println("À ajouter dans " + properties + " : freeze.store.default.allowStoreCreation=true"); return; }
        Files.createDirectories(properties.getParent());
        Files.writeString(properties, TestSource.PROPERTIES);
        out.println("Réglages : " + properties);
    }
}
