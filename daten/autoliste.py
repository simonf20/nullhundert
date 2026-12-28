"""Baut die Autoliste aus dem niederländischen Zulassungsregister (RDW, gemeinfrei CC0).

Aus Millionen einzelner Autos wird je Marke, Modell, Baujahr und Motor eine Zeile. Kennzeichen bleiben draußen.
"""
import json, sys, time, urllib.parse, urllib.request
import duckdb

SOURCE = 'https://opendata.rdw.nl/resource/'
MIN_CARS = 3  # seltenere Einträge sind meist Tippfehler oder Umbauten


def load(dataset, file, select, where=None):
    params = {'$select': select, '$limit': 30_000_000}
    if where:
        params['$where'] = where
    start = time.time()
    with urllib.request.urlopen(SOURCE + dataset + '.csv?' + urllib.parse.urlencode(params), timeout=600) as r, open(file, 'wb') as out:
        while block := r.read(1 << 20):
            out.write(block)
    print(f'{file}: {time.time() - start:.0f} s', flush=True)


load('m9d7-ebf2', 'autos.csv', 'kenteken,merk,handelsbenaming,datum_eerste_toelating,cilinderinhoud,massa_rijklaar', "voertuigsoort='Personenauto'")
load('8ys7-d773', 'antrieb.csv', 'kenteken,brandstof_omschrijving,nettomaximumvermogen,netto_max_vermogen_elektrisch,nominaal_continu_maximumvermogen')

db = duckdb.connect()
db.execute("""
create table autos as select * from read_csv('autos.csv', all_varchar=true, header=true);
create table antrieb as
  select kenteken,
    string_agg(distinct brandstof_omschrijving, '+' order by brandstof_omschrijving) as fuel,
    max(try_cast(nettomaximumvermogen as double)) as kw,
    max(try_cast(netto_max_vermogen_elektrisch as double)) as kw_e,
    max(try_cast(nominaal_continu_maximumvermogen as double)) as kw_dauer
  from read_csv('antrieb.csv', all_varchar=true, header=true) group by kenteken;
create table roh as
  select upper(trim(merk)) as make, upper(trim(handelsbenaming)) as name,
    try_cast(left(datum_eerste_toelating, 4) as int) as year, try_cast(cilinderinhoud as int) as ccm,
    try_cast(massa_rijklaar as int) as kg, fuel, kw, kw_e, kw_dauer
  from autos join antrieb using (kenteken);
""")


def show(title, sql):
    print(f'\n### {title}')
    for row in db.execute(sql).fetchall():
        print(row)


show('Autos, mit Leistung, mit Gewicht', 'select count(*), count(coalesce(kw, kw_e)), count(kg) from roh')
show('Antriebe', 'select fuel, count(*), round(avg(kw)), round(avg(kw_e)), round(avg(kw_dauer)), count(kw), count(kw_e) from roh group by 1 order by 2 desc limit 16')
show('Autos je Baujahr', 'select (year // 5) * 5, count(*), count(coalesce(kw, kw_e)) from roh group by 1 order by 1 desc limit 16')
for title, where in {
    'RS3': "make = 'AUDI' and name similar to '.*RS ?3.*'", 'Golf ab 2019': "make = 'VOLKSWAGEN' and name like '%GOLF%' and year >= 2019",
    'BMW M3/M4': "make = 'BMW' and name similar to '.*M[34].*'", 'Tesla': "make = 'TESLA'", 'Porsche 911': "make = 'PORSCHE' and name like '%911%'",
}.items():
    show(title, f'select name, year, ccm, fuel, kw, kw_e, kw_dauer, median(kg)::int, count(*) as n from roh where {where} group by 1,2,3,4,5,6,7 order by n desc limit 14')
show('Größe der Liste', f"""select count(*), count(distinct make), count(distinct make || name) from
  (select make, name, year, fuel, ccm, coalesce(kw, kw_e) as p from roh where p > 0 group by all having count(*) >= {MIN_CARS})""")
show('Häufigste Marken', 'select make, count(*) from roh group by 1 order by 2 desc limit 70')
