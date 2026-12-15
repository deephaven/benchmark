/* Copyright (c) 2022-2024 Deephaven Data Labs and Patent Pending */
package io.deephaven.benchmark.tests.internal.workflow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.junit.jupiter.api.*;
import io.deephaven.benchmark.api.Bench;
import io.deephaven.benchmark.util.Filer;

/**
 * Build a directory structure like what can be seen in the deephaven-benchmark GCloud bucket. Then run the publish
 * query to generate a result table and verify the result. The goal is to test some benchmark corner cases like obsolete
 * benchmarks, new benchmarks, benchmarks a few days into the next release, etc.
 * <p>
 * The staged data is 8 real nightly sets (2026-11-16 to 2026-11-23) trimmed to 16 benchmarks. The last 3 nights are
 * 44.0-SNAPSHOT and the rest 43.0-SNAPSHOT, so tonight's 7-night window crosses a release. Each night's runs are
 * merged into one, and Iterate benchmarks keep all 5 of their results per night. Three benchmarks are removed from some nights to stage corner cases:
 * <ul>
 * <li>CumSum- No Groups 1 Col -Static is missing tonight (obsolete, so excluded)</li>
 * <li>SelectDistinct- 1 Group 100 Unique Vals -Static is only in tonight (new, so excluded)</li>
 * <li>VarBy- 1 Group 100 Unique Vals -Static is only in the 44.0 nights (new since the release, so Since_Release
 * falls back to the oldest current-version nights)</li>
 * </ul>
 */
public class PublishTest {
    final String[] csvFileNames = {"benchmark-platform.csv", "benchmark-results.csv"};
    final Bench api = Bench.create(this);

    @BeforeEach
    public void setup() throws Exception {
        var baseTablesPy = resource("/io/deephaven/benchmark/run/profile/benchmark_tables.dh.py");
        var srcDir = Paths.get(resource("workflow.md").toURI()).resolveSibling("it-deephaven-benchmark/nightly");
        stageRuns(srcDir.toUri().toString().replaceAll("/$", ""), "/data/it-deephaven-benchmark/nightly", runIds(srcDir));
        stageFile(baseTablesPy.toString(), "/data/it-deephaven-benchmark/benchmark_tables.dh.py");
    }

