import sqlite3, sys, datetime, zoneinfo

path = sys.argv[1] if len(sys.argv) > 1 else 'tools/seedtime.db'
con = sqlite3.connect(path)
cur = con.cursor()
tz = zoneinfo.ZoneInfo('Asia/Shanghai')


def fmt(ms):
    if not ms:
        return '-'
    return datetime.datetime.fromtimestamp(ms / 1000, tz).strftime('%m-%d %H:%M:%S')


print('=== sessions ===')
for r in cur.execute('select id, plannedMinutes, startedAt, endedAt, actualMillis, status, violationCount, plannedBreakMinutes from sessions order by id'):
    print(f'#{r[0]} plan={r[1]}min start={fmt(r[2])} end={fmt(r[3])} actual={r[4]}ms({r[4]/60000:.1f}min) '
          f'status={r[5]} viol={r[6]} breakPlan={r[7]} wallSpan={(r[3]-r[2])/60000:.1f}min')

print('=== violations ===')
rows = list(cur.execute('select id, sessionId, at, packageName from violations'))
print('count =', len(rows))
for r in rows:
    print(f'#{r[0]} session={r[1]} at={fmt(r[2])} pkg={r[3]}')

print('=== hash chain ===')
prev = 'GENESIS'
ok = True
for r in cur.execute('select id, prevHash, hash from sessions order by id'):
    match = (r[1] == prev)
    ok = ok and match
    print(f'#{r[0]} prevHash{"OK" if match else "MISMATCH"} hash={r[2][:16]}...')
    prev = r[2]
print('chain_intact =', ok)
