# Copyright (c) 2023-2026 Deephaven Data Labs and Patent Pending 
#
# Deephaven query to run against historical benchmark data stored in GCloud bucket and produce
# some useful correlated tables
# Requirements: Deephaven 0.32.0 or greater

import os, re, glob, jpy, time, shutil
import deephaven.dtypes as dht
from deephaven import read_csv, merge, agg, empty_table
from urllib.request import urlopen
from urllib.error import HTTPError
from numpy import typing as npt
from concurrent.futures import ThreadPoolExecutor

download_threads = 16

# Convert the given name to a name suitable for a DH column name
def normalize_name(name):
    name = name.replace('/','__')
    return re.sub('[^A-Za-z0-9_$]', '_', name)

# Get the latest GCloud run_ids for the benchmark category up to max_runs
def get_remote_children(parent_uri, category, max_runs=10):
    run_ids = []
    search_uri = parent_uri + '?delimiter=/&prefix=' + category + '/' + '&max-keys=10000'
    with urlopen(search_uri) as r:
        text = r.read().decode()
        for run_id in re.findall('<Prefix>{}/([^/><]+)/</Prefix>'.format(category), text, re.MULTILINE):
            run_ids.append(run_id)
    run_ids.sort(reverse=True)
    return run_ids[:max_runs]
    
# Get the file-based children of the given parent/category directory
def get_local_children(parent_uri, category, max_runs=10):
    run_ids = []
    root_path = parent_uri.replace('file:///','/')
    for run_id in os.listdir(os.path.normpath(os.path.join(root_path, category))):
        run_ids.append(run_id)
    run_ids.sort(reverse=True)
    return run_ids[:max_runs]
    
# Get the children of the given storage/category uri
def get_children(storage_uri, category, max_runs):
    if storage_uri.startswith('http'):
        return get_remote_children(storage_uri, category, max_runs)
    else: 
        return get_local_children(storage_uri, category, max_runs)
        
def get_run_paths(storage_uri, category, actor_filter, set_filter, max_sets):
    set_matcher = re.compile(set_filter)
    actor_matcher = re.compile(actor_filter)
    run_matcher = re.compile('run-[0-9A-Za-z]+')
    benchmark_sets = []
    for actor in get_children(storage_uri, category, 1000):
        if actor_matcher.match(actor): 
            for set_label in get_children(storage_uri, category + '/' + actor, 1000):
                if set_matcher.match(set_label): 
                    benchmark_sets.append(actor + '/' + set_label)
    benchmark_sets.sort(reverse=True)
    benchmark_sets = benchmark_sets[:max_sets]
    with ThreadPoolExecutor(max_workers=download_threads) as pool:
        set_children = list(pool.map(lambda s: get_children(storage_uri, category + '/' + s, 1000), benchmark_sets))
    benchmark_runs = []
    for set_path, run_ids in zip(benchmark_sets, set_children):
        for run_id in run_ids:
            if run_matcher.match(run_id): 
                benchmark_runs.append(set_path + '/' + run_id)
    return benchmark_runs

# Cache an HTTP url into a local directory and return the local path  
def cache_remote_csv(uri):
    try:
        out_path = re.sub('^http.*/deephaven-benchmark/', '/data/deephaven-benchmark/', uri)
        os.makedirs(os.path.dirname(out_path), mode=0o777, exist_ok=True)
    except Exception as ex:
        print('Error downloading file:', out_path, ':', ex)
        return uri
    out_path_gz = out_path + '.gz'
    if os.path.exists(out_path_gz): return out_path_gz
    if os.path.exists(out_path): return out_path
    try:
        download_file(uri + '.gz', out_path_gz)
        print('Cache', uri + '.gz')
        return out_path_gz
    except HTTPError as ex:
        if ex.code != 404: raise RuntimeError('Failed to cache file: ' + uri + '.gz') from ex
    try:
        download_file(uri, out_path)
        print('Cache', uri)
        return out_path
    except Exception as ex:
        raise RuntimeError('Failed to cache file: ' + uri + ' (no .gz or plain csv)') from ex

