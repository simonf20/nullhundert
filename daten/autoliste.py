"""Baut die Autoliste aus dem niederländischen Zulassungsregister (RDW, gemeinfrei CC0).

Aus Millionen einzelner Autos wird je Marke, Modell, Baujahr und Motor eine Zeile. Kennzeichen bleiben draußen.

liste/marken.json   {"stand": "2026-12-28", "marken": [["audi", "Audi"], ...]}
liste/audi.json     [["RS 3 Sportback", [[Baujahr, Antrieb, Hubraum, kW, kW elektrisch, kg, Breite cm, Höhe cm], ...]], ...]
Antrieb: B Benzin, D Diesel, E Elektro, G Gas, H Hybrid, W Wasserstoff. Leere Werte sind 0.
"""
import datetime, json, os, re, sys, time, unicodedata, urllib.parse, urllib.request
from collections import Counter, defaultdict
import duckdb

SOURCE = 'https://opendata.rdw.nl/resource/'
OUT = 'liste'
MIN_VARIANT = 3  # seltenere Einträge sind meist Tippfehler oder Umbauten
MIN_MODEL = 10
MIN_MAKE = 150
MILD_KW = 20  # schwächere E-Motoren unterstützen nur, das bleibt ein Benziner oder Diesel

SAME_MAKE = {
    'VW': 'VOLKSWAGEN', 'TESLA MOTORS': 'TESLA', 'BMW I': 'BMW', 'FORD-CNG-TECHNIK': 'FORD', 'QUATTRO': 'AUDI',
    'MERCEDES-AMG': 'MERCEDES-BENZ', 'DAIMLER BENZ': 'MERCEDES-BENZ', 'DAIMLERCHRYSLER AG': 'MERCEDES-BENZ',
    'MICRO COMPACT CAR': 'SMART', 'MICRO COMPACT CAR SMART': 'SMART', 'LADA-VAZ': 'LADA', 'DS AUTOMOBILES': 'DS',
    'JAGUAR CARS': 'JAGUAR', 'AUTOMOBILI LAMBORGHINI S.': 'LAMBORGHINI', 'ALPINE-RENAULT': 'ALPINE', 'MC LAREN': 'MCLAREN',
    'AUTO BIANCHI': 'AUTOBIANCHI', 'G.M.C.': 'GMC', 'ROLLS ROYCE': 'ROLLS-ROYCE',
}
MAKE_NAMES = {'CITROEN': 'Citroën', 'SKODA': 'Škoda', 'KIA': 'Kia', 'LYNK&CO': 'Lynk & Co', 'SEAT': 'SEAT', 'MINI': 'MINI', 'MCLAREN': 'McLaren', 'XPENG': 'XPENG', 'SSANGYONG': 'SsangYong', 'DFSK': 'DFSK'}
WORDS = {'XDRIVE': 'xDrive', 'SDRIVE': 'sDrive', 'EDRIVE': 'eDrive', 'E-TRON': 'e-tron', 'TFSI': 'TFSI', 'QUATTRO': 'quattro'}


def load(dataset, file, select, where=None):
    params = {'$select': select, '$limit': 30_000_000}
    if where:
        params['$where'] = where
    url = SOURCE + dataset + '.csv?' + urllib.parse.urlencode(params)
    for attempt in range(3):
        try:
            with urllib.request.urlopen(url, timeout=600) as r, open(file, 'wb') as out:
                while block := r.read(1 << 20):
                    out.write(block)
            return
        except OSError as e:
            print(f'{file}, Versuch {attempt + 1}: {e}', flush=True)
            time.sleep(60)
    sys.exit(f'{file} ließ sich nicht laden')


def pretty(text):
    def word(w):
        if w in WORDS:
            return WORDS[w]
        return '-'.join(p.capitalize() if len(p) > 3 and p.isalpha() else p for p in w.split('-'))
    return ' '.join(word(w) for w in text.split())


