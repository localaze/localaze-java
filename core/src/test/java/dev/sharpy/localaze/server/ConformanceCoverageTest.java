package dev.sharpy.localaze.server;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * Every conformance case the runtime is responsible for has a test, and every
 * id a test claims exists. Device-only cases do not apply to a server runtime;
 * generator cases are the generator's to prove.
 */
class ConformanceCoverageTest {

    static final List<Class<?>> SUITES = List.of(RenderingTest.class, PolicyTest.class, SignatureTest.class,
            FetchTest.class, ResolutionTest.class, FailureTest.class, ConfigTest.class, LocaleTest.class,
            ServerTest.class, RollbackTest.class, PurityTest.class, BindingTest.class);

    @Test
    void everyRuntimeCaseHasATest() {
        Set<String> required = new TreeSet<>();
        Set<String> known = new TreeSet<>();
        for (Object entry : Fixtures.list(Fixtures.object(Fixtures.read("../conformance.json")).get("cases"))) {
            Map<String, Object> testCase = Fixtures.map(entry);
            String id = (String) testCase.get("id");
            known.add(id);
            if (!"device".equals(testCase.get("applies")) && !"generator".equals(testCase.get("group"))) required.add(id);
        }
        Set<String> covered = new TreeSet<>();
        for (Class<?> suite : SUITES) {
            for (Method method : suite.getDeclaredMethods()) {
                Conformance conformance = method.getAnnotation(Conformance.class);
                if (conformance != null) covered.addAll(List.of(conformance.value()));
            }
        }
        List<String> missing = new ArrayList<>(required);
        missing.removeAll(covered);
        List<String> unknown = new ArrayList<>(covered);
        unknown.removeAll(known);
        assertTrue(missing.isEmpty(), "conformance cases without a test: " + missing);
        assertTrue(unknown.isEmpty(), "tests naming cases the contract does not have: " + unknown);
    }
}
