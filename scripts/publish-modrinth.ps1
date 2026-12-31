# Uploads the built mod to its Modrinth page: the jar without Synaxis, which is a dependency there.
# The API token is the only line of scripts\modrinth.token (not in git), the project is modrinth_project in gradle.properties.
# Usage: .\scripts\publish-modrinth.ps1 [-Version 0.51.0] [-Type release|beta|alpha] [-Force]
#   -Version an earlier build still in build\libs, else mod_version of gradle.properties
#   The list of changes is docs\changelog\<version>.md, or -Notes "markdown, in English"
#   -Check   only asks Modrinth whether the token sees the page
#   -DryRun  shows what would be sent
#   -Submit  sends the draft page to the moderators
#   -Page    updates the page's text from docs\description_en.md and docs\description_ru.md instead
param([string]$Notes = '', [ValidateSet('release', 'beta', 'alpha')][string]$Type = 'beta',
    [switch]$Force, [switch]$Check, [switch]$DryRun, [switch]$Page, [switch]$Submit, [string]$Version = '')

$ErrorActionPreference = 'Stop'
[Console]::InputEncoding = [Text.Encoding]::ASCII   # else a UTF-8 mark goes to curl before the first line
$root = Split-Path -Parent $PSScriptRoot
$tokenFile = Join-Path $PSScriptRoot 'modrinth.token'
$curl = "$env:SystemRoot\System32\curl.exe"

$dependencies = [ordered]@{
    required = 'create', 'sable', 'sable-schematic-tool', 'ldlib', 'synaxis'
    optional = 'create-aeronautics', 'create-big-cannons', 'cc-tweaked', 'create-tweaked-controllers', 'create-tracks-plus',
        'bits-n-tracks-ce', 'drive-by-wire-sable', 'distanthorizons', 'xaeros-minimap'
}

$props = ConvertFrom-StringData ((Get-Content (Join-Path $root 'gradle.properties') | Where-Object { $_ -match '^\w+=' }) -join "`n")
if (-not $Version) { $Version = $props.mod_version }
$project = $props.modrinth_project
if (-not $Notes) { $Notes = Get-Content (Join-Path $root "docs\changelog\$Version.md") -Raw -Encoding UTF8 -ErrorAction SilentlyContinue }

# The token goes to curl through stdin: a command line is visible to other programs.
function Invoke-Modrinth([string]$Path, [string[]]$Arguments) {
    $token = "$(Get-Content $tokenFile -Raw -ErrorAction SilentlyContinue)".Trim()
    if ($token -notmatch '^\w+$') { throw "Put the Modrinth token, one line, into $tokenFile" }
    $answer = "url = `"https://api.modrinth.com/v2/$Path`"", "header = `"Authorization: $token`"" | & $curl -sS -m 600 -w "`n%{http_code}" -K - @Arguments
    if ($LASTEXITCODE -ne 0) { throw "curl failed ($LASTEXITCODE)" }
    $body = @($answer)[0..(@($answer).Count - 2)] -join "`n"
    if (@($answer)[-1] -notin '200', '204') { throw "Modrinth answered $(@($answer)[-1]): $($body.Substring(0, [Math]::Min(400, $body.Length)))" }
    if ($body) { $body | ConvertFrom-Json }
}

# JSON goes through a UTF-8 file: PowerShell would spoil the quotes on a command line.
function Send-Json($Data, [string]$Path, [string[]]$Arguments) {
    $file = [IO.Path]::GetTempFileName()
    try {
        [IO.File]::WriteAllText($file, ($Data | ConvertTo-Json -Depth 5))
        Invoke-Modrinth $Path ($Arguments -replace '\{json\}', $file)
    } finally {
        Remove-Item $file
    }
}

$patch = '-X', 'PATCH', '-H', 'Content-Type: application/json', '--data-binary', '@{json}'

if ($Check) {
    $found = Invoke-Modrinth "project/$project" @()
    Write-Host "$($found.title), modrinth.com/mod/$($found.slug): $($found.status), versions $(@($found.versions).Count)"
    exit 0
}

if ($Page) {
    $texts = 'en', 'ru' | ForEach-Object { [IO.File]::ReadAllText((Join-Path $root "docs\description_$_.md")).Replace("`r", '').Trim() }
    if ($DryRun) { Write-Host ($texts -join "`n`n---`n`n"); exit 0 }
    Send-Json @{ body = ($texts -join "`n`n---`n`n") } "project/$project" $patch
    Write-Host 'The page text is updated'
    exit 0
}

if ($Submit) {
    Send-Json @{ status = 'processing' } "project/$project" $patch
    Write-Host "The page is now: $((Invoke-Modrinth "project/$project" @()).status)"
    exit 0
}

$jar = Get-Item (Join-Path $root "build\libs\modernarsenal-$Version-slim.jar")
if (-not $Force -and -not $DryRun -and (@(Invoke-Modrinth "project/$project/version" @()).version_number -contains $Version)) {
    Write-Host "Version $Version is already on Modrinth (-Force sends it again)"
    exit 0
}

$data = [ordered]@{
    project_id     = $project
    name           = "$($props.mod_name) $Version"
    version_number = $Version
    changelog      = "$Notes"
    version_type   = $Type
    game_versions  = @($props.minecraft_version)
    loaders        = @('neoforge')
    featured       = $Version -eq $props.mod_version
    dependencies   = @(foreach ($kind in $dependencies.Keys) {
        foreach ($slug in $dependencies[$kind]) { @{ project_id = (Invoke-Modrinth "project/$slug/check" @()).id; dependency_type = $kind } }
    })
    file_parts     = @('jar')
    primary_file   = 'jar'
}

if ($DryRun) {
    Write-Host "To $project`: $($jar.Name), $([math]::Round($jar.Length / 1MB, 1)) MB`n$($data | ConvertTo-Json -Depth 5)"
    exit 0
}
if (-not $Notes) { throw "No docs\changelog\$Version.md and no -Notes: say what changed" }

$result = Send-Json $data 'version' @('-F', 'data=<{json}', '-F', "jar=@$($jar.FullName);type=application/java-archive")
Send-Json @{ client_side = 'required'; server_side = 'required' } "project/$project" $patch
Write-Host "Uploaded $($jar.Name), version $($result.id)"
