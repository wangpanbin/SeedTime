import json, os

base = os.path.dirname(os.path.abspath(__file__))

def load_json(name):
    with open(os.path.join(base, name), encoding='utf-8-sig') as f:
        raw = f.read().strip()
    obj = json.loads(raw)
    if isinstance(obj, str):
        obj = json.loads(obj)
    return obj

master_ref = load_json('upload-master.json')['temp_url']
fg_ref = load_json('upload-fg.json')['temp_url']

def read(name):
    with open(os.path.join(base, name), encoding='utf-8') as f:
        return f.read()

plan = [
    ('prompt-fg2.txt', 'seedtime-icon-foreground2', fg_ref),
    ('prompt-mo2.txt', 'seedtime-icon-monochrome3', fg_ref),
    ('prompt-sq2.txt', 'seedtime-icon-legacy-square2', master_ref),
    ('prompt-rd2.txt', 'seedtime-icon-legacy-round2', master_ref),
]

requests = []
for prompt_file, out_file, ref in plan:
    requests.append({'prompt': read(prompt_file),
                     'aspect_ratio': '1:1', 'area': '2K', 'n': 1,
                     'output_format': 'jpeg', 'output_file': out_file,
                     'reference_images': [{'url': ref,
                                           'mime_type': 'image/jpeg'}]})

path = os.path.join(base, 'icon-request-3.json')
with open(path, 'w', encoding='utf-8') as f:
    json.dump({'requests': requests}, f, ensure_ascii=False, indent=2)
print(path)