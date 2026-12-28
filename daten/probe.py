"""Prüft offene Fahrzeugdaten: RDW (Niederlande) und ADEME (Frankreich)."""
import json, time, urllib.parse, urllib.request


def get(name, url, limit=6000, **params):
    if params:
        url += '?' + urllib.parse.urlencode(params)
    start = time.time()
    try:
        with urllib.request.urlopen(urllib.request.Request(url, headers={'User-Agent': 'nullhundert'}), timeout=200) as r:
            data = json.loads(r.read())
    except Exception as e:
        data = f'{type(e).__name__}: {e} ' + (e.read().decode(errors='replace')[:400] if hasattr(e, 'read') else '')
    print(f'\n### {name} ({time.time() - start:.0f} s)')
    for row in (data if isinstance(data, list) else [data]):
        print(json.dumps(row, ensure_ascii=False)[:limit])


CARS = 'https://opendata.rdw.nl/resource/m9d7-ebf2.json'
FUEL = 'https://opendata.rdw.nl/resource/8ys7-d773.json'
year = "substring(datum_eerste_toelating,1,4)"
get('RDW Lizenz', 'https://opendata.rdw.nl/api/views/m9d7-ebf2.json', 1500)
get('RDW Zahl der Pkw', CARS, **{'$select': 'count(*)', '$where': "voertuigsoort='Personenauto'"})
get('RDW RS3', CARS, **{'$select': f"handelsbenaming,{year} as jahr,cilinderinhoud,min(massa_rijklaar),max(massa_rijklaar),count(*)",
    '$where': "merk='AUDI' and handelsbenaming like '%RS%3%'", '$group': 'handelsbenaming,jahr,cilinderinhoud', '$order': 'count(*) desc', '$limit': 40})
get('RDW GOLF Namen', CARS, **{'$select': 'handelsbenaming,count(*)', '$where': "merk='VOLKSWAGEN' and handelsbenaming like '%GOLF%'",
    '$group': 'handelsbenaming', '$order': 'count(*) desc', '$limit': 25})
get('RDW ein RS3', CARS, **{'$where': "merk='AUDI' and handelsbenaming like 'RS3%' and datum_eerste_toelating>'20240101'", '$limit': 1})
get('RDW Kraftstoff', FUEL, **{'$limit': 2, '$where': 'nettomaximumvermogen>250'})
get('RDW Leistung vorhanden', FUEL, **{'$select': 'brandstof_omschrijving,count(*),count(nettomaximumvermogen)', '$group': 'brandstof_omschrijving'})
A = 'https://data.ademe.fr/data-fair/api/v1/datasets'
get('ADEME Suche', A, 5000, q='car labelling', size=10, select='id,title,updatedAt,dataUpdatedAt,count,license')
for d in ('ademe-car-labelling',):
    get(d, f'{A}/{d}/lines', 6000, q='RS3', size=4)
