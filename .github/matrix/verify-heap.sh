# Short check of the DH-24598 run configuration on the matrix server, about 1.5 hours
#
# One row, 3 iterations, on the 12-04 edge image pinned by digest (the image used by heap-weekend.sh), with
# config_options <default>. It checks that:
#   - <default> starts the engine with -Xmx24g -Xms24g (docker inspect START_OPTS on the server; java.max.heap)
#   - the adhoc compose uses the image's default JVM options (java.xx.args shows -XX:+UseG1GC -XX:MaxGCPauseMillis=100
#     -XX:+UseStringDeduplication from dh-default-25.vmoptions)
#   - engine.log is captured for an image pinned by digest (test-logs.tgz has one per class)
#   - the newly Iterate-tagged classes and the flips a fixed heap removed are steady across 3 starts
# Rates are comparable with heap_xms_1204 (same image and options), so they also show whether the kernel change on the
# matrix server (6.8.0-110 to 6.8.0-155) moved anything.
#
# TSV columns: run_type, run_label, docker_image, test_package, test_class_list,
#              test_iterations, scale_row_count, distribution, config_options
EXPECTED_COMBOS=1

RTYP='adhoc'
IMG=ghcr.io/deephaven/server@sha256:c50eb0e7a70bbb380c532b6e38ae3131493bf5108bf091d7a60c7ba9eb4ff425
PKG=io.deephaven.benchmark.tests.standard
CLS='SortAscending,SortDescending,SortCombo,MixedCombo,RollingGroupTick,EmaTime,MedianBy,WhereNotIn'
ITERS=3
ROWSM=10
DIST=random

echo -e "$RTYP\tverify_heap_1204\t$IMG\t$PKG\t$CLS\t$ITERS\t$ROWSM\t$DIST\t<default>"
