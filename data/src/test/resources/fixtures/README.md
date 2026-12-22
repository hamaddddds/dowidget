# Test fixtures (provenance)

Commute API (https://api.commute.shiorilabs.id, data ODbL, (c) shiorilabs), read live on 2026-12-21/22. The build
sandbox could not call the API with curl, so each response was read field by field through a fetch tool and written
back as JSON. Values are the live values; key order and whitespace are not byte-identical.

- fare_kri_sud.json: /fares/KCI-KRI/KCI-SUD (complete).
- fare_kri_blm.json: /fares/KCI-KRI/MRTJ-BLM (complete except the MRT leg's stops list, which keeps only first and last).
- timetable_kri_flat.json: /stations/KCI/KRI/timetable?day=WD&from=07:00&to=08:00 (complete).
- timetable_sud_flat.json: /stations/KCI/SUD/timetable?day=WD&from=07:00&to=09:00 (complete; createdAt/updatedAt not recorded).
- timetable_kri_grouped_compact.json: /stations/KCI/KRI/timetable/grouped?compact=1&day=WD. Line, keys, labels,
  platform codes, destinations and the first/last tuples are live; the middle of each schedules list is the
  07:00-08:59 slice from the flat response above (the full-day lists hold ~300 tuples).
- transfers_sud.json, density_kri_wd.json, headway_tj_h00047p_wd_17.json, station_kri.json: complete.
- operators_subset.json: /operators, KCI, MRTJ, LRTJ complete; TJ trimmed to 3 of 95 lines.

Synthetic (Open-Meteo and BMKG were not reachable from the sandbox; shapes follow their documented formats,
values are made up): openmeteo_forecast_*.json, openmeteo_air.json, bmkg_autogempa.json.
