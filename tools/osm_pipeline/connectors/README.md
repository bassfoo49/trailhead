# Stevens Pass connector experiment (Milestone 2C)

**The resulting route is not verified for actual pedestrian use.** It shows that OSM ways
share nodes. It does not show permission, safety, bridge condition or seasonal access.
US 2 is not part of the route.

## What it does
Adds one excluded parking aisle, OSM way 1030598406 (access unknown), as a separate layer.
The extraction rules and main database are not changed. The main database is opened
read-only and combined with the layer in memory. The way is split at node 9499973902,
where footway 1030598403 meets it. A connector node in the middle of a main segment is
an error, not a silent miss.

## Run (from this folder, PowerShell)
    python build_connector.py --pbf <washington-261222.osm.pbf> --db <wa-trail-network.sqlite>
    python overlay.py --db <wa-trail-network.sqlite>
    $env:TRAILHEAD_DB="<wa-trail-network.sqlite>"
    $env:TRAILHEAD_CONNECTOR="out\connector.sqlite"
    python -m pytest test_connector.py -v

Needs the packages in ../requirements-dev.txt. Outputs go to `out/` (do not commit):
`connector.sqlite`, `report.md`, `route.geojson`.

## Scope
One hand-picked example. No connector discovery, generalized routing or app integration.
Data (c) OpenStreetMap contributors, ODbL 1.0.
