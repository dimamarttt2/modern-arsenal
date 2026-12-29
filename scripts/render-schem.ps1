# Renders a Sable schematic the usual way (iso, iso2, z+, x-; gun body left out of the framing) with its 3D page,
# runs nbt-replace check, and prints the line for the report.
# Usage: scripts\render-schem.ps1 [-Schem t-72b3m] [-Skip 3]
param(
    [string] $Schem = "t-72b3m",
    [string] $Skip = "3"
)
$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [Text.Encoding]::UTF8
$root = Split-Path $PSScriptRoot -Parent
$file = "C:\.Games\Minecraft\.PrismLauncher\instances\MertShpiel\minecraft\Sable-Schematics\$Schem.nbt"
$tool = "C:\.smiles\Документеке\Tools\nbt-replace\nbt-replace"
if (-not (Test-Path $file)) { throw "no schematic $file" }
$env:PYTHONIOENCODING = "utf-8"
$env:PYTHONPATH = $tool

Push-Location $tool
try { python -m nbt_replace.sable check $file | Select-Object -Last 1 } finally { Pop-Location }

Push-Location $root
try {
    python "$HOME\.claude\skills\schem-view\scripts\render.py" $file -o "renders/$Schem.png" --views iso,iso2,z+,x- `
        --frame-skip $Skip --html "renders/$Schem.html" | Select-Object -Last 1
    if ($LASTEXITCODE) { throw "render failed" }
} finally { Pop-Location }
Write-Host "Рендер: [renders/$Schem.png](renders/$Schem.png) · 3D: [renders/$Schem.html](renders/$Schem.html)"
