# MedianBy large-page test: is the MedianBy- No Groups -Static slow mode a memory-placement effect?
#
# The medianby-modes matrix found the slow mode on about 1 engine start in 4 (1 in 12 with JFR running), with the same
# JIT compilations, GC work and allocations in both modes. The extra time is all in the object-reference paths of
# ObjectStaticPercentileOperator (append into one 120M-element Object[], then introselect on Strings), while the
# double column's select is unchanged. That points at how the heap's memory is mapped on each start, so this run
# backs the heap with transparent huge pages and checks whether the slow mode goes away.
#
# Three sets on the 12-01 edge image, rotated each pass so drift on the host falls on all of them:
#   plain     control, expected to show the slow mode on about 1 start in 4
#   thp       -XX:+UseTransparentHugePages, so the JVM asks for huge pages over the heap
#   thp_pre   plus -XX:+AlwaysPreTouch, so heap pages are mapped as the heap grows instead of on first use. Kept apart
#             from thp because pretouching heap growth during the operation can add time of its own
#
# Every row adds -Xlog:pagesize, which prints the host's THP mode and the page sizes the JVM got into engine.log at
# startup. If the host runs THP in "never" mode, the thp sets can't get huge pages and this run can't answer the
# question. No JFR, since it lowered the slow-mode rate.
#
# 5 passes of 3 rows, 11 iterations each, so 55 starts per set. At 1 in 4 the control should show about 14 slow runs,
# and a set with none would be very unlikely by chance.
#
# The adhoc compose sets JAVA_OPTS=-XX:+UseG1GC, which replaces the image default the nightly runs with. Adding
# the rest of those flags here gives the same java.xx.args as the nightly.
#
# TSV columns: run_type, run_label, docker_image, test_package, test_class_list,
#              test_iterations, scale_row_count, distribution, config_options
EXPECTED_COMBOS=15

RTYP='adhoc'
IMG=ghcr.io/deephaven/server@sha256:e6708ed5979d237562d52206b8c24f341301840be195744358c33fd84a74a67a
PKG=io.deephaven.benchmark.tests.standard
CLS='MedianBy'
ITERS=11
ROWSM=10
DIST=random
BASE='-Xmx24g -XX:MaxGCPauseMillis=100 -XX:+UseStringDeduplication -Xlog:pagesize'

PASSES=5

LABELS=(medianby_plain_pages_1201 medianby_thp_pages_1201 medianby_thppre_pages_1201)
OPTS=("$BASE" "$BASE -XX:+UseTransparentHugePages" "$BASE -XX:+UseTransparentHugePages -XX:+AlwaysPreTouch")

# emit <label> <config options>
row() { echo -e "$RTYP\t$1\t$IMG\t$PKG\t$CLS\t$ITERS\t$ROWSM\t$DIST\t$2"; }

for i in $(seq 0 $((PASSES - 1))); do
  for j in 0 1 2; do
    k=$(( (i + j) % 3 ))
    row "${LABELS[$k]}" "${OPTS[$k]}"
  done
done
