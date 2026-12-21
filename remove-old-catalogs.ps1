# Run once from the project root (the folder that contains gradlew.bat):  .\remove-old-catalogs.ps1
# Removes the older catalog files so that only the v2.2 catalog and its geometry remain.
$files = @(
  'app\src\main\assets\catalog\wa-hiking-catalog-v1.csv',
  'app\src\main\assets\catalog\wa-hiking-catalog-v2.csv',
  'app\src\main\assets\catalog\wa-hiking-catalog-v2.1.csv'
)
foreach ($f in $files) {
  if (Test-Path $f) { Remove-Item $f; Write-Host "removed  $f" } else { Write-Host "not found (already gone)  $f" }
}
Get-ChildItem app\src\main\assets\catalog | Select-Object Name, Length
