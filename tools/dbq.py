import sqlite3, sys, glob, os

path = sys.argv[1] if len(sys.argv) > 1 else 'tools/seedtime.db'
con = sqlite3.connect(path)
cur = con.cursor()
tables = [r[0] for r in cur.execute("select name from sqlite_master where type='table'")]
print('TABLES:', tables)
for t in tables:
    if t.startswith('sqlite_'):
        continue
    cols = [c[1] for c in cur.execute(f'PRAGMA table_info({t})')]
    n = cur.execute(f'select count(*) from {t}').fetchone()[0]
    print(f'\n== {t} (rows={n}) cols={cols}')
    if n and n <= 12:
        for row in cur.execute(f'select * from {t}'):
            print('  ', row)
