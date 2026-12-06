<#
.SYNOPSIS
Build P2, run JUnit, and open and close its packaged Windows desktop twice on one isolated database.
.PARAMETER Offline
Use the existing local Wrapper distribution and Maven repository.
.PARAMETER Gui
Also run the seven interactive Swing acceptance routes on independent fixtures.
.PARAMETER LauncherOnly
Check a package already built by the Wrapper.
#>
[CmdletBinding()]
param([switch]$Offline,[switch]$Gui,[switch]$LauncherOnly)
$ErrorActionPreference='Stop'
$project=Split-Path -Parent $PSScriptRoot
$wrapper=Join-Path $project 'mvnw.cmd'

function Invoke-DesktopLaunch([string]$database,[string]$logDir,[int]$attempt) {
    # The shell sees only the generated, relative fixture ID. WorkingDirectory carries the user path separately.
    $stdout=Join-Path $logDir "launcher-$attempt.stdout"
    $stderr=Join-Path $logDir "launcher-$attempt.stderr"
    $shellProcess=Start-Process -FilePath $env:ComSpec -ArgumentList "/d /c run.cmd --db $database" -WorkingDirectory $project -WindowStyle Hidden -PassThru -RedirectStandardOutput $stdout -RedirectStandardError $stderr
    $javaProcess=$null
    try {
        $deadline=(Get-Date).AddSeconds(90)
        do {
            if ($shellProcess.HasExited) { throw "Launcher exited before opening the desktop. See $stdout and $stderr" }
            $child=Get-CimInstance Win32_Process -Filter "ParentProcessId=$($shellProcess.Id) AND Name='java.exe'" |
                Where-Object { $_.CommandLine.Contains($database) } | Select-Object -First 1
            if ($child) {
                $javaProcess=Get-Process -Id $child.ProcessId -ErrorAction SilentlyContinue
                if ($javaProcess -and $javaProcess.MainWindowTitle -like 'Supermarket*workspace') { break }
            }
            Start-Sleep -Milliseconds 200
        } while ((Get-Date) -lt $deadline)
        if (!$javaProcess -or $javaProcess.MainWindowTitle -notlike 'Supermarket*workspace') { throw "Desktop window not found. See $stdout and $stderr" }
        "Launch $attempt | PID $($javaProcess.Id) | $($javaProcess.MainWindowTitle) | $database" | Tee-Object -FilePath (Join-Path $logDir 'launches.log') -Append
        if (!$javaProcess.CloseMainWindow() -or !$shellProcess.WaitForExit(20000) -or $shellProcess.ExitCode -ne 0) { throw "Desktop failed to close normally. See $stderr" }
    } finally {
        if ($javaProcess -and !$javaProcess.HasExited) { $javaProcess.Kill() }
        if (!$shellProcess.HasExited) { $shellProcess.Kill() }
        $shellProcess.Dispose()
    }
}

Push-Location $project
try {
    if (!$LauncherOnly) {
        $options=@('-B','--no-transfer-progress')
        if ($Offline) { $options+='--offline' }
        & $wrapper @options verify
        if ($LASTEXITCODE -ne 0) {throw 'Wrapper verification failed. Inspect target/surefire-reports.'}
    }
    $jar=Get-Item -LiteralPath (Join-Path $project 'target/supermarket-management-2.0.0-jar-with-dependencies.jar')
    $relativeDir="target/launcher-$([Guid]::NewGuid().ToString('N'))"
    $logDir=(New-Item -ItemType Directory -Path (Join-Path $project $relativeDir)).FullName
    "Executable SHA-256 $((Get-FileHash -LiteralPath $jar.FullName).Hash)" | Tee-Object -FilePath (Join-Path $logDir 'launches.log')
    if ($Gui) {
        $gradeLaunch = {
            param($database,$attempt)
            $relativeDb = "$relativeDir/databases/workplace/grading/store"
            if ([IO.Path]::GetFullPath((Join-Path $project $relativeDb)) -ne [IO.Path]::GetFullPath($database)) {
                throw 'The launcher and grading route must use the same new store.'
            }
            Invoke-DesktopLaunch $relativeDb $logDir $attempt
        }
        & (Join-Path $PSScriptRoot 'verify-p2-gui.ps1') -SkipBuild -Offline:$Offline -GradingLaunch $gradeLaunch `
            -DatabaseRoot (Join-Path $logDir 'databases') -EvidenceDirectory (Join-Path $logDir 'gui')
    } else {
        Invoke-DesktopLaunch "$relativeDir/store" $logDir 1
        Invoke-DesktopLaunch "$relativeDir/store" $logDir 2
    }
    "Launcher evidence: $logDir"
} finally { Pop-Location }
