# Run once from the project root (the folder that contains gradlew.bat):  .\cleanup-overpass.ps1
# Deletes the code that searched OpenStreetMap live. Nothing else refers to it any more.
$files = @(
  'core\src\main\kotlin\com\trailhead\core\osm\OverpassParser.kt',
  'core\src\main\kotlin\com\trailhead\core\osm\OverpassQueries.kt',
  'core\src\main\kotlin\com\trailhead\core\osm\OsmTrail.kt',
  'core\src\main\kotlin\com\trailhead\core\osm\SearchTerms.kt',
  'core\src\test\kotlin\com\trailhead\core\osm\OverpassParserTest.kt',
  'core\src\test\kotlin\com\trailhead\core\osm\OverpassQueriesTest.kt',
  'core\src\test\kotlin\com\trailhead\core\osm\SearchTermsTest.kt',
  'app\src\main\kotlin\com\trailhead\app\trails\OverpassClient.kt'
)
foreach ($f in $files) {
  if (Test-Path $f) { Remove-Item $f; Write-Host "removed  $f" } else { Write-Host "not found (already gone)  $f" }
}
