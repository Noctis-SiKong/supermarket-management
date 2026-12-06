# Windows JSON snapshot replacement and P2 delivery

**Tested code** `5e37bca921e632b609edd81561fdfc0cd1d2fd53`, built on Windows 11 on 6 December 2026. Launch `run.cmd` from the project root. Both verified packages include Derby Embedded 10.16.1.1. All desktop scenarios used the build-A JAR below. [Grading accounts](../../../../README.md#grading-accounts) · [Run identity and archive SHA-256](run-identity.json)

| Clean worktree under `_build/snap-5e37bca9/` | Inherited P1 | Added P1 | P2 | Passed / run | Failed | Errors | Skips | Wrapper exit |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| `A/project` | 219 | 9 | 53 | 281 / 281 | 0 | 0 | 0 | 0 |
| `B/project` | 219 | 9 | 53 | 281 / 281 | 0 | 0 | 0 | 0 |

Each checkout began with an empty working-tree status and no `target` directory. The two builds had separate outputs, JUnit fixtures and file databases. Only the Maven dependency cache was shared. The nine added Windows tests comprise six persistence tests and three business tests. The two strengthened original business methods count towards the inherited 219. [All 562 test executions](junit-cases.csv) · [Wrapper logs, original Surefire XML and text reports](acceptance.zip)

| Package | SHA-256 |
| --- | --- |
| A, executable used for the GUI and local handoff | `7D28DCAC3B8383B5B6CA55B45860811692B6CA900D90764F34D96FF135A17DB9` |
| B, independent packaged build | `1B3207C8C9039467CF68783C1CA404528207F51F4F853DA8A45C8A3EC8E6330D` |

The 3,659 JAR entries had identical contents and ordering. Their ZIP timestamps differed on 386 entries. [Comparison](jar-comparison.log)

## Commands and evidence

Both worktrees used Microsoft JDK 17.0.8, Maven Wrapper 3.3.4, Apache Maven 3.9.11 and JUnit 4.13.2. In each clean checkout the normal Wrapper lifecycle ran tests, packaged and verified the application. The following commands show the local dependency cache and file encoding used for these runs.

```powershell
$env:MAVEN_ARGS='-Dmaven.repo.local=D:/AUT/PDC/04-课程作业/Project_1/_build/p2-maven-cache'
$env:JAVA_TOOL_OPTIONS='-Dfile.encoding=UTF-8'
$env:P2_SOURCE_REVISION='5e37bca921e632b609edd81561fdfc0cd1d2fd53'
.\mvnw.cmd -B --no-transfer-progress --offline verify
```

In A, the desktop runner verified the packaged JAR on the interactive Windows desktop. To reproduce the original-method repetitions separately, extract the archive, run its `repetitions/Run-Repetitions.ps1` with the clean build-A checkout and a fresh output directory. The runner reads the test classpath from the full Wrapper run.

```powershell
.\scripts\verify-p2.ps1 -Offline -Gui -LauncherOnly
& "<extracted-archive>/repetitions/Run-Repetitions.ps1" -Project (Get-Location).Path -OutputDirectory "<new-output-path>" -Rounds 300
```

The [evidence archive](acceptance.zip) contains both builds, `repetitions/results/runs.tsv`, the two launcher sessions, all GUI logs and screenshots, the executed PowerShell helpers under `commands/`, and the independent JDBC readback with its Java source. The full clean working directories and their Derby files remain under `_build/snap-5e37bca9/`. The platform tested for this candidate was Windows 11.

## Acceptance results

| Check | Observed outcome | Evidence |
| --- | --- | --- |
| Original receipt and promoted sale methods | Each passed 300 of 300 additional runs with no failing call or observed file exception. | [Repetition totals](repetitions.txt) · [Business results and request keys](p1-results.md) |
| Real Windows file handles | Temporary and sustained refusals were observed on current, previous and explicit-recovery replacements. Interrupt and non-retriable I/O paths passed. | [OS refusals, byte comparisons and reopened accounts](windows-cases.log) |
| Independent P2 workday and continuous grading | A new JVM read one +8.00 workday sale, five stock movements and 3/1. In the separate grading database the tissue sale collected +8.00, the exchange +2.00 and the original line retained 1 unit / 8.00. | [Independent JDBC query output](p2-route-ledger.log) |
| P2 GUI AC01–AC07 and registration recovery | 77 stages on 52 independent database paths, 895 completed named checks, 121 screenshots. Opening and loss each kept its original receipt and ledger entry after reopening at 13/5 and 8/5 respectively. | [Per-scenario facts and evidence](p2-results.md) · [Per-process stage outcomes](gui-stages.csv) |

## Human review

The approved checkout is the A two-column layout. The receiving review buttons are centered under the image card in a wide window and are left aligned on the row below the inputs in a narrow window. The reviewer’s 6 December comment “符合，保留这版” applied to the button layout. [Dated reviewer feedback](../candidate/visual-review.md)

| Independent review | Status | Observation to record |
| --- | --- | --- |
| Navigation on a 24-line receipt | **待独立人工复评** | In Chinese, freely inspect both widths, locate line 24 and read its quantity and W/S. Open the original image, return to that same line and find the review actions. Record the date, first impression, hesitation and actual readings. |
| Ticket preview and zoom perception | **待独立人工复评** | At a fixed width, compare a one-line receipt with a 24-line receipt and switch among landscape, small landscape and portrait images. Record the date and the reviewer’s own words about stretching, changes of size and button movement. |

The current screenshot sets are under `gui/inventory/many-lines/` for navigation, `gui/inventory/image-layout/` for zoom and `gui/inventory/cloth-zh/` for the review buttons in the evidence archive. The checkout pair is under `gui/workplace/grading/`. The [review kit and interactive fixture](../stock-registration/visual-review.md) remain available. Each review awaits its own human feedback.


## Failure and commit boundary

The predecessor was tested at `081dd00f548430466228fe3c238fb670f5731b87` and archived at `9645ac1a8cd80a3ac3ed955580d63fc54a55314a`. Each of its two clean Windows builds ran 272 tests and returned exit 1. In each run P1 passed 218 of 219 and P2 passed 53 of 53, with 271 passed, one failed, zero errors and zero skips. The receipt failure was `receiptNeedsCorrectionThenSelfReviewApprovesOnlyOnceWithMatchingOrdinal:57` in the first run. The promoted-sale failure was `promotedSaleKeepsOriginalActivityAndAllocationAfterActivityEditAndRestart:170` in the second. Each assertion expected `SUCCESS` and received `FAILED`.

Both original Surefire logs are preserved. The investigation subsequently captured the corresponding natural failures at the same business call sites in `diagnosis/exact-57.jfr` and `diagnosis/class-6.jfr`. Both recordings show `WindowsFileCopy.move`, `AccessDeniedException`, and the former `JsonStore.save:211` while installing the **formal snapshot**. The recordings identify the failed operation. The identity of the process that denied replacement is unknown. The original P1 freeze remains `ca0aa0a68d3bf351a1fe8d7c0b77d2fd6cc32fe5`. [Original full runs, diagnostics and both JFR files](../stock-registration/p1-investigation.zip) · [Frames independently read from the archived recordings](prior-stack-excerpts.log) · [P1 Spec AC-36 and AC-85](../../../p1/Project_Spec.md) · [IF-05 submission contract](../../../p1/Shared_Boundaries_and_Interface_Spec.md)

| Stage in the P1 JSON store | Already prepared in the same directory | Effect of a successful atomic move |
| --- | --- | --- |
| `PREVIOUS` in normal save | A forced byte copy of the current `snapshot.json` in `previous.next.json` | Installs `previous.json`. The business documents, receipts and ordinal still belong to the current snapshot. |
| `CURRENT` in normal save | The validated, serialized and forced candidate in `snapshot.next.json` | Installing `snapshot.json` commits the business facts, payment, ledger, request receipt and ordinal together. The in-memory state is then published. |
| `RECOVERY` on explicit previous-version recovery | The selected previous snapshot and its referenced attachments have passed validation. Its complete state is written and forced to `recovery.next.json`. | Installs that verified state as `snapshot.json`. The chosen `previous.json` remains available. |

The OS writer lock stays held throughout. The helper retries the same `Files.move(prepared, target, ATOMIC_MOVE, REPLACE_EXISTING)` only when the default Windows filesystem throws `AccessDeniedException` and both paths are ordinary files (checked without following links). A genuine readable handle denying delete sharing produced that class on the tested JDK. Java can report the same exception for a permanent permission refusal, so the retry window is bounded.

Each replacement has a monotonic deadline of **one second**. Delays start at 10 ms, then 20, 40 and 80 ms, and are capped at 100 ms and the remaining time. Elapsed time is rechecked after diagnostic observers and before a new move. This limits attempts and scheduled waits; wall-clock call duration also includes scheduling and filesystem I/O. A terminal failure logs the stage, attempt count and actual cause. A thread interrupted during the wait keeps its interrupt flag and the preceding native refusal as a cause. Other I/O errors terminate that move on its first failure. Normal submission returns `FAILED / PERSISTENCE_FAILED`. A failed explicit recovery prevents opening the store for writes. An uninstalled .next file is never treated as a committed account. A later preparation can overwrite it.

The retry loop only receives file paths. Authorization, accepted time, business validation, stock, pricing, serialization and receipt allocation remain outside it. The store leaves the current file in place on failure and uses atomic replacement for every attempt. The receipt and sale tests independently count acceptance and candidate preparations, compare snapshot bytes, and reopen and replay the original keys. [Implementation](../../../../src/main/java/nz/ac/aut/pdc/infrastructure/SnapshotReplacement.java) · [Transaction owner](../../../../src/main/java/nz/ac/aut/pdc/infrastructure/JsonStore.java) · [Observed P1 outcomes](p1-results.md)

## Local commits

| Commit | Changed area |
| --- | --- |
| `d84417d` | Routes current, previous and explicit recovery installations through the Windows replacement helper. |
| `597e576` | Checks the monotonic deadline before scheduling another attempt. |
| `09a12ac` | Exercises OS-level denials of the backup and recovery slots, interruption and a non-retriable filesystem error. |
| `5e37bca` | Verifies receipt creation and promoted sales with real refused moves, sustained failure, replay and recovery attachment integrity. |
