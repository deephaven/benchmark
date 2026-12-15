# Copyright (c) 2023-2026 Deephaven Data Labs and Patent Pending 
#
# Supporting Deephaven queries to use the benchmark_snippet to investigate changes between nightly benchmarks
# - Make two tables; one cryptic and small, the other clearer with more rows
# Requirements: Deephaven 0.23.0 or greater

from urllib.request import urlopen; import os
root = 'file:///nfs' if os.path.exists('/nfs/deephaven-benchmark') else 'https://storage.googleapis.com'
with urlopen(root + '/deephaven-benchmark/benchmark_tables.dh.py') as r:
    benchmark_storage_uri_arg = root + '/deephaven-benchmark'
    benchmark_category_arg = 'nightly'  # release | nightly
    benchmark_max_sets_arg = 200
    benchmark_actor_filter_arg = 'deephaven'
    benchmark_set_filter_arg = '[0-9]{4}([-][0-9]{2}){2}'  # yyyy-mm-dd
    benchmark_load_metrics_arg = False  # Metrics are not used for publish
    exec(r.read().decode(), globals(), locals())

# Used to provide platform (e.g. hardware, jvm version) for SVG footer during publish
platform_details = bench_platforms.sort_descending(['set_id']).group_by(['set_id']).first_by().ungroup()

# Return a table containing only non-obsolete benchmarks having at least two of the most recent versions
# Candidate for pulling up into deephaven_tables.py
def latest_comparable_benchmarks(filter_table):
    latest_benchmark_names = bench_results_sets.view([
        'set_id','benchmark_name'
    ]).group_by(['set_id']).sort_descending(['set_id']).first_by().ungroup()

    new_benchmark_names = bench_results_sets.where_in(
        latest_benchmark_names,['benchmark_name=benchmark_name']
    ).group_by(['benchmark_name']).where(['len(op_rate) < 2']).ungroup()

    results_tbl = filter_table.where_in(
        latest_benchmark_names,['benchmark_name']  # Exclude obsolete benchmarks
    ).where_not_in(
        new_benchmark_names,['benchmark_name']  # Exclude single-version benchmarks
    )
    return results_tbl
    
bench_results = latest_comparable_benchmarks(bench_results_sets)

# Get static benchmarks and compare to last 7 days and previous release
nightly_score = bench_results.sort_descending(['benchmark_name','timestamp','deephaven_version','origin']) \
    .group_by(['benchmark_name','deephaven_version','origin']) \
    .head_by(2, ['benchmark_name','origin']) \
    .group_by(['benchmark_name','origin']) \
    .update(['all_rates=vec(concat(op_rate[0],op_rate[1]))',
        'all_past_rates=all_rates.subVector(1,len(all_rates))',
        'past_7_rates=all_past_rates.subVector(0,7)', 
        'last_7_prev_vers_rates=op_rate[1]!=null ? op_rate[1].subVector(0,7) : op_rate[0].subVector(Math.max(1L,len(op_rate[0])-7),len(op_rate[0]))',
        'op_rate=all_rates[0]','var_rate=rstd(past_7_rates)',
        'avg_rate=avg(past_7_rates)','prev_vers_avg_rate=avg(last_7_prev_vers_rates)',
        'score=tscore(op_rate,past_7_rates)',
        'prev_vers_score=tscore(op_rate,last_7_prev_vers_rates)',
        'prob=tprob(score,past_7_rates)'])

# Major version of the previous release used for Since_Release (e.g. 42.6 -> 42)
def major_version(version) -> str:
    return version.split('.')[0]

nightly_release = nightly_score.view(['Release=(String)deephaven_version[1]']) \
    .where(['!isNull(Release)']) \
    .update(['Release=major_version(Release)']) \
    .count_by('Count', ['Release']) \
    .sort_descending(['Count']) \
    .head(1)

nightly_worst_score_large = nightly_score \
    .view(['Benchmark=benchmark_name',
        'Variability=var_rate/100','Rate=op_rate',
        'Change=gain(avg_rate,op_rate)/100',
        'Since_Release=gain(prev_vers_avg_rate,op_rate)/100',
        'Score=score','Score_Prob=prob']) \
    .sort(['Score']) \
    .head(20) \
    .format_columns(['Variability=Decimal(`0.0%`)','Rate=Decimal(`###,##0`)',
        'Change=Decimal(`0.0%`)','Since_Release=Decimal(`0.0%`)',
        'Score=Decimal(`0.0`)','Score_Prob=Decimal(`0.00%`)'])

def benchname(name) -> str:
    btype = 'S' if name.endswith('-Static') else 'I'
    name = name.replace(' -Static','').replace(' -Inc','')
    name = name[:55]  # Same max as Names.maxBenchmarkBaseLength
    return btype  + ' ' + name

# Shorten a rate to 3 significant digits with a K, M or B suffix (e.g. 4,477,611 -> 4.48M) to keep the table narrow
def short_rate(rate) -> str:
    value = float(rate)
    for unit in ['', 'K', 'M', 'B']:
        decimals = 0 if not unit or value >= 99.95 else 1 if value >= 9.995 else 2
        text = f'{value:.{decimals}f}'
        if float(text) < 1000 or unit == 'B':
            return text + unit
        value /= 1000

nightly_worst_score_small = nightly_worst_score_large \
    .head(20) \
    .view(['Benchmark=benchname(Benchmark)','Dif7d=Change',
        'Rate=short_rate(Rate)','DifRls=Since_Release','Scr=Score','Var7d=Variability','pval=Score_Prob']) \
    .format_columns(['Dif7d=Decimal(`0.0%`)','Var7d=Decimal(`0.0%`)',
        'DifRls=Decimal(`0.0%`)','Scr=Decimal(`0.0`)','pval=Decimal(`0.00%`)'])

nightly_best_score_large = nightly_score \
    .view(['Benchmark=benchmark_name',
        'Variability=var_rate/100','Rate=op_rate',
        'Change=gain(avg_rate,op_rate)/100',
        'Since_Release=gain(prev_vers_avg_rate,op_rate)/100',
        'Score=score','Score_Prob=prob']) \
    .sort_descending(['Score']) \
    .head(20) \
    .format_columns(['Variability=Decimal(`0.0%`)','Rate=Decimal(`###,##0`)',
        'Change=Decimal(`0.0%`)','Since_Release=Decimal(`0.0%`)',
        'Score=Decimal(`0.0`)','Score_Prob=Decimal(`0.00%`)'])

nightly_best_score_small = nightly_best_score_large \
    .head(20) \
    .view(['Benchmark=benchname(Benchmark)','Dif7d=Change',
        'Rate=short_rate(Rate)','DifRls=Since_Release','Scr=Score','Var7d=Variability','pval=Score_Prob']) \
    .format_columns(['Dif7d=Decimal(`0.0%`)','Var7d=Decimal(`0.0%`)',
        'DifRls=Decimal(`0.0%`)','Scr=Decimal(`0.0`)','pval=Decimal(`0.00%`)'])

bench_results = bench_metrics = bench_platforms = bench_metrics_diff = None
bench_results_change = bench_results_diff = None

