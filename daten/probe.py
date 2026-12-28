"""Prüft, wie die EU-Fahrzeugdaten (EEA, CC BY 4.0) abgefragt werden und wie sauber sie sind."""
import json, time, urllib.parse, urllib.request

T = '[CO2Emission].[latest].[co2cars_2023Fv28]'


def ask(sql, hits=60):
    url = 'https://discodata.eea.europa.eu/sql?' + urllib.parse.urlencode({'query': sql, 'p': 1, 'nrOfHits': hits})
    start = time.time()
    try:
        with urllib.request.urlopen(url, timeout=280) as r:
            text = r.read().decode()
    except Exception as e:
        text = f'{type(e).__name__}: {e}' + (e.read().decode()[:300] if hasattr(e, 'read') else '')
    print(f'\n### {sql}\n({time.time() - start:.0f} s)')
    try:
        rows = json.loads(text).get('results')
        for row in rows or [text[:500]]:
            print(json.dumps(row, ensure_ascii=False) if isinstance(row, dict) else row)
    except ValueError:
        print(text[:500])


ask(f"SELECT TOP 2 * FROM {T}")
ask(f"SELECT TOP 5 [Cn] AS model, [ep (KW)] AS kw, [m (kg)] AS kg FROM {T} WHERE [Cn] = 'RS3'")
GROUP = "[year] AS jahr, [Cn] AS model, [ep (KW)] AS kw, [ec (cm3)] AS ccm, [Ft] AS fuel, MIN([m (kg)]) AS kg_min, MAX([m (kg)]) AS kg_max, COUNT(*) AS n"
BY = "[year], [Cn], [ep (KW)], [ec (cm3)], [Ft]"
ask(f"SELECT {GROUP} FROM {T} WHERE [Mk] = 'AUDI' AND [Cn] LIKE '%RS3%' GROUP BY {BY}")
ask(f"SELECT {GROUP} FROM {T} WHERE [Mk] = 'AUDI' AND [Cn] LIKE '%RS 3%' GROUP BY {BY}")
ask(f"SELECT [year] AS jahr, [Status] AS status, COUNT(*) AS n FROM {T} GROUP BY [year], [Status]")
ask("SELECT TABLE_SCHEMA AS s, TABLE_NAME AS t FROM [CO2Emission].INFORMATION_SCHEMA.TABLES", 200)
