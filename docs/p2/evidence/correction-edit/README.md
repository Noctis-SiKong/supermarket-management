# Receipt correction edits across queries on Windows

The Windows executable at **`f3aba1601a1d52eaa67a607683387a9ad6133a08`** passed the receipt correction checks on this page. Its SHA-256 is **`EF6355A6FBDE9A0D4A9794AA0056811DF639818F6E22540A5B6B99F7D05381F3`**. The tests compare the signed-in clerk's actual Swing form with independent Derby connections. They also distinguish text in a quantity field, a change applied to the on-screen line and the form last saved in Derby. [Package and evidence identities](identity.json) · [Windows launcher and grading accounts](../../../../README.md)

## Defect and repair

The previous executable was tested at `7076bb73d14a415ee2d390a6fcc645fe0651a36e`, with evidence archived in `fba38db0d9953e218d129e050c69c066eb1d36cb`. Its SHA-256 was `40E807942FB42FCE051E2ED6888A9ABE2CC33E3138C8F08FBB3B8E331675F679`. Its 286 JUnit cases and 80 desktop stages belong to that package. On the old package, refreshing the list reloaded the stored receipt, overwriting unsaved lines and text. The failed exact-number lookup cleared the existing editor and put back the mistyped number. A fresh reproduction on RCV-001001 / RL-001002 recorded 2 and “Counted twice” before each action, 3 / empty after refresh, and zero displayed lines / empty after the mistaken open. Derby retained version 3 and three units at D2 6. That earlier-package probe did not exercise local images. The first reproduction driver tried to read a now-hidden note as a visible control. The retained rerun inspected its text even when hidden. Both observations are under `prior/` in the [raw archive](acceptance.zip). [Previous delivery](../receiving-workspace/README.md)

For an active correction, refresh updates the candidate list and rechecks the original account, document, assigned round and version. A failed attempt to open another document independently rechecks the original. A successful check leaves the editor in place, including the selected line and slot, unapplied text, applied quantities, explanation and selected image bytes. The two refusal paths give the same feedback for missing and out-of-scope numbers. A temporary verification failure withdraws the restricted fields and image and offers a new check. A copy of the local edits can be restored only in that login for the same live round and version. The page discards it after logout, loss of access or an intervening save. Original-image pagination rechecks access. Existing explicit save, same-number resubmission and review operations own their business changes. [Receipt page](../../../../src/main/java/nz/ac/aut/pdc/p2/ReceiptPage.java) · [Receipt service](../../../../src/main/java/nz/ac/aut/pdc/p2/Receipt.java)

| Local change | Commit |
| --- | --- |
| Correction desktop suite and isolated fixture directories | `6607db8` |
| Application fix in ReceiptPage, Receipt, Desktop and InventoryPanel | `e7d6de59a4762e896c52a31ac871e8c4d4826c4f` |
| Editable values, images, cancellations, posting checks and independent JDBC snapshots | `ec84b82854a8a5f43cd8c0fbb91bdd1c77593f31` |
| Two-window access, stale versions and failed verification in JUnit and Swing | `f3aba1601a1d52eaa67a607683387a9ad6133a08` |

Scope follows [Spec §2.1 and AC02](../../Project_Spec.md), [PRD §§1.1, 1.4 and 4](../../Project_PRD.md), [ERD §§4.2, 8.1 and 9.1](../../Project_ERD.md) and the [shared receipt and recovery boundaries](../../Shared_Boundaries_and_Interface_Spec.md).

## Results on the same candidate

| Check | Outcome | Evidence |
| --- | --- | --- |
| Normal full Wrapper verify and assembly | **289/289 JUnit passed**, P1 228 and P2 61. Zero failures, errors or skips. The inherited Windows JSON replacement tests ran. | [All cases](junit-cases.csv) and archive `junit/`, `verify.log` |
| Packaged Windows desktop | **98/98 stages** across 73 independent file stores, 1728 completed named checks, 235 desktop screenshots and 61 input receipt images (296 PNGs). Runner exit 0. The simulated financial interruption before intent commit exited 43 as required. | [Stage, fixture, process and exit index](gui-stages.csv) |
| Correction input and authority | **18/18 new stages**, 529 named checks, 40 desktop screenshots and 54 input receipt images (94 PNGs). Queries preserved or withdrew edits according to current authorization. The unchanged-authorization cases advanced the version only on explicit business actions. | [Before/after screenshots, hashes and account sequence](corrections.md) · [Twelve access branches](access-results.md) · [Per-operation database observations](correction-ledgers.csv) |
| AC01–AC07 | All seven passed on the packaged desktop. The saved-quantity correction and the explanation-only receipt used independent stores. | [Per-scenario results and original requests](p2-results.md) |
| Independent product route | Reopened at 3/1 with five stock movements and one +8.00 collection. Attempted transfer of four and sale of two were refused with zero account delta. Two fresh JVMs used the packaged production classes. | [Independent JDBC final accounts](route-ledger.log) |
| Same-store grading and stock registrations | The original tissue sale collected +8.00 and the exchange +2.00. The original sale line retained one unit / 8.00 and two travel cups remained on the shelf. Both original-page and new-process recovery returned the original opening at 13/5 or loss at 8/5, with one posting each. | [Business routes and registrations](p2-results.md) |

The stable A two-column checkout and approval action group remained in the full desktop regression. The wide group is centered below the image card. The narrow group starts at the left on the next line below the inputs. Windows is the platform tested. No macOS or Linux desktop run was performed for this candidate.

## Run and reproduce

The clean detached Windows 11 x64 checkout had no build output. The run used Microsoft OpenJDK 17.0.8, Maven Wrapper 3.3.4 / Maven 3.9.11, Derby Embedded 10.16.1.1 and JUnit 4.13.2. The dependency cache had already been populated. The full build and the full GUI runner each exited 0. Desktop controls were driven in processes using the recorded packaged JAR. The archive includes `environment.log`, `verify.log`, `gui.log`, `launcher/launches.log`, the full Surefire reports, the two independent workday phase logs and the route SQL reader.

```powershell
.\mvnw.cmd -B --no-transfer-progress --offline verify
.\scripts\verify-p2.ps1 -Offline -Gui -LauncherOnly
```

To rerun the new 18-case suite against the already verified JAR and matching test classes, the following command selects fresh store and evidence directories by default.

```powershell
.\scripts\verify-p2-gui.ps1 -Suite ReceiptCorrections -SkipBuild -Offline
```

The main launcher is `run.cmd`. A fresh local store can be selected with `run.cmd --db "<new store path>"`. [Archive of raw results](acceptance.zip)

## Independent human review

| Task | Status |
| --- | --- |
| Free observation, selection by business clues, product identification, arrival and warehouse/shelf readings, and return to the original line | Awaiting independent human review |
| At a fixed width, compare short/long receipt previews, navigate and zoom in one original viewer and restore the whole image | Awaiting independent human review |

The previous review comments and accepted layout decisions retain their original attribution. Both tasks require a person's actual observations on the desk. The [facilitator guide](../receiving-workspace/review.md) describes the blind protocol. A fresh copy of the [unchanged review fixture](../receiving-workspace/review-store.zip) can also be used with this JAR. Keep the receipt pending during the exercise.
