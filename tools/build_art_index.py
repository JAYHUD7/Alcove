"""
Builds app/src/main/assets/artindex.bin from TheGamesDB's public database dump
(https://cdn.thegamesdb.net/json/database-latest.json, no API key needed).

The dump is ~150 MB, far too big for every device to download, so we ship a compact index of just
what the scraper needs: which game id matches a title on each system, and which HD images exist.
Images themselves are fetched on demand from cdn.thegamesdb.net.

Line format (tab separated):
  platform  normalized-title  tgdb-id  year  fanart-suffixes  logo(0/1)  boxart-front-suffix  screenshot-suffixes
e.g. ps2  jak and daxter precursor legacy  4865  2001  1,2,3,4  1  1  1

Usage:  python tools/build_art_index.py path/to/database-latest.json
The normalize() rules MUST match ArtIndex.normalize() in Scraper.kt.
"""
import gzip, json, re, sys, unicodedata

# TheGamesDB platform id -> Alcove platform ids (verified with anchor titles per system)
TGDB = {
    1: ['pc', 'dos', 'scummvm', 'ports'], 4916: ['android', 'ports'],
    7: ['nes'], 4936: ['fds'], 6: ['snes'], 3: ['n64', 'ports'], 4: ['gb'], 41: ['gbc'], 5: ['gba'], 8: ['nds'],
    4912: ['3ds'], 2: ['gc', 'ports'], 9: ['wii'], 38: ['wiiu'], 4971: ['switch'], 4918: ['vb'],
    10: ['psx', 'ports'], 11: ['ps2', 'ports'], 13: ['psp'], 39: ['psvita'], 12: ['ports'],
    4949: ['sg1000'], 35: ['sms'], 18: ['genesis'], 21: ['segacd'], 33: ['32x'], 20: ['gg'], 17: ['saturn'], 16: ['dreamcast'],
    34: ['pce'], 4923: ['ngpc', 'ngp'], 24: ['arcade'], 4956: ['neocd'], 23: ['arcade'],
    22: ['atari2600'], 26: ['atari5200'], 27: ['atari7800'], 4924: ['lynx'], 28: ['jaguar'],
    4926: ['wsc', 'ws'], 4925: ['ws'], 31: ['coleco'], 32: ['intv'], 4939: ['vectrex'], 25: ['3do'],
    4929: ['msx'], 40: ['c64'], 4911: ['amiga'],
}

def normalize(t: str) -> str:
    t = unicodedata.normalize('NFKD', t)
    t = ''.join(c for c in t if not unicodedata.combining(c)).lower()
    t = re.sub(r'\([^)]*\)|\[[^\]]*\]', ' ', t)          # (USA) [!] (Rev 1)
    t = t.replace('&', ' and ')
    t = re.sub(r'^(.*), (the|a|an)\b', r'\2 \1', t)       # "Legend of Zelda, The" -> "the legend of zelda"
    t = re.sub(r'[^a-z0-9]+', ' ', t)
    words = [w for w in t.split() if w not in ('the', 'a', 'an')]
    return ' '.join(words)

def suffix(filename):   # "fanart/4865-2.jpg" -> "2"; "clearlogo/4865.png" -> ""
    m = re.search(r'-(\d+)\.\w+$', filename)
    return m.group(1) if m else ''

def main(path):
    d = json.load(open(path, encoding='utf-8'))
    imgs = d['include']['boxart']['data']
    rows = set()
    for g in d['data']['games']:
        ours = TGDB.get(g['platform'])
        if not ours: continue
        im = imgs.get(str(g['id']), [])
        fan = [suffix(i['filename']) for i in im if i['type'] == 'fanart'][:6]
        logo = any(i['type'] == 'clearlogo' for i in im)
        box = next((suffix(i['filename']) for i in im if i['type'] == 'boxart' and i.get('side') == 'front'), '')
        shots = [suffix(i['filename']) for i in im if i['type'] == 'screenshot'][:4]
        if not (fan or logo or box or shots): continue
        year = (g.get('release_date') or '')[:4]
        names = [g['game_title']] + [a for a in (g.get('alternates') or []) if isinstance(a, str)]
        for name in names:
            n = normalize(name)
            if not n: continue
            for p in ours:
                rows.add('\t'.join([p, n, str(g['id']), year, ','.join(fan), '1' if logo else '0', box, ','.join(shots)]))
    out = 'app/src/main/assets/artindex.bin'
    with gzip.open(out, 'wt', encoding='utf-8', compresslevel=9) as f:
        for r in sorted(rows): f.write(r + '\n')
    print(len(rows), 'rows ->', out)

if __name__ == '__main__':
    main(sys.argv[1])
