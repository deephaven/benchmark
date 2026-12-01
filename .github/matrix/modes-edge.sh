# Mode study: why some benchmarks switch between a fast and a slow mode on the same image
#
# The 11-30 outlier study found these modes on 43.0 and edge alike, so this runs only the 11-30 edge image:
#   S3ParquetMultiCol  S3ParquetRead- No Codec Multi Col -Static: about 3.5s less GC in fast mode
#   CumSum             CumSum- No Groups 1 Col -Static: about 1s less GC in fast mode
#   RollingGroupTick   2 Groups 10K Unique Combos -Static drops to 0.54-0.7x, and No Groups 1 Col -Static splits
#                      about 65M/80M, neither explained by GC time
#   SortCombo          Sort- Both Directions 2 Cols -Inc, about 7% spread
#
# Three sets per pass:
#   jfr    -Dbench.jfr=profile records each benchmark (GC, JIT compilation and deopt, safepoints, CPU load, method
#          samples) into test-logs.tgz as <test class>/<benchmark name>.jfr, to compare fast and slow samples
#   plain  the same options without JFR. JFR has moved a benchmark 17% before, so if the modes appear at the same
#          rate here, the recordings describe the same behavior
#   xms    plain plus -Xms24g. Each benchmark restarts the engine, so G1 grows the heap from scratch every time. If
#          the GC modes come from when that growth happens, a fixed heap should remove or shift them
#
# The set order rotates each pass so no set always follows the same one. The bucket expires test logs after
# two weeks, so pull the recordings before then.
#
# The adhoc compose sets JAVA_OPTS=-XX:+UseG1GC, which replaces the image default the nightly runs with. Adding
# the rest of those flags here gives the same java.xx.args as the nightly.
#
# TSV columns: run_type, run_label, docker_image, test_package, test_class_list,
#              test_iterations, scale_row_count, distribution, config_options
EXPECTED_COMBOS=75

RTYP='adhoc'
IMG=ghcr.io/deephaven/server@sha256:f38ae1ca23f131f6b8c1157213fed36d2fd97bc326982eda3eb99f897f7a29d6
PKG=io.deephaven.benchmark.tests.standard
CLS='RollingGroupTick,S3ParquetMultiCol,SortCombo,CumSum'
ITERS=1
ROWSM=10
DIST=random
NIGHTLY='-Xmx24g -XX:MaxGCPauseMillis=100 -XX:+UseStringDeduplication'

PASSES=25

LABELS=(modes_jfr_edge_1130 modes_plain_edge_1130 modes_xms_edge_1130)
OPTS=("$NIGHTLY -Dbench.jfr=profile" "$NIGHTLY" "$NIGHTLY -Xms24g")

# emit <label> <config options>
row() { echo -e "$RTYP\t$1\t$IMG\t$PKG\t$CLS\t$ITERS\t$ROWSM\t$DIST\t$2"; }

for i in $(seq 0 $((PASSES - 1))); do
  for j in 0 1 2; do
    k=$(( (i + j) % 3 ))
    row "${LABELS[$k]}" "${OPTS[$k]}"
  done
done
