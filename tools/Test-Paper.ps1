[CmdletBinding()]
param(
    [Parameter(Mandatory)][string] $PaperJar,
    [Parameter(Mandatory)][string] $PluginJar,
    [Parameter(Mandatory)][string] $Java,
    [switch] $AcceptMinecraftEula,
    [int] $TimeoutSeconds = 160
)

$ErrorActionPreference = 'Stop'
if (-not $AcceptMinecraftEula) {
    throw 'Minecraft requires EULA acceptance. Pass -AcceptMinecraftEula only if you agree to the Minecraft EULA.'
}
$paper = (Resolve-Path -LiteralPath $PaperJar).Path
$plugin = (Resolve-Path -LiteralPath $PluginJar).Path
$javaPath = (Resolve-Path -LiteralPath $Java).Path
$scratch = Join-Path ([IO.Path]::GetTempPath()) ('serverpulse-paper-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path (Join-Path $scratch 'plugins') | Out-Null
Copy-Item -LiteralPath $plugin -Destination (Join-Path $scratch 'plugins')
Set-Content -LiteralPath (Join-Path $scratch 'eula.txt') -Value 'eula=true'
@('server-ip=127.0.0.1', 'server-port=0', 'enable-query=false', 'enable-rcon=false',
   'enable-status=false', 'view-distance=2', 'simulation-distance=2', 'level-type=minecraft:flat',
   'spawn-protection=0', 'max-players=1', 'online-mode=true') |
    Set-Content -LiteralPath (Join-Path $scratch 'server.properties')

$process = [Diagnostics.Process]::new()
$process.StartInfo.FileName = $javaPath
$process.StartInfo.WorkingDirectory = $scratch
$process.StartInfo.UseShellExecute = $false
$process.StartInfo.RedirectStandardInput = $true
$process.StartInfo.RedirectStandardOutput = $true
$process.StartInfo.RedirectStandardError = $true
foreach ($argument in @('-Dterminal.jline=false', '-Dterminal.ansi=false', '-Xms512M', '-Xmx1280M', '-jar', $paper, '--nogui')) {
    $process.StartInfo.ArgumentList.Add($argument)
}

Write-Output "Paper smoke workspace $scratch"
try {
    if (-not $process.Start()) { throw 'Could not start Paper' }
    $stdout = $process.StandardOutput.ReadToEndAsync()
    $stderr = $process.StandardError.ReadToEndAsync()
    $data = Join-Path $scratch 'plugins/ServerPulse'
    $deadline = [datetime]::UtcNow.AddSeconds($TimeoutSeconds)
    while (-not (Test-Path -LiteralPath (Join-Path $data 'heartbeat.properties'))) {
        if ($process.HasExited -or [datetime]::UtcNow -gt $deadline) { throw 'Paper did not publish the readiness heartbeat' }
        Start-Sleep -Milliseconds 250
    }
    foreach ($command in @('serverpulse status', 'serverpulse info', 'serverpulse export', 'serverpulse backup')) {
        $process.StandardInput.WriteLine($command)
    }
    foreach ($file in @('metrics.csv', 'history-backup.sqlite')) {
        while (-not (Test-Path -LiteralPath (Join-Path $data $file))) {
            if ($process.HasExited -or [datetime]::UtcNow -gt $deadline) { throw "Paper command did not create $file" }
            Start-Sleep -Milliseconds 250
        }
    }
    $process.StandardInput.WriteLine('stop')
    if (-not $process.WaitForExit(45000)) { throw 'Paper did not shut down cleanly' }
    $output = $stdout.GetAwaiter().GetResult()
    if ($process.ExitCode -ne 0 -or $output -notmatch 'ServerPulse \| SQLite ready' -or $output -notmatch 'Wrote history-backup.sqlite') {
        throw 'Paper completed without the expected runtime evidence'
    }
    Write-Output 'Paper startup, ServerPulse commands, history export, backup and shutdown passed.'
} finally {
    if ($null -ne $stdout) {
        if (-not $process.HasExited) {
            $process.StandardInput.WriteLine('stop')
            if (-not $process.WaitForExit(5000)) { $process.Kill($true) }
        }
        $process.WaitForExit()
        $stdout.GetAwaiter().GetResult() | Set-Content -LiteralPath (Join-Path $scratch 'stdout.log')
        $stderr.GetAwaiter().GetResult() | Set-Content -LiteralPath (Join-Path $scratch 'stderr.log')
    }
    $process.Dispose()
}
