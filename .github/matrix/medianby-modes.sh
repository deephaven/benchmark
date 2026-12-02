# MedianBy mode study: why MedianBy- No Groups -Static runs about 22% slower on some engine starts
#
# The 12-01 nightly dropped to 11.9M rows/s against 15.0-15.5M on the seven nights before. The same slow mode shows on
# about 1 night in 7 since 10-14, before and after the rescale, at the same -20 to -24%. GC time, JIT compile time and
# heap change are the same on slow and fast nights, and the slowdown scales with the operation time rather than being
# a fixed pause. See 2026-11-30_edge-outliers-and-modes in the studies.
#
# Only MedianByTest runs, so each row does 11 iterations: an iteration costs about 0.5 min of overhead, a row about 2
# min more. Every engine start gives one MedianBy- No Groups -Static sample, so 231 runs should catch about 30 slow ones.
#
# Three sets on the 12-01 edge image, the night of the slow sample:
#   jfr    -Dbench.jfr=profile records each benchmark into test-logs.tgz as <test class>/<benchmark name>.jfr, including
#          compilations over 100 ms and every deoptimization, to compare fast and slow starts
#   jit    -XX:+PrintCompilation writes every JIT compilation into engine.log. It's kept out of the JFR rows because the
#          compiler threads print while the timed operation runs, which may change the JIT timing being studied
#   plain  neither. If the slow mode shows at the same rate here, the jfr and jit rows describe the same behavior
#
# The jit and plain rows are spread through the run so drift on the host over the night falls on every set. The bucket
# expires test logs after two weeks, so pull the recordings before then.
#
# The adhoc compose sets JAVA_OPTS=-XX:+UseG1GC, which replaces the image default the nightly runs with. Adding
# the rest of those flags here gives the same java.xx.args as the nightly.
#
# TSV columns: run_type, run_label, docker_image, test_package, test_class_list,
#              test_iterations, scale_row_count, distribution, config_options
EXPECTED_COMBOS=21

RTYP='adhoc'
IMG=ghcr.io/deephaven/server@sha256:e6708ed5979d237562d52206b8c24f341301840be195744358c33fd84a74a67a
PKG=io.deephaven.benchmark.tests.standard
CLS='MedianBy'
ITERS=11
ROWSM=10
DIST=random
NIGHTLY='-Xmx24g -XX:MaxGCPauseMillis=100 -XX:+UseStringDeduplication'

ROWS=21
JIT_ROWS=(1 6 12 15 20)
PLAIN_ROWS=(3 10 17)

# emit <label> <config options>
row() { echo -e "$RTYP\t$1\t$IMG\t$PKG\t$CLS\t$ITERS\t$ROWSM\t$DIST\t$2"; }

for i in $(seq 0 $((ROWS - 1))); do
  if [[ " ${PLAIN_ROWS[*]} " == *" $i "* ]]; then
    row medianby_plain_edge_1201 "$NIGHTLY"
  elif [[ " ${JIT_ROWS[*]} " == *" $i "* ]]; then
    row medianby_jit_edge_1201 "$NIGHTLY -XX:+PrintCompilation"
  else
    row medianby_jfr_edge_1201 "$NIGHTLY -Dbench.jfr=profile"
  fi
done
