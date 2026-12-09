import json, os, sys

base = os.path.dirname(os.path.abspath(__file__))

def load_json(name):
    with open(os.path.join(base, name), encoding='utf-8-sig') as f:
        raw = f.read().strip()
    obj = json.loads(raw)
    if isinstance(obj, str):
        obj = json.loads(obj)
    return obj

fg_ref = load_json('upload-fg.json')['temp_url']
master_ref = load_json('upload-master.json')['temp_url']

def read(name):
    with open(os.path.join(base, name), encoding='utf-8') as f:
        return f.read()

plan = [
    ('prompt-background.txt', 'seedtime-icon-background', None),
    ('prompt-monochrome2.txt', 'seedtime-icon-monochrome2', fg_ref),
    ('prompt-legacy-square.txt', 'seedtime-icon-legacy-square', master_ref),
    ('prompt-legacy-round.txt', 'seedtime-icon-legacy-round', master_ref),
]

requests = []
for prompt_file, out_file, ref in plan:
    item = {'prompt': read(prompt_file),
            'aspect_ratio': '1:1', 'area': '2K', 'n': 1,
            'output_format': 'jpeg', 'output_file': out_file}
    if ref:
        item['reference_images'] = [{'url': ref, 'mime_type': 'image/jpeg'}]
    requests.append(item)

path = os.path.join(base, 'icon-request-2.json')
with open(path, 'w', encoding='utf-8') as f:
    json.dump({'requests': requests}, f, ensure_ascii=False, indent=2)
print(path)