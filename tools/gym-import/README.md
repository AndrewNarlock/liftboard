# gym-import

Imports gyms from OpenStreetMap into the database. The code lives in the backend
(`com.liftboard.gyms.service.GymImportRunner`); this folder explains how to run it.

## Run it

From `backend/`, against the database in your settings (here the local one):

```bash
./gradlew bootRun --args='--spring.profiles.active=local,gym-import --liftboard.gyms.osm-import.area=south-puget-sound'
```

On Windows use `.\gradlew.bat`. The process applies migrations, downloads the area from the public
Overpass API, imports, prints a summary line, and exits:

```
Gym import finished: 146 downloaded, 38 skipped (not gyms; 0 of them hidden from an earlier import), 108 added, 0 updated, 0 unchanged
```

It is safe to run again: gyms are matched by their OSM id, so a re-run only adds new gyms and
updates changed ones. A place that the rules now reject (for example a yoga studio) is hidden.
Gyms missing from a download are never removed, so a partial download cannot close real gyms.

## Areas

Named boxes live in `backend/src/main/resources/application.yml` under
`liftboard.gyms.osm-import.areas`, as `west,south,east,north`. Add one there to import a new
metro area. Keep areas to a city or two: the public Overpass servers are shared and ask for light use.

## Import a saved file

To import the same data again without downloading (or to review it first), save an Overpass JSON
response and pass `--liftboard.gyms.osm-import.file=<path>` instead of the area.

## Which places become gyms

See `OsmGymRules`: named, public, and not a place where nobody lifts (yoga, pilates, gymnastics,
dance, martial arts, climbing, cycling and similar, by sport tag or name). Tagging in OSM is
uneven, so some mistakes get through; users report them from the app.

Map data © OpenStreetMap contributors, available under the Open Database License (ODbL).