def clean(name, make):
    """Entfernt Marke, Typnummern und Leistungsangaben, die in alten Einträgen im Namen stehen."""
    name = re.sub(r'[,;*"()]+', ' ', name.replace('\ufffd', 'E'))
    name = re.sub(r'^\s*(\d{5,}\w*\s+)+', '', name)
    name = re.sub(r'[\s.]\d+([.,]\d+)?\s?KW\b.*$', '', name)
    name = re.sub(r'\s(U9|E2|K6)\b', '', name)  # alte Abgasschlüssel
    for prefix in (make, make.replace('-', ' '), make.split('-')[0].split(' ')[0]):
        if name.strip().startswith(prefix + ' '):
            name = name.strip()[len(prefix):]
    return re.sub(r'\s+', ' ', name).strip(' -.')


def drive(fuel, kw_e):
    if 'Waterstof' in fuel:
        return 'W'
    if fuel == 'Elektriciteit':
        return 'E'
    if 'Elektriciteit' in fuel and (kw_e or 0) >= MILD_KW:
        return 'H'
    return 'D' if 'Diesel' in fuel else 'B' if 'Benzine' in fuel or 'Alcohol' in fuel else 'G'


load('m9d7-ebf2', 'autos.csv', 'kenteken,merk,handelsbenaming,inrichting,datum_eerste_toelating,cilinderinhoud,massa_rijklaar,breedte,hoogte_voertuig', "voertuigsoort='Personenauto'")
load('8ys7-d773', 'antrieb.csv', 'kenteken,brandstof_omschrijving,nettomaximumvermogen,netto_max_vermogen_elektrisch')

db = duckdb.connect()
groups = db.execute("""
with antrieb as (
  select kenteken, string_agg(distinct brandstof_omschrijving, '+') as fuel,
    max(try_cast(nettomaximumvermogen as double)) as kw, max(try_cast(netto_max_vermogen_elektrisch as double)) as kw_e
  from read_csv('antrieb.csv', all_varchar=true, header=true) group by kenteken)
select upper(trim(merk)), upper(trim(handelsbenaming)), try_cast(left(datum_eerste_toelating, 4) as int) as year, fuel,
  coalesce(try_cast(cilinderinhoud as int), 0) as ccm, round(kw)::int as kw, round(kw_e)::int as kw_e,
  median(try_cast(massa_rijklaar as int)) as kg, count(*) as n,
  median(case when try_cast(breedte as double) between 120 and 230 then try_cast(breedte as double) end) as width,
  median(case when try_cast(hoogte_voertuig as double) between 95 and 230 then try_cast(hoogte_voertuig as double) end) as height
from read_csv('autos.csv', all_varchar=true, header=true) join antrieb using (kenteken)
where merk is not null and handelsbenaming is not null and fuel is not null and year >= 1950
  and lower(coalesce(inrichting, '')) not in ('kampeerwagen', 'lijkwagen', 'ambulance', 'brandweerwagen', 'gepantserd voertuig')
group by 1, 2, 3, 4, 5, 6, 7
""").fetchall()

spellings = defaultdict(Counter)
variants = defaultdict(list)
for make, name, year, fuel, ccm, kw, kw_e, kg, n, width, height in groups:
    make = SAME_MAKE.get(make, make)
    name = clean(name, make)
    kind = drive(fuel, kw_e)
    kw, kw_e = (kw_e or kw or 0, 0) if kind == 'E' else (kw or 0, kw_e or 0 if kind == 'H' else 0)
    if not name or not 3 <= kw <= 2000 or not kg or not 300 <= kg <= 5000:
        continue
    # „RS3“ und „RS 3“ sind dasselbe Modell
    model = (make, re.sub(r'[^A-Z0-9]', '', name) or name)
    spellings[model][name] += n
    variants[model, (year, kind, ccm if kind != 'E' else 0, kw, kw_e)].append((kg, n, width, height))

