package dev.sharpy.localaze.server;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Finding generated code never throws, even when a registration is stale. */
class GeneratedTest {

    @Test
    void aStaleRegistrationIsSkipped() {
        assertEquals(List.of(), LocalazeGenerated.find(GeneratedTest.class.getClassLoader()));
    }

    @Test
    void aNullLoaderMeansTheThreadsLoader() {
        assertEquals(List.of(), LocalazeGenerated.find(null));
    }
}
