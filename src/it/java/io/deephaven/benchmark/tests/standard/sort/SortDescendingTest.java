/* Copyright (c) 2022-2026 Deephaven Data Labs and Patent Pending */
package io.deephaven.benchmark.tests.standard.sort;

import org.junit.jupiter.api.*;
import io.deephaven.benchmark.tests.standard.StandardTestRunner;

/**
 * Standard tests for the descending sort table operation. Sorts rows of data from the source table according to the
 * defined columns.
 */
public class SortDescendingTest {
    final StandardTestRunner runner = new StandardTestRunner(this);

    @BeforeEach
    void setup() {
        runner.tables("source");
    }

    @Test
    @Tag("Iterate")
    void sort1Col() {
        runner.setScaleFactors(26, 1.1);
        var q = "source.sort(order_by=['key1'])";
        runner.test("Sort- 1 Col Descending", q, "key1", "num1");
    }

    @Test
    @Tag("Iterate")
    void sort2Cols() {
        runner.setScaleFactors(7.8, 0.9);
        var q = "source.sort(order_by=['key1', 'key2'])";
        runner.test("Sort- 2 Cols Descending", q, "key1", "key2", "num1");
    }

    @Test
    @Tag("Iterate")
    void sort3Cols() {
        runner.setScaleFactors(4.7, 0.55);
        var q = "source.sort(order_by=['key1', 'key2', 'key3'])";
        runner.test("Sort- 3 Cols Descending", q, "key1", "key2", "key3", "num1");
    }

}
