import re, subprocess, sys

ADB = r'D:\develop\platform-tools\adb.exe'
DEVICE = '10AE791CB90024C'

out = subprocess.run([ADB, '-s', DEVICE, 'exec-out', 'run-as', 'com.binbin.seedtime',
                      'ls', '-R', 'files'], capture_output=True, text=True,
                     encoding='utf-8', errors='replace').stdout
print('=== files ===')
print(out)

for path in sys.argv[1:]:
    data = subprocess.run([ADB, '-s', DEVICE, 'exec-out', 'run-as', 'com.binbin.seedtime',
                           'cat', path], capture_output=True).stdout
    print(f'\n=== {path} ({len(data)} bytes) ===')
    for m in re.finditer(rb'[\x20-\x7e\xe4-\xe9\x80-\xbf]{3,}', data):
        try:
            print(' ', m.group().decode('utf-8', 'replace'))
        except Exception:
            pass