# Download to a temp file first so an interrupted download never leaves a partial file in the cache.
# Retry transient failures, but not a 404 (missing file)
def download_file(uri, out_path, attempts=3):
    tmp_path = out_path + '.part'
    for attempt in range(attempts):
        try:
            with urlopen(uri, timeout=60) as r, open(tmp_path, 'wb') as f:
                shutil.copyfileobj(r, f)
                expected_length = r.headers.get('Content-Length')
                if expected_length is not None and f.tell() < int(expected_length):
                    raise OSError('Incomplete download: ' + uri)
            os.replace(tmp_path, out_path)
            return
        except Exception as ex:
            if attempt == attempts - 1 or (isinstance(ex, HTTPError) and ex.code == 404): raise
            print('Retry download:', uri, ':', ex)
        finally:
            if os.path.exists(tmp_path): os.remove(tmp_path)
        time.sleep(2 ** attempt)

# Read csv into a table (Currently, pandas is used for gzipped csv)
def dh_read_csv(uri, convert_func):
    uri = uri.replace('file:///','/')
    uri = cache_remote_csv(uri) if uri.startswith('http') else uri
    if uri.endswith('.gz'):
        tbl = convert_func(read_csv(uri))
        print('Load ' + uri)
        return tbl
    try:
        tbl = read_csv(uri + '.gz')
        tbl = convert_func(tbl)
        print('Load ' + uri + '.gz')
    except Exception:
        tbl = read_csv(uri)
        tbl = convert_func(tbl)
        print('Load ' + uri)
    return tbl

# Merge together benchmark runs from the GCloud bucket for the same csv (e.g. benchmark_results.csv)
def merge_run_tables(parent_uri, run_ids, category, csv_file_name, convert_func):
    table_uris = [parent_uri + '/' + category + '/' + run_id + '/' + csv_file_name for run_id in run_ids]
    if parent_uri.startswith('http'):
        with ThreadPoolExecutor(max_workers=download_threads) as pool:
            list(pool.map(cache_remote_csv, table_uris))
    tables = []
    for run_id, table_uri in zip(run_ids, table_uris):
        table_csv = dh_read_csv(table_uri, convert_func)
        set_id = os.path.dirname(run_id)
        run_id = os.path.basename(run_id)
        table_csv = table_csv.update_view(['set_id = "' + set_id + '"', 'run_id = "' + run_id + '"'])
        tables.append(table_csv)
    return merge(tables)

# Do any conversions of type or column name needed from benchmark-results.csv
def convert_result(table):
    return table.view(['benchmark_name','origin','timestamp=(long)timestamp','test_duration=(double)test_duration',
        'op_duration=(double)op_duration','op_rate=(long)op_rate','row_count=(long)row_count'])
        
# Do any conversions of type or column name needed from benchmark-metrics.csv
def convert_metric(table):
    return table.view(['benchmark_name','origin','timestamp=(long)timestamp','name',
        'value=(double)value','note'])
        
# Do any conversions of type or column name needed from benchmark-platform.csv
def convert_platform(table):
    return table.view(['origin','name','value'])
    
def get_default_actor_filter(category):
    if category in ['release','nightly','compare']: return 'deephaven'
    return '.*'
    
def get_default_set_filter(category):
    if category in ['release','compare']: return '[0-9]{2}[.][0-9]{3}[.][0-9]{2}'  # ##.###.##
    if category in ['nightly']: return '[0-9]{4}([-][0-9]{2}){2}'  # yyyy-mm-dd
    return '.+'

# Load standard tables from GCloud or local storage according to category
default_storage_uri = 'https://storage.googleapis.com/deephaven-benchmark'
default_category = 'adhoc'
default_max_sets = 100
default_history_runs = 5
default_platform_props = []
default_metric_props = []

