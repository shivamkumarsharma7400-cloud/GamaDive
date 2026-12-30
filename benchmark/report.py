"""Usage: python benchmark/report.py [path to a local CSV]. No network."""
import csv
import statistics
import sys
from pathlib import Path

root = Path(__file__).parent
def rows(p):
    with Path(p).open(encoding='utf-8-sig', newline='') as f:
        return list(csv.DictReader(f))

tasks = {r['id']:r for r in rows(root/'tasks.csv')}
results = rows(sys.argv[1] if len(sys.argv)>1 else root/'results.csv')
groups = {'All':[]}
for row in results:
    t = tasks[row['task']]
    if row['completed'] not in ('0','1') or not row['device'] or (row['completed']=='0' and not row['failure']):
        raise ValueError('Incomplete attempt')
    if min(int(row[k]) for k in ('wrong_actions','latency_ms')) < 0:
        raise ValueError('Negative count')
    groups['All'].append(row)
    groups.setdefault((row['device'],t['platform'],t['language'],t['app']),[]).append(row)
for group,sample in groups.items():
    if not sample:
        print(group,'0/0 • unmeasured')
        continue
    successes = sum(int(r['completed']) for r in sample)
    print(group, f'{successes}/{len(sample)} ({successes/len(sample):.1%})',
          'wrong actions',sum(int(r['wrong_actions']) for r in sample),
          'median ms', statistics.median(int(r['latency_ms']) for r in sample),
          'failures',[r['failure'] for r in sample if r['failure']])