def mean(rows, column):
    known = [(r[column], r[1]) for r in rows if r[column]]
    return round(sum(v * n for v, n in known) / sum(n for _, n in known)) if known else 0


def fill(rows):
    """Fehlende Maße vom selben Modell aus höchstens zwei Jahren Abstand übernehmen."""
    for column in (6, 7):
        known = [(r[0], r[column]) for r in rows if r[column]]
        for r in rows:
            near = min(known, key=lambda k: abs(k[0] - r[0]), default=None)
            if not r[column] and near and abs(near[0] - r[0]) <= 2:
                r[column] = near[1]
    return rows


makes = defaultdict(dict)
count = Counter()
for (model, v), rows in variants.items():
    n = sum(r[1] for r in rows)
    count[model[0]] += n
    if n >= MIN_VARIANT and sum(spellings[model].values()) >= MIN_MODEL:
        makes[model[0]].setdefault(model, []).append([*v, mean(rows, 0), mean(rows, 2), mean(rows, 3)])

os.makedirs(OUT, exist_ok=True)
index = []
total = 0
for make, models in makes.items():
    if count[make] < MIN_MAKE:
        continue
    slug = re.sub(r'[^a-z0-9]+', '-', unicodedata.normalize('NFKD', make).encode('ascii', 'ignore').decode().lower()).strip('-')
    label = MAKE_NAMES.get(make, pretty(make))
    natural = lambda m: [int(p) if p.isdigit() else p for p in re.split(r'(\d+)', m[0].upper())]
    data = sorted(([pretty(spellings[m].most_common(1)[0][0]), sorted(fill(v), key=lambda x: (-x[0], x[1:]))] for m, v in models.items()),
                  key=lambda m: [(isinstance(p, str), p) for p in natural(m)])
    total += sum(len(m[1]) for m in data)
    index.append([slug, label])
    with open(f'{OUT}/{slug}.json', 'w') as f:
        json.dump(data, f, ensure_ascii=False, separators=(',', ':'))
index.sort(key=lambda m: unicodedata.normalize('NFKD', m[1]).encode('ascii', 'ignore').lower())
with open(f'{OUT}/marken.json', 'w') as f:
    json.dump({'stand': datetime.date.today().isoformat(), 'quelle': 'RDW Open Data, CC0', 'marken': index}, f, ensure_ascii=False, separators=(',', ':'))

sizes = sorted(((os.path.getsize(f'{OUT}/{s}.json'), s) for s, _ in index), reverse=True)
print(len(index), 'Marken,', total, 'Zeilen, größte Dateien', sizes[:5], 'gesamt', sum(s for s, _ in sizes))
print(', '.join(label for _, label in index))


def read(slug):
    with open(f'{OUT}/{slug}.json') as f:
        return json.load(f)


for slug, part in [('audi', 'RS 3'), ('volkswagen', 'Golf'), ('bmw', 'M3'), ('tesla', 'Model'), ('porsche', '911'), ('mercedes-benz', 'A 45')]:
    found = [m for m in read(slug) if part.upper() in m[0].upper()]
    print(f'\n{slug}: {len(read(slug))} Modelle, mit „{part}“: {[m[0] for m in found][:50]}')
    for m in found[:3]:
        print('  ', m[0], m[1][:6])

every = [v for slug, _ in index for m in read(slug) for v in m[1]]
print('Mit Breite', sum(v[6] > 0 for v in every), 'mit Höhe', sum(v[7] > 0 for v in every), 'von', len(every))

# Eine kaputte Liste darf die letzte gute nicht ersetzen
rs3 = [v for m in read('audi') if m[0].upper().startswith('RS 3') for v in m[1]]
if len(index) < 50 or total < 30_000 or not any(v[3] == 294 for v in rs3):
    sys.exit('Die Liste sieht unvollständig aus und wird nicht veröffentlicht')
