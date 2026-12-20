package analyzer;

import com.tngtech.archunit.core.domain.*;
import com.tngtech.archunit.core.domain.properties.HasOwner;
import com.tngtech.archunit.lang.*;
import java.util.*;

/** A rule ready to run, and the same rule as source code. */
final class Rule {
    final String id, title, why, code, helper;
    final Set<String> imports;
    final int subjects;
    final boolean fits;
    String family;
    /** A signal is only a hint: it is shown, but left out of the test unless the user picks it. */
    boolean signal;
    /** Needs the test classes. */
    boolean onTests;
    /** For a limit: its value, its unit and the highest classes. */
    int limit;
    String unit;
    final Map<String, Integer> highest = new LinkedHashMap<>();
    int violations, offenders;
    /** Classes that break the rule. */
    final Set<String> origins = new LinkedHashSet<>();
    /** Class pairs that break the rule, with the number of violations between them. */
    final Map<List<String>, Integer> links = new LinkedHashMap<>();
    /** Layers that must not be linked, as [from, to]. */
    final List<List<String>> forbidden = new ArrayList<>();

    /** @param subjects classes concerned; @param fits whether the rule matches the style of the project */
    Rule(String id, String title, String why, ArchRule rule, String code, Set<String> imports, String helper, long subjects, boolean fits, JavaClasses classes) {
        this.id = id;
        this.title = title;
        this.why = why;
        this.code = code;
        this.imports = imports;
        this.helper = helper;
        this.subjects = (int) subjects;
        this.fits = fits;
        EvaluationResult result = rule.as(title).allowEmptyShould(true).evaluate(classes);
        List<String> lines = result.getFailureReport().getDetails();
        violations = lines.size();
        Set<String> from = origins;
        result.handleViolations((Collection<Object> objects, String message) -> objects.forEach(o -> {
            from.add(origin(o));
            String target = target(o);
            if (target != null) links.merge(List.of(origin(o), target), 1, Integer::sum);
        }));
        offenders = from.size();
    }

    private static String origin(Object o) {
        JavaClass c = o instanceof Dependency d ? d.getOriginClass() : o instanceof JavaAccess<?> a ? a.getOriginOwner() : o instanceof JavaClass k ? k : o instanceof HasOwner<?> h && h.getOwner() instanceof JavaClass k ? k : null;
        return c == null ? String.valueOf(o) : c.getName();
    }

    private static String target(Object o) {
        return o instanceof Dependency d ? d.getTargetClass().getBaseComponentType().getName() : o instanceof JavaAccess<?> a ? a.getTargetOwner().getName() : null;
    }

    /** A rule broken by most classes does not describe this project. */
    boolean suggested() { return !signal && fits && (subjects < 3 || offenders * 2 <= subjects); }
}
