<#
.SYNOPSIS
Drive the four counter revisions against one packaged desktop, using new, isolated file stores.
.PARAMETER OutputDirectory
A new directory for this run's databases, screenshots, ledgers and per-JVM exit codes. Existing directories are refused.
.PARAMETER ExpectedHash
SHA-256 of the reviewed executable. Compile the drivers from the same checkout as the executable.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$OutputDirectory,
    [Parameter(Mandatory)][ValidatePattern('^[0-9a-fA-F]{64}$')][string]$ExpectedHash,
    [ValidateSet('All','Checkout','Competition','Release','DraftImages')][string]$Suite='All',
    [string]$Jar,
    [string]$TestClasses
)
$ErrorActionPreference='Stop'
$project=Split-Path -Parent $PSScriptRoot
if (!$Jar) { $Jar=Join-Path $project 'target/supermarket-management-2.0.0-jar-with-dependencies.jar' }
if (!$TestClasses) { $TestClasses=Join-Path $project 'target/test-classes' }
$Jar=(Get-Item -LiteralPath $Jar).FullName
$TestClasses=(Get-Item -LiteralPath $TestClasses).FullName
$actual=(Get-FileHash -LiteralPath $Jar -Algorithm SHA256).Hash
if ($actual -ne $ExpectedHash) { throw "Candidate mismatch. Actual SHA-256 $actual" }
if (Test-Path -LiteralPath $OutputDirectory) { throw "Choose a new output directory: $OutputDirectory" }
$output=(New-Item -ItemType Directory -Path $OutputDirectory).FullName
$ledger=Join-Path $output 'stages.csv'
$java=if ($env:JAVA_HOME) { (Get-Item -LiteralPath (Join-Path $env:JAVA_HOME 'bin/java.exe')).FullName } else { (Get-Command java.exe).Source }
$cp=$Jar+[IO.Path]::PathSeparator+$TestClasses
@("JAR $Jar","SHA-256 $actual","Drivers $TestClasses","Java $java","Suite $Suite") | Set-Content -Encoding UTF8 (Join-Path $output 'identity.txt')

function Invoke-Stage([string]$driver,[string]$stage,[string]$fixture) {
    $db=Join-Path $output "databases/$fixture/store"
    $evidence=Join-Path $output "evidence/$fixture"
    if ($fixture -eq 'competition/reopen') { $evidence=Join-Path $evidence $stage }
    [void][IO.Directory]::CreateDirectory((Split-Path -Parent $db))
    [void][IO.Directory]::CreateDirectory($evidence)
    Write-Host "$stage | $fixture"
    $log=Join-Path $evidence "$stage.process.txt"
    $arguments=@('-Xmx384m','-Dfile.encoding=UTF-8','-cp',$cp,"nz.ac.aut.pdc.p2.$driver",$stage,$db,$evidence)
    # Windows PowerShell can represent a native stderr line as an ErrorRecord. Keep the native exit code.
    $ErrorActionPreference='Continue'
    & $java @arguments 2>&1 | ForEach-Object { $_.ToString() } | Out-File -LiteralPath $log -Encoding utf8
    $code=$LASTEXITCODE
    $ErrorActionPreference='Stop'
    [pscustomobject]@{ Stage=$stage; Fixture=$fixture; Driver=$driver; Exit=$code; Database=$db; Log=$log } |
        Export-Csv -LiteralPath $ledger -Append -NoTypeInformation -Encoding UTF8
    if ($code -ne 0) { throw "Stage $stage exited $code. See $log" }
}

Push-Location -LiteralPath $project
try {
    if ($Suite -in 'All','Checkout') {
        foreach ($case in 'restock','settle','sold-out','stale-preview','new','held') {
            Invoke-Stage GuiLiveCheckout "checkout-$case" "checkout/$case"
        }
        Invoke-Stage GuiCheckoutSearch checkout-search 'checkout/search'
    }
    if ($Suite -in 'All','Competition') {
        foreach ($case in 'quota-ordered','quota-simultaneous','shelf-ordered','shelf-simultaneous','multi-line','disjoint','quota-release') {
            Invoke-Stage GuiCounterContention $case "competition/$case"
        }
        Invoke-Stage GuiCounterContention shelf-close 'competition/reopen'
        Invoke-Stage GuiCounterContention shelf-reopen 'competition/reopen'
    }
    if ($Suite -in 'All','Release') {
        foreach ($case in 'unused','rollback','lost','delivered','known-delivered','unknown','race') {
            Invoke-Stage GuiHandoffRelease "prepare-$case" "release/$case"
            Invoke-Stage GuiHandoffRelease "reopen-$case" "release/$case"
        }
    }
    if ($Suite -in 'All','DraftImages') {
        foreach ($phase in 'create','reopen','review') { Invoke-Stage GuiDraftPhotoSet "draft-photos-$phase" 'draft/photos' }
        foreach ($phase in 'peer-save','peer-submit') { Invoke-Stage GuiDraftPhotoSet "draft-photos-$phase" "draft/$phase" }
    }
    & $java '-Xmx384m' '-Dfile.encoding=UTF-8' -cp $cp nz.ac.aut.pdc.p2.CounterRequestAudit (Join-Path $output 'databases') (Join-Path $output 'jdbc-requests.jsonl')
    if ($LASTEXITCODE -ne 0) { throw "Closed-store JDBC export failed, exit $LASTEXITCODE" }
} finally { Pop-Location }
