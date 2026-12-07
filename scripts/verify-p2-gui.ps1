<#
.SYNOPSIS
Drive the packaged Swing workbench using independent Derby databases, including process restarts.
.PARAMETER DatabaseRoot
Directory for new fixture databases. Each selected fixture must be new.
.PARAMETER EvidenceDirectory
Directory for screenshots, observed values, process IDs and the packaged executable digest.
.PARAMETER Suite
Run all checks or just the specified group.
.PARAMETER SkipBuild
Use the package and test classes already built by the Maven Wrapper.
.PARAMETER GradingLaunch
Optional Windows launcher check called before each grading JVM on its new, shared fixture.
#>
[CmdletBinding()]
param(
    [string]$ProjectRoot = (Split-Path -Parent $PSScriptRoot),
    [string]$DatabaseRoot,
    [string]$EvidenceDirectory,
    [string]$Revision = $env:P2_SOURCE_REVISION,
    [scriptblock]$GradingLaunch,
    [ValidateSet('All','Workday','Payments','Sales','Inventory','StockRecovery','ReceiptCorrections','Desktop')][string]$Suite = 'All',
    [switch]$SkipBuild,
    [switch]$Offline
)
$ErrorActionPreference = 'Stop'
$project = (Resolve-Path -LiteralPath $ProjectRoot).Path
$runId = [Guid]::NewGuid().ToString('N')
if (!$DatabaseRoot) { $DatabaseRoot = Join-Path $project "target/gui-$runId/databases" }
if (!$EvidenceDirectory) { $EvidenceDirectory = Join-Path $project "target/gui-$runId/evidence" }
$DatabaseRoot = [IO.Path]::GetFullPath($DatabaseRoot)
$EvidenceDirectory = [IO.Path]::GetFullPath($EvidenceDirectory)

function Invoke-GuiCase([string]$runner, [string]$fixture, [string[]]$stages, [string]$sample) {
    $db = Join-Path (Join-Path $DatabaseRoot $fixture) 'store'
    if ((Test-Path -LiteralPath $db) -or (Test-Path -LiteralPath "$db.bootstrap")) {
        throw "Choose a new fixture directory. This case already exists at $db"
    }
    if ($sample) {
        $fixtureDir=Split-Path -Parent $db
        Expand-Archive -LiteralPath $sample -DestinationPath $fixtureDir
    }
    $evidence = Join-Path $EvidenceDirectory $fixture
    $attempt = 0
    foreach ($stage in $stages) {
        if ($GradingLaunch -and $fixture -eq 'workplace/grading') { & $GradingLaunch $db (++$attempt) }
        $arguments = @('-Dfile.encoding=UTF-8','-cp',$classpath,"nz.ac.aut.pdc.p2.$runner",$stage,$db,$evidence)
        & $java @arguments
        $observed = $LASTEXITCODE
        $expected = if ($stage -eq 'fault-no-intent') {43} else {0}
        "$stage | native exit $observed | $db" | Add-Content -LiteralPath $manifest -Encoding UTF8
        if ($observed -ne $expected) { throw "GUI stage $stage returned $observed, expected $expected. See $evidence" }
    }
}