    @Test
    public void verifyPublishQuery() throws Exception {
        var publishUrl = getClass().getResource("/io/deephaven/benchmark/run/profile/queries/publish.py");
        api.setName("Verify Publish Query");

        var q = getURLText(publishUrl);
        q = updateQuerySnippetSourceDirectories(q);

        api.query(q).fetchAfter("nightly_worst_score_small", table -> {
            assertEquals("""
                Benchmark|Dif7d|Rate|DifRls|Scr|Var7d|pval
                S MedianBy- No Groups|-21.7%|10.5M|-20.6%|-2.7|7.7%|3.78%
                I RollingGroupTick- 2 Groups 10K Unique Combos|-4.6%|2.66M|-3.7%|-1.4|3.1%|21.52%
                S WhereNotIn- 1 Filter Col|-1.3%|645M|-1.7%|-0.6|1.9%|56.79%
                S S3ParquetRead- No Codec Multi Col|-0.7%|4.79M|-0.4%|-0.5|1.2%|62.27%
                S AsOfJoin- Join On 2 Cols|-0.0%|5.00M|0.1%|-0.0|1.2%|98.56%
                S VarBy- 1 Group 100 Unique Vals|0.9%|77.3M|0.9%|0.3|2.8%|83.69%
                I WhereOneOf- 2 Filters|1.6%|356M|2.9%|0.3|5.5%|79.75%
                S CumCombo- 6 Ops No Groups|3.6%|11.7M|4.5%|0.3|10.5%|76.00%
                S Where- 2 Filters|7.8%|1.39B|11.2%|0.6|12.8%|59.01%
                S VarBy- 2 Groups 10K Unique Combos|0.4%|22.3M|0.2%|0.6|0.6%|57.46%
                S ParquetWrite- Lz4Raw Multi Col|0.6%|4.97M|0.3%|1.1|0.5%|30.26%
                S ReverseAsOfJoin- Join On 2 Cols|0.9%|4.75M|0.8%|1.7|0.5%|14.12%
                S SelectDistinct- 2 Groups 10K Unique Combos|1.3%|32.7M|1.2%|2.5|0.5%|4.38%
                S Vector- 5 Calcs 1M Groups Dense Data|4.3%|63.5M|4.5%|3.3|1.2%|1.70%""",
                    table.toCsv("|"), "Wrong worst score table results");
        }).fetchAfter("nightly_best_score_small", table -> {
            assertEquals("""
                Benchmark|Dif7d|Rate|DifRls|Scr|Var7d|pval
                S Vector- 5 Calcs 1M Groups Dense Data|4.3%|63.5M|4.5%|3.3|1.2%|1.70%
                S SelectDistinct- 2 Groups 10K Unique Combos|1.3%|32.7M|1.2%|2.5|0.5%|4.38%
                S ReverseAsOfJoin- Join On 2 Cols|0.9%|4.75M|0.8%|1.7|0.5%|14.12%
                S ParquetWrite- Lz4Raw Multi Col|0.6%|4.97M|0.3%|1.1|0.5%|30.26%
                S VarBy- 2 Groups 10K Unique Combos|0.4%|22.3M|0.2%|0.6|0.6%|57.46%
                S Where- 2 Filters|7.8%|1.39B|11.2%|0.6|12.8%|59.01%
                S CumCombo- 6 Ops No Groups|3.6%|11.7M|4.5%|0.3|10.5%|76.00%
                I WhereOneOf- 2 Filters|1.6%|356M|2.9%|0.3|5.5%|79.75%
                S VarBy- 1 Group 100 Unique Vals|0.9%|77.3M|0.9%|0.3|2.8%|83.69%
                S AsOfJoin- Join On 2 Cols|-0.0%|5.00M|0.1%|-0.0|1.2%|98.56%
                S S3ParquetRead- No Codec Multi Col|-0.7%|4.79M|-0.4%|-0.5|1.2%|62.27%
                S WhereNotIn- 1 Filter Col|-1.3%|645M|-1.7%|-0.6|1.9%|56.79%
                I RollingGroupTick- 2 Groups 10K Unique Combos|-4.6%|2.66M|-3.7%|-1.4|3.1%|21.52%
                S MedianBy- No Groups|-21.7%|10.5M|-20.6%|-2.7|7.7%|3.78%""",
                    table.toCsv("|"), "Wrong best score table results");
        }).execute();
        api.awaitCompletion();
    }

    @AfterEach
    public void teardown() {
        api.close();
    }

    // Change the nfs directory required for the BenchmarkDemo to data for local processing of the data
    // that was placed in the default Deephaven docker install location in test setup
    private String updateQuerySnippetSourceDirectories(String q) {
        q = q.replace(".exists('/nfs/deephaven-benchmark')", ".exists('/data/it-deephaven-benchmark')");
        return q.replace("file:///nfs", "file:///data").replace("/deephaven-benchmark", "/it-deephaven-benchmark");
    }

    private URL resource(String name) {
        return getClass().getResource(name);
    }

    // Find the staged runs (e.g. deephaven/2026-11-23/run-Vbm6vxW) under the given nightly directory
    private String[] runIds(Path nightlyDir) throws Exception {
        try (var paths = Files.walk(nightlyDir)) {
            return paths.filter(p -> p.getFileName().toString().startsWith("run-"))
                    .map(p -> nightlyDir.relativize(p).toString()).sorted().toArray(String[]::new);
        }
    }

    private void stageRuns(String srcUri, String dstDir, String... runIds) throws Exception {
        var q = """
        import os
        os.system('rm -rf /data/it-deephaven-benchmark')
        """;
        api.query(q).execute();
        api.awaitCompletion();

        for (String runId : runIds) {
            for (String fileName : csvFileNames) {
                var relPath = '/' + runId + '/' + fileName;
                stageFile(srcUri + relPath, dstDir + relPath);
            }
        }
    }

    private void stageFile(String srcUri, String dstPath) throws Exception {
        var fileContents = getURLText(new URI(srcUri).toURL());
        var q = """
        contents = '''${fileContents}'''
        import os, sys
        os.makedirs(os.path.dirname('${dstPath}'), exist_ok=True)
        with open('${dstPath}', 'w') as f:
            f.write(contents)
        """;
        q = q.replace("${dstPath}", dstPath);
        q = q.replace("${fileContents}", fileContents);
        api.query(q).execute();
        api.awaitCompletion();
    }

    private String getURLText(URL publishUrl) {
        var text = Filer.getURLText(publishUrl);
        return text.endsWith("\n") ? text : (text + '\n');
    }

}
