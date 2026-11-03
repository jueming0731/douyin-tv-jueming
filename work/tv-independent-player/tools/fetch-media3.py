#!/usr/bin/env python3
"""Fetch hash-pinned official artifacts only. Does not run code or change proxy/TLS configuration."""
import argparse,hashlib,json,urllib.request
from pathlib import Path
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--output',type=Path,required=True);args=p.parse_args()
args.output.mkdir(parents=True,exist_ok=True)
for item in json.loads((Path(__file__).resolve().parents[1]/'media3-dependencies.json').read_text()):
    url=item['url'];target=args.output/url.rsplit('/',1)[-1]
    if not target.exists() or hashlib.sha256(target.read_bytes()).hexdigest()!=item['sha256']:
        data=urllib.request.urlopen(url,timeout=60).read()
        if hashlib.sha256(data).hexdigest()!=item['sha256']:raise SystemExit('Checksum mismatch: '+item['coordinate'])
        target.write_bytes(data)
    print('Verified '+item['coordinate'])
