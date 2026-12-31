# Uploads the built mod to CurseForge: the jar without Synaxis, which is a dependency there.
# The API token is the only line of scripts\curseforge.token (not in git), the project's number is curseforge_project in gradle.properties.
# Usage: .\scripts\publish-curseforge.ps1 [-Version 0.51.0] [-Type release|beta|alpha] [-Manual] [-Force]
#   The list of changes is docs\changelog\<version>.md, or -Notes "markdown, in English"
#   -Check   only asks CurseForge whether the token and the version names are good
#   -DryRun  shows what would be sent
#   -Manual  the file waits for your click on the site after the moderators approve it
param([string]$Notes = '', [ValidateSet('release', 'beta', 'alpha')][string]$Type = 'beta',
    [switch]$Manual, [switch]$Force, [switch]$Check, [switch]$DryRun, [string]$Version = '')

$ErrorActionPreference = 'Stop'
[Console]::InputEncoding = [Text.Encoding]::ASCII   # else a UTF-8 mark goes to curl before the first line
$api = 'https://minecraft.curseforge.com/api'
$root = Split-Path -Parent $PSScriptRoot
$tokenFile = Join-Path $PSScriptRoot 'curseforge.token'
$sentFile = Join-Path $root 'build\curseforge-sent.txt'
$curl = "$env:SystemRoot\System32\curl.exe"

$required = 'create', 'sable', 'sable-schematic-tool', 'ldlib', 'synaxis'
$optional = 'create-aeronautics', 'create-big-cannons', 'cc-tweaked', 'create-tweaked-controllers', 'create-track',
    'bits-n-tracks-ce', 'drive-by-wire-with-sable', 'distant-horizons', 'xaeros-minimap'

$props = ConvertFrom-StringData ((Get-Content (Join-Path $root 'gradle.properties') | Where-Object { $_ -match '^\w+=' }) -join "`n")
if (-not $Version) { $Version = $props.mod_version }
if (-not $Notes) { $Notes = Get-Content (Join-Path $root "docs\changelog\$Version.md") -Raw -Encoding UTF8 -ErrorAction SilentlyContinue }
$names = @($props.minecraft_version, 'NeoForge', 'Java 21', 'Client', 'Server')

function Get-Token {
    $token = "$(Get-Content $tokenFile -Raw -ErrorAction SilentlyContinue)".Trim()
    if ($token -notmatch '^[\w-]+$') { throw "Put the CurseForge API token, one line, into $tokenFile" }
    $token
}

# The token goes to curl through stdin: a command line is visible to other programs.
function Invoke-CurseForge([string]$Path, [string[]]$Arguments) {
    $answer = "url = `"$api/$Path`"", "header = `"X-Api-Token: $(Get-Token)`"" | & $curl -sS -m 600 -w "`n%{http_code}" -K - @Arguments
    if ($LASTEXITCODE -ne 0) { throw "curl failed ($LASTEXITCODE)" }
    $body = @($answer)[0..(@($answer).Count - 2)] -join "`n"
    if (@($answer)[-1] -ne '200') { throw "CurseForge answered $(@($answer)[-1]): $($body.Substring(0, [Math]::Min(400, $body.Length)))" }
    $body | ConvertFrom-Json
}

if ($Check) {
    $known = (Invoke-CurseForge 'game/versions' @()).name
    $missing = $names | Where-Object { $_ -notin $known }
    if ($missing) { throw "CurseForge doesn't know: $($missing -join ', ')" }
    Write-Host "The token works, CurseForge knows: $($names -join ', ')"
    exit 0
}

$jar = Get-Item (Join-Path $root "build\libs\modernarsenal-$Version-slim.jar")
$hash = (Get-FileHash $jar.FullName).Hash
if (-not $Force -and (Test-Path $sentFile) -and @(Get-Content $sentFile) -contains $hash) {
    Write-Host 'This build is already on CurseForge (-Force sends it again)'
    exit 0
}

$projects = @($required | ForEach-Object { @{ slug = $_; type = 'requiredDependency' } }) +
    @($optional | ForEach-Object { @{ slug = $_; type = 'optionalDependency' } })
$metadata = @{
    changelog                = $Notes
    changelogType            = 'markdown'
    displayName              = "$($props.mod_name) $Version"
    gameVersionNames         = $names
    releaseType              = $Type
    isMarkedForManualRelease = [bool]$Manual
    relations                = @{ projects = $projects }
} | ConvertTo-Json -Depth 5

if ($DryRun) {
    Write-Host "To project '$($props.curseforge_project)': $($jar.Name), $([math]::Round($jar.Length / 1MB, 1)) MB`n$metadata"
    exit 0
}
if ($props.curseforge_project -notmatch '^\d+$') { throw 'Put the Project ID from the CurseForge page into curseforge_project in gradle.properties' }
if (-not $Notes) { throw "No docs\changelog\$Version.md and no -Notes: say what changed" }

$metadataFile = [IO.Path]::GetTempFileName()
try {
    [IO.File]::WriteAllText($metadataFile, $metadata)
    $result = Invoke-CurseForge "projects/$($props.curseforge_project)/upload-file" @('-F', "metadata=<$metadataFile", '-F', "file=@$($jar.FullName)")
} finally {
    Remove-Item $metadataFile
}
Add-Content $sentFile $hash
Write-Host "Uploaded $($jar.Name), file $($result.id): it appears on the page once the moderators approve it"