storage_uri = benchmark_storage_uri_arg if 'benchmark_storage_uri_arg' in globals() else default_storage_uri
category = benchmark_category_arg if 'benchmark_category_arg' in globals() else default_category
max_sets = benchmark_max_sets_arg if 'benchmark_max_sets_arg' in globals() else default_max_sets
history_runs = benchmark_history_runs_arg if 'benchmark_history_runs_arg' in globals() else default_history_runs
actor_filter = benchmark_actor_filter_arg if 'benchmark_actor_filter_arg' in globals() else get_default_actor_filter(category)
set_filter = benchmark_set_filter_arg if 'benchmark_set_filter_arg' in globals() else get_default_set_filter(category)
platform_props = benchmark_platform_props_arg if 'benchmark_platform_props_arg' in globals() else default_platform_props
metric_props = benchmark_metric_props_arg if 'benchmark_metric_props_arg' in globals() else default_metric_props
load_metrics = benchmark_load_metrics_arg if 'benchmark_load_metrics_arg' in globals() else True

print('Running:', {'storage_uri':storage_uri,'category':category,'max_sets':max_sets,'history_runs':history_runs,
    'actor_filter':actor_filter,'set_filter':set_filter,'platform_props':platform_props,'metric_props':metric_props,
    'load_metrics':load_metrics})


run_ids = get_run_paths(storage_uri, category, actor_filter, set_filter, max_sets)
bench_results = merge_run_tables(storage_uri, run_ids, category, 'benchmark-results.csv', convert_result)
bench_metrics = merge_run_tables(storage_uri, run_ids, category, 'benchmark-metrics.csv', convert_metric) if load_metrics \
    else empty_table(0).update(['benchmark_name=(String)null','origin=(String)null','timestamp=(long)0','name=(String)null',
        'value=(double)0','note=(String)null','set_id=(String)null','run_id=(String)null'])
bench_platforms = merge_run_tables(storage_uri, run_ids, category, 'benchmark-platform.csv', convert_platform)

# Add columns for the specified platform properties
def add_platform_values(table, pnames=[], cnames = []):
    pnames = list(dict.fromkeys(pnames))
    for pname in pnames:
        new_pname = normalize_name(pname)
        cnames.append(new_pname)
        single_platforms = bench_platforms.where(['name=pname']).first_by(['set_id','run_id','origin'])
        table = table.natural_join(
            single_platforms, on=['set_id','run_id','origin'], joins=[new_pname+'=value']
        )
    return table

# Add columns for the specified metric properties
def add_metric_values(table, pnames=[], cnames=[]):
    pnames = list(dict.fromkeys(pnames))
    for pname in pnames:
        new_pname = normalize_name(pname)
        cnames.append(new_pname)
        single_metrtics = bench_metrics.where(['name=pname']).first_by(['benchmark_name','set_id','run_id','origin'])
        table = table.natural_join(
            single_metrtics, on=['benchmark_name','set_id','run_id','origin'], joins=[new_pname+'=value']
        )
    return table

import statistics, math
def rstd(rates) -> float:
    rates = [i for i in rates if i >= 0]
    if len(rates) < 2: return 0.0
    mean = statistics.mean(rates)
    return (statistics.stdev(rates) * 100.0 / mean) if mean != 0 else 0.0

# Regularized incomplete beta function, used for the Student t probability (Numerical Recipes 6.4)
def _betacf(a, b, x):
    tiny, eps = 1e-300, 3e-16
    qab, qap, qam = a + b, a + 1.0, a - 1.0
    c, d = 1.0, 1.0 - qab * x / qap
    d = 1.0 / (d if abs(d) > tiny else tiny)
    h = d
    for m in range(1, 300):
        m2 = 2 * m
        aa = m * (b - m) * x / ((qam + m2) * (a + m2))
        d = 1.0 + aa * d; d = 1.0 / (d if abs(d) > tiny else tiny)
        c = 1.0 + aa / c; c = c if abs(c) > tiny else tiny
        h *= d * c
        aa = -(a + m) * (qab + m) * x / ((a + m2) * (qap + m2))
        d = 1.0 + aa * d; d = 1.0 / (d if abs(d) > tiny else tiny)
        c = 1.0 + aa / c; c = c if abs(c) > tiny else tiny
        delta = d * c
        h *= delta
        if abs(delta - 1.0) < eps: break
    return h

def _betai(a, b, x):
    if x <= 0.0: return 0.0
    if x >= 1.0: return 1.0
    lbt = math.lgamma(a + b) - math.lgamma(a) - math.lgamma(b) + a * math.log(x) + b * math.log(1.0 - x)
    if x < (a + 1.0) / (a + b + 2.0): return math.exp(lbt) * _betacf(a, b, x) / a
    return 1.0 - math.exp(lbt) * _betacf(b, a, 1.0 - x) / b

