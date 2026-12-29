# Embeds a Lua file into a Luacuit of a Sable schematic (nbt-replace), checks the text byte for byte, runs check.
# Usage: scripts\embed-lua.ps1 -Lua cc-scripts\t-72b3m\luacuit\t72b3m_fcs.lua -Device "Tank FCS" [-Schem t-72b3m]
param(
    [Parameter(Mandatory)] [string] $Lua,
    [Parameter(Mandatory)] [string] $Device,
    [string] $Schem = "t-72b3m"
)
$ErrorActionPreference = "Stop"
$tool = "C:\.smiles\Документеке\Tools\nbt-replace\nbt-replace"
$file = "C:\.Games\Minecraft\.PrismLauncher\instances\MertShpiel\minecraft\Sable-Schematics\$Schem.nbt"
$lua = (Resolve-Path $Lua).Path
if (-not (Test-Path $file)) { throw "no schematic $file" }

$backup = Join-Path $env:TEMP ("{0}_before_embed_{1:yyyyMMdd_HHmmss}.nbt" -f $Schem, (Get-Date))
Copy-Item $file $backup
$env:PYTHONIOENCODING = "utf-8"
$env:PYTHONPATH = $tool
Push-Location $tool
try {
    python -m nbt_replace.sable embed-lua $file $lua --device $Device
    if ($LASTEXITCODE) { throw "embed-lua failed" }
    $verify = @'
import sys
from nbt_replace.core import load_nbt
from nbt_replace import sable
root = load_nbt(sys.argv[1])[1]
src = open(sys.argv[2], encoding="utf-8", newline="").read()
l = next(l for l in sable.luacuits(root) if l["device"].lower() == sys.argv[3].lower())
same = l["source"] == src
print(f'{l["device"]}: {len(src.encode("utf-8"))} bytes, {"same as the file" if same else "DIFFERENT from the file"}')
sys.exit(0 if same else 1)
'@
    $verify | python - $file $lua $Device
    if ($LASTEXITCODE) { throw "the embedded text differs from the file" }
    python -m nbt_replace.sable check $file | Select-Object -Last 1
    python -m nbt_replace.sable wires $file | Select-String "\[cimulink\]|\[cable|Luacuit"
} finally {
    Pop-Location
}
Write-Host "backup: $backup"