Push-Location $project
try {
    if (!$SkipBuild) {
        $build = @('-B','--no-transfer-progress','-DskipTests')
        if ($Offline) { $build += '--offline' }
        & (Join-Path $project 'mvnw.cmd') @build package
        if ($LASTEXITCODE -ne 0) { throw 'Package or test compilation failed.' }
    }
    $jar = Get-Item -LiteralPath (Join-Path $project 'target/supermarket-management-2.0.0-jar-with-dependencies.jar')
    $testClasses = (Resolve-Path -LiteralPath (Join-Path $project 'target/test-classes')).Path
    $classpath = $jar.FullName + [IO.Path]::PathSeparator + $testClasses
    $java = if ($env:JAVA_HOME -and (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin/java.exe'))) {
        Join-Path $env:JAVA_HOME 'bin/java.exe'
    } else { (Get-Command java -ErrorAction Stop).Source }
    [IO.Directory]::CreateDirectory($EvidenceDirectory) | Out-Null
    $manifest = Join-Path $EvidenceDirectory "execution-$runId.log"
    $commit = $Revision
    if (!$commit -and (Test-Path -LiteralPath (Join-Path $project '.git'))) { $commit = git -C $project rev-parse HEAD }
    if (!$commit) { $commit = 'unregistered source copy' }
    "Git $commit | packaged SHA-256 $((Get-FileHash -LiteralPath $jar.FullName).Hash) | $java" | Set-Content -LiteralPath $manifest -Encoding UTF8
    if ($Suite -in 'All','Desktop') {
        foreach ($role in 'manager','clerk','admin') {
            Invoke-GuiCase DeskWalkthroughProbe "desktop/$role" @("desk-$role")
        }
        Invoke-GuiCase PromotionDraftProbe 'desktop/promotions' @('promotion-draft','promotion-draft-reopen')
        Invoke-GuiCase DocumentHandoffProbe 'desktop/handoff' @('document-handoff','document-handoff-reopen')
        Invoke-GuiCase InventoryReflowProbe 'desktop/reflow' @('inventory-reflow')
        Invoke-GuiCase ReceivingDeskRevisionProbe 'desktop/receipt-states' @('receipt-desk-states')
        Invoke-GuiCase ReceivingDeskRevisionProbe 'desktop/receipt-picker' @('receipt-file-correction','receipt-file-correction-reopen')
        Invoke-GuiCase ReceiptLayoutContractProbe 'desktop/receipt-layout' @('receipt-layout-contract') (Join-Path $project 'docs/p2/evidence/stock-registration/review-fixture.zip')
    }
    if ($Suite -in 'All','Inventory','ReceiptCorrections') {
        foreach ($scenario in 'refresh','typed','missing','foreign','cancel-returned','cancel-saved',
                              'current-typed','current-cancel-returned','current-cancel-saved') {
            Invoke-GuiCase CorrectionEditProbe "corrections/$scenario" @("correction-$scenario")
        }
        foreach ($scenario in 'current-direct','current-after-refresh') {
            Invoke-GuiCase CorrectionEditProbe "corrections/$scenario" @("correction-$scenario","correction-$scenario-reopen")
        }
        foreach ($entry in 'refresh','open','current') {
            foreach ($outcome in 'revoked','version','unverified','unverified-revoked','unverified-version') {
                Invoke-GuiCase CorrectionAccessProbe "corrections/$entry-$outcome" @("correction-$entry-$outcome")
            }
        }
        foreach ($scenario in 'unverified-logout','current-unverified-logout','viewer-revoked') {
            Invoke-GuiCase CorrectionAccessProbe "corrections/$scenario" @("correction-$scenario")
        }
    }
    if ($Suite -in 'All','Inventory','StockRecovery') {
        foreach ($kind in 'opening','loss') {
            foreach ($branch in 'send','rollback','next') {
                Invoke-GuiCase StockRegistrationGuiProbe "stock-recovery/$kind-$branch" @("$kind-$branch")
            }
            Invoke-GuiCase StockRegistrationGuiProbe "stock-recovery/$kind-lost" @("$kind-lost","$kind-reopen")
            Invoke-GuiCase StockRegistrationGuiProbe "stock-recovery/$kind-unknown" @("$kind-unknown","$kind-reopen-unknown")
        }
        Invoke-GuiCase StockRegistrationGuiProbe 'stock-recovery/opening-roles' @('opening-roles')
        Invoke-GuiCase StockRegistrationGuiProbe 'stock-recovery/loss-dispose' @('loss-dispose')
    }
    if ($Suite -in 'All','Workday') {
        Invoke-GuiCase GuiWorkdayRoutes 'workplace/grading' @('grade-start','grade-reopen')
        Invoke-GuiCase GuiWorkdayRoutes 'workplace/language' @('language','language-reopen')
        Invoke-GuiCase GuiWorkdayRoutes 'workplace/offer-conflict' @('offer-conflict')
    }
    if ($Suite -in 'All','Workday','Payments') {
        Invoke-GuiCase GuiWorkdayRoutes 'workplace/payment-lookup' @('payment-lookup')
        Invoke-GuiCase GuiPendingPayments 'workplace/payment-pending-guard' @('payment-pending-guard')
        Invoke-GuiCase GuiWorkdayRoutes 'workplace/refund-lost' @('refund-lost')
        foreach ($branch in 'no-intent','rollback','lost','pending','changed') {
            Invoke-GuiCase GuiWorkdayRoutes "workplace/$branch" @("fault-$branch","recover-$branch")
        }
        Invoke-GuiCase GuiWorkdayRoutes 'workplace/sale-recovery' @('sale-recovery')
        Invoke-GuiCase GuiWorkdayRoutes 'workplace/audit-cancellation' @('audit-cancel-before','audit-cancel-reopen')
    }
    if ($Suite -in 'All','Sales') {
        Invoke-GuiCase GuiCheckoutSearch 'sales/checkout-search' @('checkout-search')
        foreach ($stage in 'ac03-offers','ac03-exchange-first','ac03-refund-first') {
            Invoke-GuiCase GuiSalesRoutes "sales/$stage" @($stage)
        }
        Invoke-GuiCase GuiSalesRoutes 'sales/ac05' @('ac05','ac05-reopen')
        foreach ($stage in 'quality-direct','quality-split','quality-mixed') { Invoke-GuiCase AfterSaleAuditProbe "sales/$stage" @($stage) }
        Invoke-GuiCase AfterSaleAuditProbe 'sales/quality-draft' @('quality-draft-save','quality-draft-reopen','quality-history-reopen')
    }
    if ($Suite -in 'All','Inventory') {
        foreach ($stage in 'shortage','discrepancy','receipt-faults','catalog-labels') { Invoke-GuiCase InventoryGuiProbe "inventory/$stage" @($stage) }
        Invoke-GuiCase InventoryGuiProbe 'inventory/cloth' @('cloth-save','cloth-review')
        Invoke-GuiCase InventoryGuiProbe 'inventory/cloth-zh' @('cloth-zh-save','cloth-zh-review')
        Invoke-GuiCase CatalogHistoryAuditProbe 'inventory/catalog-original' @('catalog-original','catalog-original-reopen')
        Invoke-GuiCase CatalogHistoryAuditProbe 'inventory/history-localized' @('history-localized')
        foreach ($stage in 'transfer-old-response','transfer-rollback','transfer-unknown','transfer-balances') {
            Invoke-GuiCase TransferAuditProbe "inventory/$stage" @($stage)
        }
        Invoke-GuiCase TransferAuditProbe 'inventory/transfer-lost' @('transfer-lost','transfer-reopen')
        Invoke-GuiCase TransferAuditProbe 'inventory/transfer-multi' @('transfer-multi','multi-reopen')
        Invoke-GuiCase DocumentChoiceProbe 'inventory/document-choices' @('document-choices')
        Invoke-GuiCase ReceiptWorkspaceProbe 'inventory/workspace' @('receipt-workspace') (Join-Path $project 'docs/p2/evidence/stock-registration/review-fixture.zip')
        Invoke-GuiCase ReceiptManyLinesProbe 'inventory/brand-review' @('receipt-brand-review')
        Invoke-GuiCase ReceiptManyLinesProbe 'inventory/many-lines' @('receipt-many-lines')
        Invoke-GuiCase ReceiptImageLayoutProbe 'inventory/image-layout' @('receipt-image-layout')
        Invoke-GuiCase InventoryGuiProbe 'inventory/no-image' @('cloth-no-image')
        Invoke-GuiCase InventoryGuiProbe 'inventory/reversal' @('reversal-start','reversal-reopen')
        Invoke-GuiCase InventoryGuiProbe 'inventory/product' @('product-language','product-reopen')
        Invoke-GuiCase InventoryGuiProbe 'inventory/image-same' @('image-prepare','image-resume')
        Invoke-GuiCase InventoryGuiProbe 'inventory/image-changed' @('image-prepare','image-change')
        Invoke-GuiCase InventoryGuiProbe 'inventory/image-unknown' @('image-prepare','image-unknown')
    }
    "GUI evidence $EvidenceDirectory"
} finally { Pop-Location }
