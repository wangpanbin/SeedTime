import json, os

base = os.path.dirname(os.path.abspath(__file__))

with open(os.path.join(base, 'up-ref-fg2c.json'), encoding='utf-8-sig') as f:
    raw = f.read().strip()
obj = json.loads(raw)
if isinstance(obj, str):
    obj = json.loads(obj)
ref = obj['temp_url']

def read(name):
    with open(os.path.join(base, name), encoding='utf-8') as f:
        return f.read()

plan = [('prompt-mo7.txt', 'seedtime-icon-monochrome7'),
        ('prompt-mo8.txt', 'seedtime-icon-monochrome8')]

requests = []
for prompt_file, out_file in plan:
    requests.append({'prompt': read(prompt_file),
                     'aspect_ratio': '1:1', 'area': '2K', 'n': 1,
                     'output_format': 'jpeg', 'output_file': out_file,
                     'reference_images': [{'url': ref,
                                           'mime_type': 'image/png'}]})

path = os.path.join(base, 'icon-request-7.json')
with open(path, 'w', encoding='utf-8') as f:
    json.dump({'requests': requests}, f, ensure_ascii=False, indent=2)
print(path)