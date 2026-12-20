package analyzer;

import com.tngtech.archunit.core.domain.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Groups of classes (packages or layers) and the dependencies between them. */
final class Graph {
    /** Distinct class pairs behind each link. */
    final Map<String, Map<String, Set<List<String>>>> links = new TreeMap<>();
    final Map<String, Integer> sizes = new TreeMap<>();
    private List<Set<String>> knots;

    Graph(JavaClasses classes, Function<JavaClass, String> group) {
        for (JavaClass c : classes) {
            String from = group.apply(c);
            if (from == null) continue;
            sizes.merge(from, 1, Integer::sum);
            for (Dependency d : c.getDirectDependenciesFromSelf()) {
                JavaClass target = d.getTargetClass().getBaseComponentType();
                if (!classes.contain(target.getName())) continue;
                String to = group.apply(target);
                if (to != null && !to.equals(from)) links.computeIfAbsent(from, k -> new TreeMap<>()).computeIfAbsent(to, k -> new LinkedHashSet<>()).add(List.of(outer(c.getName()), outer(target.getName())));
            }
        }
    }

    /** Nodes that depend on each other, directly or not. */
    List<Set<String>> knots() {
        if (knots != null) return knots;
        knots = new ArrayList<>();
        Map<String, Set<String>> reach = new HashMap<>();
        sizes.keySet().forEach(n -> reach.put(n, reach(n)));
        Set<String> done = new HashSet<>();
        for (String n : sizes.keySet()) {
            Set<String> knot = reach.get(n).stream().filter(m -> reach.get(m).contains(n)).collect(Collectors.toCollection(TreeSet::new));
            if (knot.size() > 1 && done.addAll(knot)) knots.add(knot);
        }
        return knots;
    }

    private static String outer(String name) { return name.replaceFirst("\\$.*", ""); }

    private Set<String> reach(String from) {
        Set<String> seen = new HashSet<>();
        Deque<String> todo = new ArrayDeque<>(next(from));
        while (!todo.isEmpty()) { String n = todo.pop(); if (seen.add(n)) todo.addAll(next(n)); }
        return seen;
    }

    private Set<String> next(String n) { return links.getOrDefault(n, Map.of()).keySet(); }

    int weight(String from, String to) { return links.get(from).get(to).size(); }

    /** The shortest cycle through each link, the easiest ones to cut first. */
    List<List<String>> cycles() {
        Set<List<String>> out = new LinkedHashSet<>();
        for (Set<String> knot : knots()) for (String from : knot) for (String to : next(from)) if (knot.contains(to)) {
            List<String> cycle = path(to, from);
            Collections.rotate(cycle, -cycle.indexOf(Collections.min(cycle)));
            out.add(cycle);
        }
        return out.stream().sorted(Comparator.<List<String>>comparingInt(List::size).thenComparingInt(c -> weakest(c))).toList();
    }

    private int weakest(List<String> cycle) {
        int min = Integer.MAX_VALUE;
        for (int i = 0; i < cycle.size(); i++) min = Math.min(min, weight(cycle.get(i), cycle.get((i + 1) % cycle.size())));
        return min;
    }

    private List<String> path(String from, String to) {
        Map<String, String> before = new HashMap<>();
        Deque<String> todo = new ArrayDeque<>(List.of(from));
        before.put(from, from);
        while (!before.containsKey(to)) { String n = todo.remove(); for (String m : next(n)) if (before.putIfAbsent(m, n) == null) todo.add(m); }
        LinkedList<String> path = new LinkedList<>(List.of(to));
        while (!path.getFirst().equals(from)) path.addFirst(before.get(path.getFirst()));
        return new ArrayList<>(path);
    }
}
