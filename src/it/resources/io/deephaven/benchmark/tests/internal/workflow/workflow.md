# Workflow Integration Test Directory

This workflow directory contains curated data for integration tests, trimmed from real nightly benchmark data (e.g. GCloud bucket data).

Care must be taken to understand the tests' use cases before changing any existing data. For example, the data may need to simulate benchmarks that are new and do not have results for a previous version.

## Data Used by PublishTest

The data is 8 real nightly sets, 2026-11-16 to 2026-11-23, in the bucket layout `nightly/deephaven/<date>/run-*`. Each night's 6 runs (one for the single-run benchmarks, five for the Iterate ones) are merged into one run, with only the `benchmark-results.csv` and `benchmark-platform.csv` files, since `publish.py` doesn't load metrics.

- **Versions:** 2026-11-16 to 11-20 are 43.0-SNAPSHOT and 11-21 to 11-23 are 44.0-SNAPSHOT, so tonight's (11-23) 7-night window crosses a release
- **Iterate benchmarks:** keep all 5 of their results per night, so the median of the runs in each set is tested

## Benchmarks Used for Test Coverage

The results are trimmed to 16 benchmarks. Three of them are removed from some nights to stage the corner cases.

- **Obsolete** (has history but is missing tonight, so excluded): CumSum- No Groups 1 Col -Static
- **New** (only tonight, so excluded): SelectDistinct- 1 Group 100 Unique Vals -Static
- **New since the release** (only the 44.0 nights, so Since_Release falls back to the oldest current-version nights): VarBy- 1 Group 100 Unique Vals -Static
- **Existing** (real results on all 8 nights):
  - Iterate: Where- 2 Filters -Static, WhereOneOf- 2 Filters -Inc, WhereNotIn- 1 Filter Col -Static, ParquetWrite- Lz4Raw Multi Col -Static, S3ParquetRead- No Codec Multi Col -Static
  - Single run: AsOfJoin- Join On 2 Cols -Static, ReverseAsOfJoin- Join On 2 Cols -Static, VarBy- 2 Groups 10K Unique Combos -Static, SelectDistinct- 2 Groups 10K Unique Combos -Static, Vector- 5 Calcs 1M Groups Dense Data -Static, CumCombo- 6 Ops No Groups -Static, MedianBy- No Groups -Static, RollingGroupTick- 2 Groups 10K Unique Combos -Inc
- **Rate outlier:** MedianBy- No Groups -Static, whose 11-23 run was a slow engine start (-21.7%)
