# Outlier study: published 43.0 vs the 2026-11-30 edge nightly, for the classes behind that night's outliers
#
# The 11-30 nightly flagged RollingGroupTick- 2 Groups 10K Unique Combos -Static at -47% with no engine change:
# its image shares the /opt/deephaven and /usr/lib/jvm layers with 11-29's. Running both images here puts them
# in one run on one host, rather than comparing across runs and hosts.
#
# Both images are pinned by digest. 'edge' has moved since, and 43.0 is the published release image.
#   43.0   ghcr.io/deephaven/server:43.0, as published
#   edge   the image digest the 11-30 nightly recorded in benchmark-platform.csv
#
# Classes cover the outliers from that night's tables:
#   RollingGroupTick   RollingGroupTick- 2 Groups 10K Unique Combos -Static
#   S3ParquetMultiCol  S3ParquetRead- No Codec Multi Col -Static
#   SortCombo          Sort- Both Directions 2 Cols -Inc
#   AvgBy              AvgBy- 1 Group 100 Unique Vals -Inc
#   CumSum             CumSum- No Groups 1 Col -Static
#
# The rgt_ set re-runs RollingGroupTick alone on the 11-30 edge image for more samples of the -47% drop.
# It gets its own label so every benchmark within a set has the same sample count.
#
# Each pass emits 43.0, edge, then the RollingGroupTick-only row, so any drift on the host over the run falls on
# all three sets alike.
#
# The adhoc compose sets JAVA_OPTS=-XX:+UseG1GC, which replaces the image default the nightly runs with. Adding
# the rest of those flags here gives the same java.xx.args as the nightly.
#
# TSV columns: run_type, run_label, docker_image, test_package, test_class_list,
#              test_iterations, scale_row_count, distribution, config_options
EXPECTED_COMBOS=33

RTYP='adhoc'
PKG=io.deephaven.benchmark.tests.standard
CLS='RollingGroupTick,S3ParquetMultiCol,SortCombo,AvgBy,CumSum'
ITERS=1
ROWSM=10
DIST=random
OPTS='-Xmx24g -XX:MaxGCPauseMillis=100 -XX:+UseStringDeduplication'

REL_430=ghcr.io/deephaven/server@sha256:77d7d5ad19e82c168f6d40e4cdca87cd80dd8325014e81f8cff20c63d9d03850
EDGE_1130=ghcr.io/deephaven/server@sha256:f38ae1ca23f131f6b8c1157213fed36d2fd97bc326982eda3eb99f897f7a29d6

PASSES=11

# emit <label> <image> <class list>
row() { echo -e "$RTYP\t$1\t$2\t$PKG\t$3\t$ITERS\t$ROWSM\t$DIST\t$OPTS"; }

for i in $(seq ${PASSES}); do
  row outliers_43_0 "$REL_430" "$CLS"
  row outliers_edge_1130 "$EDGE_1130" "$CLS"
  row rgt_edge_1130 "$EDGE_1130" RollingGroupTick
done