# Score one rate against the rates before it. The baseline mean and standard deviation come from a few samples,
# so the score follows a Student t distribution with n - 1 degrees of freedom when nothing has changed
def tscore(rate, rates) -> float:
    rates = [i for i in rates if i >= 0]
    n = len(rates)
    if n < 2: return 0.0
    std = statistics.stdev(rates)
    return ((rate - statistics.mean(rates)) / (std * math.sqrt(1.0 + 1.0 / n))) if std != 0 else 0.0

# Two-sided probability of a tscore at least this large when nothing has changed, for the same baseline rates
def tprob(tscore, rates) -> float:
    dof = len([i for i in rates if i >= 0]) - 1
    if dof < 1: return 1.0
    return _betai(dof / 2.0, 0.5, dof / (dof + tscore * tscore))

# Superseded by tscore/tprob. Kept so queries that load this file from the bucket keep working until they move over
def zscore(rate, rates) -> float:
    rates = [i for i in rates if i >= 0]
    std = statistics.pstdev(rates)
    return ((rate - statistics.mean(rates)) / std) if std != 0 else 0.0

def zprob(zscore) -> float:
    lower = -abs(zscore)
    upper = abs(zscore)
    return 1 - (statistics.NormalDist().cdf(upper) - statistics.NormalDist().cdf(lower))

from array import array
def rchange(rates) -> float:
    rates = array('l', rates)
    if(len(rates) < 2): return 0.0
    m = statistics.mean(rates[:-1])
    return (rates[-1] - m) / m * 100.0

def gain(start, end) -> float:
    return (end - start) / start * 100.0

def format_rates(rates):
    return ' '.join("{:,}".format(r) for r in rates)

def truncate(text, size):
    return text[:size]

def mid_item(arr):
    n = len(arr)
    return arr[n // 2]

def last_item(arr):
    return arr[-1]

def merge_arrays(type_str, arrs):
    final_arr = []
    for arr in arrs:
        for i in arr.copyToArray():
            final_arr.append(i)
    return jpy.array(type_str, final_arr)

# Create a table showing percentage variability and change in rates

## Reduce the runs in each set to one row
bench_results_sets = bench_results.sort(['benchmark_name','origin','set_id','op_rate']) \
    .group_by(['benchmark_name','origin','set_id']) \
    .view([
        'benchmark_name','origin','timestamp=(long)mid_item(timestamp)','test_duration=(double)mid_item(test_duration)',
        'set_op_rates=op_rate','op_duration=(double)mid_item(op_duration)','op_rate=(long)mid_item(op_rate)','row_count=(long)mid_item(row_count)',
        'variability=(float)rstd(set_op_rates)','set_id','run_id=(String)mid_item(run_id)','set_count=count(set_op_rates)'
    ])

## Attach columns for specified metrics and platform properties
local_platform_props = []
local_metric_props = []
bench_results_sets = add_platform_values(bench_results_sets, ['deephaven.version'] + platform_props, local_platform_props)
bench_results_sets = add_metric_values(bench_results_sets, metric_props, local_metric_props)

# Create a table showing rate changes between sets
local_platform_props = [p + '=last_item(' + p + ')' for p in local_platform_props]
local_metric_props = [p + '=last_item(' + p + ')' for p in local_metric_props]
bench_results_change = bench_results_sets.sort(['benchmark_name','origin','set_id']) \
    .tail_by(10, ['benchmark_name','origin']) \
    .group_by(['benchmark_name','origin']) \
    .view(['benchmark_name','origin','timestamp=last_item(timestamp)'] + local_platform_props + local_metric_props +
        ['test_duration=last_item(test_duration)','op_duration=last_item(op_duration)','op_rate=last_item(op_rate)',
        'set_op_rates=(long[])merge_arrays("long",set_op_rates)','op_rate_variability=(float)rstd(set_op_rates)',
        'op_rate_change=(float)rchange(set_op_rates)','set_id'
    ])


