package dev.sharpy.localaze.generator;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** Every case in the contract's {@code generator} group has a test, and every id a test claims exists. */
class ConformanceCoverageTest {

    static final List<String> SUITES = List.of(
            "dev.sharpy.localaze.generator.PlanTest",
            "dev.sharpy.localaze.generator.EmitterTest",
            "dev.sharpy.localaze.generator.CommandTest",
            "dev.sharpy.localaze.golden.GoldenTest");

    @Test
    void everyGeneratorCaseHasATest() throws ClassNotFoundException {
        Set<String> required = new TreeSet<>();
        for (Object entry : Fixtures.list(Fixtures.json(Fixtures.read(Fixtures.CONTRACT.resolve("conformance.json"))).get("cases"))) {
            Map<String, Object> testCase = Fixtures.object(entry);
            if ("generator".equals(testCase.get("group"))) required.add((String) testCase.get("id"));
        }
        assertTrue(required.size() > 15, "the contract's generator cases were read");
        Set<String> covered = new TreeSet<>();
        for (String suite : SUITES) {
            for (Method method : Class.forName(suite).getDeclaredMethods()) {
                Conformance conformance = method.getAnnotation(Conformance.class);
                if (conformance != null) covered.addAll(List.of(conformance.value()));
            }
        }
        List<String> missing = new ArrayList<>(required);
        missing.removeAll(covered);
        List<String> unknown = new ArrayList<>(covered);
        unknown.removeAll(required);
        assertTrue(missing.isEmpty(), "generator cases without a test: " + missing);
        assertTrue(unknown.isEmpty(), "tests naming cases the contract's generator group does not have: " + unknown);
    }
}
