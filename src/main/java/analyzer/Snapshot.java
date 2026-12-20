package analyzer;

import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/** What a report remembers of an analysis, so that a later one can be compared with it. Kept in the page, one fact per line. */
final class Snapshot {
    private static final String OPEN = "<script type=\"text/plain\" id=\"etat\">", CLOSE = "</script>";

    record State(int violations, boolean signal, String title, Set<String> offenders) {}

    LocalDate date = LocalDate.now();
    int classes;
    final Map<String, State> rules = new LinkedHashMap<>();
    /** Links between packages, as « from → to ». */
    final Map<String, Integer> links = new TreeMap<>();

    static Snapshot of(Project p, List<Rule> rules, Graph packages) {
        Snapshot s = new Snapshot();
        s.classes = p.classes.size();
        for (Rule r : rules) {
            Set<String> who = r.id.equals("aucun_cycle") ? packages.cycles().stream().map(c -> String.join(" → ", c) + " → " + c.get(0)).collect(Collectors.toCollection(TreeSet::new)) : new TreeSet<>(r.origins);
            s.rules.put(r.id, new State(Report.count(r, packages), r.signal, r.title, who));
        }
        packages.links.forEach((from, to) -> to.forEach((t, pairs) -> s.links.put(from + " → " + t, pairs.size())));
        return s;
    }

    String block() {
        StringBuilder out = new StringBuilder("\nprojet\t").append(date).append('\t').append(classes).append('\n');
        rules.forEach((id, r) -> {
            out.append("regle\t").append(id).append('\t').append(r.violations).append('\t').append(r.signal).append('\t').append(r.title).append('\n');
            r.offenders.forEach(o -> out.append("ecart\t").append(id).append('\t').append(o).append('\n'));
        });
        links.forEach((l, n) -> out.append("lien\t").append(l).append('\t').append(n).append('\n'));
        // A hand-made class file may hold any character in its name.
        return OPEN + out.toString().replace('<', '‹') + CLOSE;
    }

    static Snapshot read(Path report) throws IOException {
        String page = Files.readString(report);
        int from = page.lastIndexOf(OPEN), to = from < 0 ? -1 : page.indexOf(CLOSE, from);
        if (to < 0) throw new IllegalArgumentException(report + " ne peut pas être comparé : ce n'est pas un rapport de cet outil, ou il date d'une version plus ancienne.");
        Snapshot s = new Snapshot();
        for (String line : page.substring(from + OPEN.length(), to).strip().split("\\R")) {
            String[] f = line.split("\t", -1);
            switch (f[0]) {
                case "projet" -> { s.date = LocalDate.parse(f[1]); s.classes = Integer.parseInt(f[2]); }
                case "regle" -> s.rules.put(f[1], new State(Integer.parseInt(f[2]), Boolean.parseBoolean(f[3]), f[4], new TreeSet<>()));
                case "ecart" -> s.rules.get(f[1]).offenders.add(f[2]);
                case "lien" -> s.links.put(f[1], Integer.parseInt(f[2]));
                default -> { }
            }
        }
        return s;
    }

    // ---- Comparison ------------------------------------------------------------------------

    record Change(String id, String title, boolean signal, int before, int after, List<String> fixed, List<String> added) {
        boolean moved() { return before != after || !fixed.isEmpty() || !added.isEmpty(); }
        boolean worse() { return !signal && after > before; }
    }

    /** Only the rules that both analyses checked. */
    List<Change> since(Snapshot old) {
        List<Change> out = new ArrayList<>();
        rules.forEach((id, now) -> {
            State was = old.rules.get(id);
            if (was != null) out.add(new Change(id, now.title, now.signal, was.violations, now.violations, minus(was.offenders, now.offenders), minus(now.offenders, was.offenders)));
        });
        return out;
    }

    static List<String> minus(Collection<String> a, Collection<String> b) { return a.stream().filter(x -> !b.contains(x)).toList(); }

    boolean worseThan(Snapshot old) { return since(old).stream().anyMatch(Change::worse); }

    String text(Snapshot old) {
        StringBuilder out = new StringBuilder("\nDepuis le ").append(old.day()).append(" :\n");
        List<Change> moved = since(old).stream().filter(Change::moved).toList();
        for (Change c : moved) {
            out.append(c.signal || c.before == c.after ? "  ~ " : c.worse() ? "  - " : "  + ").append(c.title).append(" : ").append(c.before).append(" → ").append(c.after).append('\n');
            c.added.stream().limit(5).forEach(a -> out.append("      nouveau : ").append(a).append('\n'));
            if (c.added.size() > 5) out.append("      et ").append(c.added.size() - 5).append(" de plus\n");
        }
        if (moved.isEmpty()) out.append("  Aucun changement dans les règles.\n");
        return out.toString();
    }

    private String day() { return date.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")); }

    Map<String, Object> compared(Snapshot old) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("date", old.day());
        m.put("classes", old.classes);
        m.put("rules", since(old).stream().map(c -> { Map<String, Object> r = new LinkedHashMap<>(); r.put("id", c.id); r.put("before", c.before); r.put("after", c.after); r.put("signal", c.signal); r.put("fixed", c.fixed); r.put("added", c.added); return r; }).toList());
        m.put("linksAdded", minus(links.keySet(), old.links.keySet()));
        m.put("linksGone", minus(old.links.keySet(), links.keySet()));
        return m;
    }
}
