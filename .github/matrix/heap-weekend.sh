# Weekend heap study: does a fixed-size G1 heap remove the fast/slow modes across the whole standard suite?
#
# layout-modes.sh found that MedianBy- No Groups -Static and the Where/WhereOneOf benchmarks flip between a fast and a
# slow mode depending on how G1 grows the heap from its initial size on each engine start. -Xms24g removed the flips
# (as did ParallelGC, which isn't an option since G1 is what customers are advised to use). Huge pages and
# -XX:+AlwaysPreTouch without a fixed heap made no difference for MedianBy (medianby-pages.sh).
#
# This runs every standard benchmark on the 12-04 edge image in three sets, to measure across the whole suite:
#   plain     the nightly configuration, as the control
#   xms       -Xms24g: the heap starts at its maximum, so it never grows
#   xmspre    -Xms24g -XX:+AlwaysPreTouch: the whole heap is also mapped at startup, so no page faults happen during
#             the timed operations. Each engine start touches 24 GB, so these rows take longer
# For each benchmark this shows whether its runs still split into two speeds, how steady it is, and the one-time step
# the nightly history would take if the setting were adopted.
#
# 5 passes of 3 rows, one full pass per row, so 5 starts per benchmark per set (5 per night for every benchmark,
# like the Iterate ones). Set order rotates each pass so drift on the host falls on all of them. About 3.9 hours per
# plain or xms row and somewhat more per xmspre row, so roughly 60-65 hours in total.
#
# The adhoc compose sets JAVA_OPTS=-XX:+UseG1GC, which replaces the image default the nightly runs with. Adding
# the rest of those flags here gives the same java.xx.args as the nightly.
#
# TSV columns: run_type, run_label, docker_image, test_package, test_class_list,
#              test_iterations, scale_row_count, distribution, config_options
EXPECTED_COMBOS=15

RTYP='adhoc'
IMG=ghcr.io/deephaven/server@sha256:c50eb0e7a70bbb380c532b6e38ae3131493bf5108bf091d7a60c7ba9eb4ff425
PKG=io.deephaven.benchmark.tests.standard
CLS='*'
ITERS=1
ROWSM=10
DIST=random
BASE='-Xmx24g -XX:MaxGCPauseMillis=100 -XX:+UseStringDeduplication'

PASSES=5

LABELS=(heap_plain_1204 heap_xms_1204 heap_xmspre_1204)
OPTS=("$BASE" "$BASE -Xms24g" "$BASE -Xms24g -XX:+AlwaysPreTouch")

# emit <label> <config options>
row() { echo -e "$RTYP\t$1\t$IMG\t$PKG\t$CLS\t$ITERS\t$ROWSM\t$DIST\t$2"; }

for i in $(seq 0 $((PASSES - 1))); do
  for j in 0 1 2; do
    k=$(( (i + j) % 3 ))
    row "${LABELS[$k]}" "${OPTS[$k]}"
  done
done
