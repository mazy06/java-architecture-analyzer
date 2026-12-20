package analyzer;

import analyzer.Project.Layer;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Writes the analysis as an HTML page, or as text for the terminal. */
final class Report {
    private static final int MAX_CYCLES = 12, MAX_SAMPLES = 12;

    private Report() {}

    static String text(Project p, List<Rule> rules, Graph packages) {
        StringBuilder out = new StringBuilder();
        out.append("Package racine : ").append(p.base.isEmpty() ? "(aucun)" : p.base).append('\n').append("Architecture   : ").append(p.style.label).append('\n')
           .append("Classes        : ").append(p.classes.size()).append(p.ignored > 0 ? " (" + p.ignored + " hors du package racine, ignorées)" : "").append("\n\n");
        for (Rule r : rules) out.append(r.suggested() ? "[x] " : r.signal ? "[~] " : "[ ] ").append(r.title).append(" : ").append(r.violations == 0 ? "respectée" : count(r, packages) + (count(r, packages) == 1 ? " écart" : " écarts")).append('\n');
        out.append("\n[x] exportée dans le test   [~] signal, à titre indicatif   [ ] peu adaptée à ce projet\n");
        if (p.withTests == null) out.append("Tests non compilés : lance mvn test-compile ou gradle testClasses pour les vérifier aussi.\n");
        List<List<String>> cycles = packages.cycles();
        if (!cycles.isEmpty()) {
            List<String> c = cycles.get(0);
            out.append("\nCycle le plus simple à couper : ").append(String.join(" → ", c)).append(" → ").append(c.get(0)).append('\n');
        }
        return out.toString();
    }

    /** ArchUnit stops at 100 cycles and also counts the long ones. The report counts the shortest cycle of each link. */
    static int count(Rule r, Graph packages) { return r.id.equals("aucun_cycle") ? packages.cycles().size() : r.violations; }

    static String html(Project p, List<Rule> rules, Graph packages, Graph rooms, Snapshot now, Snapshot old) throws IOException {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("base", p.base);
        data.put("modules", p.modulesWithRepositories());
        data.put("hasTests", p.withTests != null);
        data.put("style", p.style.label);
        data.put("classes", p.classes.size());
        data.put("ignored", p.ignored);
        data.put("hexagonal", p.style == Project.Style.HEXAGONAL);
        data.put("layers", Arrays.stream(Layer.values()).collect(java.util.stream.Collectors.toMap(Layer::name, l -> l.label)));
        data.put("loose", p.classes.stream().filter(c -> p.layer(c) == null).count());
        data.put("rooms", graph(rooms));
        data.put("packages", graph(packages));
        Map<String, Integer> abstracts = new TreeMap<>(), incoming = new TreeMap<>(), outgoing = new HashMap<>();
        p.classes.stream().filter(c -> c.isInterface() || c.getModifiers().contains(com.tngtech.archunit.core.domain.JavaModifier.ABSTRACT)).forEach(c -> abstracts.merge(p.module(c), 1, Integer::sum));
        data.put("abstracts", abstracts);
        // A group per class: the same counting as for packages. Nested classes belong to their outer class.
        Graph byClass = new Graph(p.classes, c -> c.getName().replaceFirst("\\$.*", ""));
        byClass.links.forEach((from, to) -> { outgoing.put(from, to.size()); to.keySet().forEach(t -> incoming.merge(t, 1, Integer::sum)); });
        data.put("hubs", incoming.entrySet().stream().sorted(Comparator.<Map.Entry<String, Integer>>comparingInt(e -> -e.getValue()).thenComparing(Map.Entry::getKey)).limit(6).map(e -> List.of(e.getKey(), e.getValue(), outgoing.getOrDefault(e.getKey(), 0))).toList());
        data.put("links", byClass.links.values().stream().mapToInt(Map::size).sum());
        data.put("cycles", packages.cycles().stream().limit(MAX_CYCLES).toList());
        data.put("moreCycles", Math.max(0, packages.cycles().size() - MAX_CYCLES));
        data.put("rules", rules.stream().map(r -> rule(r, packages)).toList());
        data.put("imports", TestSource.IMPORTS);
        data.put("freeze", TestSource.FREEZE);
        data.put("properties", TestSource.PROPERTIES);
        data.put("archunit", TestSource.VERSION);
        if (old != null) data.put("since", now.compared(old));
        String page;
        try (InputStream in = Report.class.getResourceAsStream("/report.html")) { page = new String(in.readAllBytes(), StandardCharsets.UTF_8); }
        return page.replace("\"{{data}}\"", json(data).replace("<", "\\u003c")).replace("{{etat}}", now.block());
    }

    private static Map<String, Object> graph(Graph g) {
        List<Object> nodes = new ArrayList<>(), links = new ArrayList<>();
        g.sizes.forEach((n, size) -> nodes.add(Map.of("id", n, "size", size)));
        g.links.forEach((from, to) -> to.forEach((t, pairs) -> links.add(Map.of("from", from, "to", t, "count", pairs.size(), "cycle", g.knots().stream().anyMatch(k -> k.contains(from) && k.contains(t)), "samples", pairs.stream().limit(MAX_SAMPLES).toList()))));
        return Map.of("nodes", nodes, "links", links);
    }

    private static Map<String, Object> rule(Rule r, Graph packages) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.id);
        m.put("title", r.title);
        m.put("why", r.why);
        m.put("on", r.suggested());
        m.put("family", r.family);
        m.put("signal", r.signal);
        m.put("tests", r.onTests);
        m.put("limit", r.limit);
        m.put("unit", r.unit == null ? "" : r.unit);
        m.put("highest", r.highest.entrySet().stream().map(e -> List.of(e.getKey(), e.getValue())).toList());
        m.put("fits", r.fits);
        m.put("violations", count(r, packages));
        m.put("offenders", r.offenders);
        m.put("links", r.links.entrySet().stream().sorted(Map.Entry.<List<String>, Integer>comparingByValue().reversed()).limit(MAX_SAMPLES).map(e -> List.of(e.getKey().get(0), e.getKey().get(1), e.getValue())).toList());
        m.put("origins", r.origins.stream().limit(MAX_SAMPLES).toList());
        m.put("forbidden", r.forbidden);
        m.put("imports", r.imports);
        m.put("helper", TestSource.helper(r));
        m.put("plain", TestSource.field(r, false));
        m.put("frozen", TestSource.field(r, true));
        return m;
    }

    static String json(Object o) {
        if (o instanceof Map<?, ?> m) { StringJoiner j = new StringJoiner(",", "{", "}"); m.forEach((k, v) -> j.add(json(k) + ":" + json(v))); return j.toString(); }
        if (o instanceof Collection<?> c) { StringJoiner j = new StringJoiner(",", "[", "]"); c.forEach(v -> j.add(json(v))); return j.toString(); }
        if (!(o instanceof String s)) return String.valueOf(o);
        StringBuilder out = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') out.append('\\').append(c);
            else if (c < 32 || c == '\u2028' || c == '\u2029') out.append(String.format("\\u%04x", (int) c));
            else out.append(c);
        }
        return out.append('"').toString();
    }
}
