package dev.sharpy.localaze.server;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** The conformance case ids a test proves. {@link ConformanceCoverageTest} requires one per case. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@interface Conformance {
    String[] value();
}
