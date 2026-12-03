# Layout study: what makes MedianBy, Where and WhereOneOf switch between a fast and a slow mode per engine start
#
# MedianBy- No Groups -Static runs about 22% slower on 1 start in 4 or 5, and the Where/WhereOneOf benchmarks on about
# half of starts, with the same JIT compilations, GC work and allocations in both modes. Huge pages (medianby-pages.sh)
# made no difference, and neither does String deduplication (the release-42-43 runs without it still flip). MedianBy's
# mode began with DH-24000 (static percentile via introselect over one large Object[]); the Where family has flipped
# since at least June. The remaining suspects are where objects land in the heap on each start, or the CPU core the
# scanning thread runs on. These sets change the layout or make it repeatable:
#   plain      control
#   parallel   -XX:-UseG1GC -XX:+UseParallelGC: different heap layout and write barrier
#   nocoops    -XX:-UseCompressedOops: 8-byte references, so every object's spacing changes
#   compact    -XX:+UseCompactObjectHeaders: smaller object headers, another layout change
#   onethread  -DOperationInitializationThreadPool.threads=1: data loads on one thread, so it's laid out in the same
#              order every start. Diagnostic only: parallel operations (possibly the Where filters) also run on one
#              thread, so their rates aren't comparable with the other sets
#   xms        -Xms24g: a fixed-size heap, so G1 doesn't grow it at different moments each start
# None of these are meant as nightly settings. If one removes the slow mode it points at the cause. If none does, the
# CPU core the thread lands on becomes the main suspect, which needs host access to test.
#
# 3 passes of 6 rows, 9 iterations each, so 27 starts per set. The set order rotates each pass so drift on the host
# falls on all of them. About 17.5-18 hours at about 6.3 min per iteration of the three classes.
#
# The adhoc compose sets JAVA_OPTS=-XX:+UseG1GC, which replaces the image default the nightly runs with. Adding
# the rest of those flags here gives the same java.xx.args as the nightly. Later flags win, so parallel's
# -XX:-UseG1GC overrides it.
#
# TSV columns: run_type, run_label, docker_image, test_package, test_class_list,
#              test_iterations, scale_row_count, distribution, config_options
EXPECTED_COMBOS=18

RTYP='adhoc'
IMG=ghcr.io/deephaven/server@sha256:e6708ed5979d237562d52206b8c24f341301840be195744358c33fd84a74a67a
PKG=io.deephaven.benchmark.tests.standard
CLS='MedianBy,Where,WhereOneOf'
ITERS=9
ROWSM=10
DIST=random
BASE='-Xmx24g -XX:MaxGCPauseMillis=100 -XX:+UseStringDeduplication'

PASSES=3

LABELS=(layout_plain_1201 layout_parallel_1201 layout_nocoops_1201 layout_compact_1201 layout_onethread_1201 layout_xms_1201)
OPTS=("$BASE"
      "$BASE -XX:-UseG1GC -XX:+UseParallelGC"
      "$BASE -XX:-UseCompressedOops"
      "$BASE -XX:+UseCompactObjectHeaders"
      "$BASE -DOperationInitializationThreadPool.threads=1"
      "$BASE -Xms24g")

# emit <label> <config options>
row() { echo -e "$RTYP\t$1\t$IMG\t$PKG\t$CLS\t$ITERS\t$ROWSM\t$DIST\t$2"; }

for i in $(seq 0 $((PASSES - 1))); do
  for j in $(seq 0 5); do
    k=$(( (i * 2 + j) % 6 ))
    row "${LABELS[$k]}" "${OPTS[$k]}"
  done
done
