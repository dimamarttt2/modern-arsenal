# Closes the MertShpiel game, builds and deploys the mod, then starts the game straight into a world.
# Usage: .\scripts\relaunch.ps1 [-World <name>]
param([string]$World = 'икщ')

$ErrorActionPreference = 'Stop'
$instance = 'MertShpiel'
$prism = 'C:\.Games\Minecraft\.PrismLauncher\prismlauncher.exe'
$root = Split-Path -Parent $PSScriptRoot

# Close the window, so the game saves the world: settings made since the last pause are lost with a killed one.
# Only a game that does not finish in time is killed.
# Sodium rewrites the game's command line, so the instance is recognised by a native it loads from its folder,
# or, while it is still loading, by the Prism that this script started for it.
$all = Get-CimInstance Win32_Process
$launchers = @($all | Where-Object { $_.Name -like 'prism*' -and $_.CommandLine -like "*--launch $instance*" }).ProcessId
$games = $all | Where-Object {
    $_.Name -like 'java*' -and ($launchers -contains $_.ParentProcessId -or $_.CommandLine -like "*instances\$instance\*" -or
        (Get-Process -Id $_.ProcessId -ErrorAction SilentlyContinue).Modules.FileName -like "*instances\$instance\*")
}
foreach ($game in $games) {
    $process = Get-Process -Id $game.ProcessId -ErrorAction SilentlyContinue
    if ($null -eq $process) { continue }
    Write-Host "Closing game (pid $($process.Id))"
    if ($process.CloseMainWindow() -and $process.WaitForExit(60000)) { continue }
    Write-Host "Not closed, killing it: the world since its last save is lost"
    Stop-Process -Id $process.Id -Force -ErrorAction SilentlyContinue
    [void]$process.WaitForExit(10000)
}

Push-Location $root
try {
    & .\gradlew.bat deploy --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Build failed ($LASTEXITCODE), game not started" }
} finally {
    Pop-Location
}

Write-Host "Starting $instance into world '$World'"
Start-Process -FilePath $prism -ArgumentList @('--launch', $instance, '--world', "`"$World`"")
