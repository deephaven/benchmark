/* Copyright (c) 2022-2024 Deephaven Data Labs and Patent Pending */
package io.deephaven.benchmark.tests.standard.updateby;

import org.junit.jupiter.api.*;
import io.deephaven.benchmark.tests.standard.StandardTestRunner;

/**
 * Standard tests for the updateBy table operation. Combines a mixture of rolling operations and cumulative operations
 */
public class MixedComboTest {
    final StandardTestRunner runner = new StandardTestRunner(this);
    final Setup setup = new Setup(runner);
    final String noGroups = """
        avg_contains = rolling_avg_time(ts_col='timestamp',cols=['A=num1','B=num2'],rev_time='PT5S',fwd_time='PT5S')
        max_before = rolling_max_tick(cols=['C=num1','D=num2'], rev_ticks=3000,fwd_ticks=-1000)
        prod_after = rolling_prod_time(ts_col='timestamp',cols=['E=num1','F=num2'],rev_time='-PT1S',fwd_time='PT4S')
        """;
    final String group100 = """
        avg_contains = rolling_avg_time(ts_col='timestamp',cols=['A=num1','B=num2'],rev_time='PT5S',fwd_time='PT5S')
        max_before = rolling_max_tick(cols=['C=num1','D=num2'], rev_ticks=3000,fwd_ticks=-1000)
        prod_after = rolling_prod_time(ts_col='timestamp',cols=['E=num1','F=num2'],rev_time='-PT1S',fwd_time='PT4S')
        """;
    final String group10K = """
        avg_contains = rolling_avg_time(ts_col='timestamp',cols=['A=num1','B=num2'],rev_time='PT4M',fwd_time='PT5M')
        max_before = rolling_max_tick(cols=['C=num1','D=num2'], rev_ticks=30,fwd_ticks=-10)
        prod_after = rolling_prod_time(ts_col='timestamp',cols=['E=num1','F=num2'],rev_time='-PT1M',fwd_time='PT4M')
        """;
    final String group100K = """
        avg_contains = rolling_avg_time(ts_col='timestamp',cols=['A=num1','B=num2'],rev_time='PT40M',fwd_time='PT50M')
        max_before = rolling_max_tick(cols=['C=num1','D=num2'], rev_ticks=30,fwd_ticks=-10)
        prod_after = rolling_prod_time(ts_col='timestamp',cols=['E=num1','F=num2'],rev_time='-PT10M',fwd_time='PT40M')
        """;
    final String group1M = """
        avg_contains = rolling_avg_time(ts_col='timestamp',cols=['A=num1','B=num2'],rev_time='PT4H',fwd_time='PT5H')
        max_before = rolling_max_tick(cols=['C=num1','D=num2'], rev_ticks=30,fwd_ticks=-10)
        prod_after = rolling_prod_time(ts_col='timestamp',cols=['E=num1','F=num2'],rev_time='-PT1H',fwd_time='PT3H')
        """;

    @BeforeEach
    void setup() {
        runner.tables("timed");
        var setup = """
        from deephaven.updateby import rolling_avg_time, rolling_max_tick, rolling_prod_time
        from deephaven.updateby import ema_tick, cum_min, cum_sum
         
        avg_contains = rolling_avg_time(ts_col='timestamp',cols=['A=num1','B=num2'],rev_time='PT5S',fwd_time='PT5S')
        max_before = rolling_max_tick(cols=['C=num1','D=num2'], rev_ticks=3000,fwd_ticks=-1000)
        prod_after = rolling_prod_time(ts_col='timestamp',cols=['E=num1','F=num2'],rev_time='-PT1S',fwd_time='PT4S')
        
        ema_tick_op = ema_tick(decay_ticks=10000,cols=['G=num1','H=num2'])
        min_op = cum_min(cols=['I=num1','J=num2'])
        sum_op = cum_sum(cols=['K=num1','L=num2'])
        """;
        runner.addSetupQuery(setup);
    }

    @Test
    @Tag("Iterate")
    void mixedComboNoGroups6Ops() {
        runner.setScaleFactors(1.6, 0.7);
        runner.addSetupQuery(noGroups);
        var q = "timed.update_by(ops=[avg_contains, max_before, prod_after, ema_tick_op, min_op, sum_op])";
        runner.test("MixedCombo- No Groups 12 Cols", q, "num1", "num2", "timestamp");
    }

    @Test
    void mixedCombo1Group6Ops() {
        runner.setScaleFactors(2.8, 1.5);
        runner.addSetupQuery(group100);
        var q = """
        timed.update_by(ops=[avg_contains,max_before,prod_after,ema_tick_op,min_op,sum_op], by=['key1'])
        """;
        runner.test("MixedCombo- 1 Groups 100 Unique Vals", q, "key1", "num1", "num2", "timestamp");
    }

    @Test
    void rollingCombo2Groups6Ops() {
        runner.setScaleFactors(2, 0.8);
        runner.addSetupQuery(group10K);
        var q = """
        timed.update_by(ops=[avg_contains,max_before,prod_after,ema_tick_op,min_op,sum_op], by=['key1','key2'])
        """;
        runner.test("MixedCombo- 2 Groups 10K Unique Combos", q, "key1", "key2", "num1", "num2",
                "timestamp");
    }

    @Test
    void rollingCombo3Groups6Ops() {
        runner.setScaleFactors(1.4, 0.15);
        runner.addSetupQuery(group100K);
        var q = """
        timed.update_by(ops=[avg_contains,max_before,prod_after,ema_tick_op,min_op,sum_op], 
            by=['key1','key2','key3'])
        """;
        runner.test("MixedCombo- 3 Groups 100K Unique Combos", q, "key1", "key2", "key3", "num1", "num2",
                "timestamp");
    }

    @Test
    @Disabled
    void rollingCombo3Groups6OpsLarge() {
        runner.setScaleFactors(1, 1);
        runner.addSetupQuery(group1M);
        var q = """
        timed.update_by(ops=[avg_contains,max_before,prod_after,ema_tick_op,min_op,sum_op], 
            by=['key1','key2','key4'])
        """;
        runner.test("MixedCombo- 3 Groups 1M Unique Combos", q, "key1", "key2", "key4", "num1", "num2",
                "timestamp");
    }

}
