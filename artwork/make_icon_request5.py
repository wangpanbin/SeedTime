import json, os

base = os.path.dirname(os.path.abspath(__file__))

def load_json(name):
    with open(os.path.join(base, name), encoding='utf-8-sig') as f:
        raw = f.read().strip()
    obj = json.loads(raw)
    if isinstance(obj, str):
        obj = json.loads(obj)
    return obj

refs = {
    'ref-fg2': load_json('up-ref-fg2.json')['temp_url'],
    'ref-mo3': load_json('up-ref-mo3.json')['temp_url'],
    'ref-sq2': load_json('up-ref-sq2.json')['temp_url'],
}

def read(name):
    with open(os.path.join(base, name), encoding='utf-8') as f:
        return f.read()

plan = [('prompt-fge.txt', 'seedtime-icon-foreground4', 'ref-fg2'),
        ('prompt-moe.txt', 'seedtime-icon-monochrome5', 'ref-mo3'),
        ('prompt-rdc.txt', 'seedtime-icon-legacy-round3', 'ref-sq2')]

requests = []
for prompt_file, out_file, ref_tag in plan:
    requests.append({'prompt': read(prompt_file),
                     'aspect_ratio': '1:1', 'area': '2K', 'n': 1,
                     'output_format': 'jpeg', 'output_file': out_file,
                     'reference_images': [{'url': refs[ref_tag],
                                           'mime_type': 'image/png'}]})

path = os.path.join(base, 'icon-request-5.json')
with open(path, 'w', encoding='utf-8') as f:
    json.dump({'requests': requests}, f, ensure_ascii=False, indent=2)
print(path)