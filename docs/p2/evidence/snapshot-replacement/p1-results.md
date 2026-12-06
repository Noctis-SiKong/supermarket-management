# P1 Windows snapshot verification

The revised candidate is `5e37bca921e632b609edd81561fdfc0cd1d2fd53`. The observations below are from clean build A, SHA-256 `7D28DCAC3B8383B5B6CA55B45860811692B6CA900D90764F34D96FF135A17DB9` for its packaged JAR. The two Windows business fixtures and each persistence fault fixture used independent JUnit temporary directories. Both clean builds ran the same cases. [Windows case logs](windows-cases.log) · [Both full Surefire reports and build logs](acceptance.zip)

## Two original business operations

| Original JUnit method in build A | First call | Final original facts |
| --- | --- | --- |
| `receiptNeedsCorrectionThenSelfReviewApprovesOnlyOnceWithMatchingOrdinal` | Receipt created once at ordinal 2. Create key `a0548a01-a68e-4deb-b5fb-02cffa9951cb`. | Receipt `33824b15-480a-3456-8760-cc1187d6d6f1`, stable line `76f13b55-e2f2-37e3-a3b8-5c912be35c3d`. Approval key `6970eeac-182a-4b4c-b648-ed75e4dfdf0f`. Creation for four units, return for correction and correction to three produced zero stock entries. Approval added exactly one W +3 at ordinal 5, zero money entries. Reopening and replaying either key preserved the final bytes and ordinal. |
| `promotedSaleKeepsOriginalActivityAndAllocationAfterActivityEditAndRestart` | Saving the 3.33 product, opening five shelf units and saving the 90% offer each returned SUCCESS. Sale key `f46ddd17-50c8-4aae-b1fc-adcf35eee360` returned SUCCESS at ordinal 4. | Sale `8f0bcc51-996c-30f6-9de2-83659f57a64d`, line `35ebc419-f612-3efd-8424-9d3dfd1229ff`. Three units cost 9.99 gross, 1.00 discount, 8.99 paid. One S −3 left two shelf units and one +8.99 payment. After changing the active offer to 50% and reopening at ordinal 5, the original line still carried the 90% offer and the same allocation/payment. |

The successful status carries no error code (`code=null`). A replay returns the saved receipt with its replay flag set. For each original method, the repetition harness selected the compiled build-A JUnit method by name and created a fresh fixture per round. The last column counts exceptions at failed filesystem attempts captured by the store logger. One method round performs setup, the original confirmation and later business operations. Its exception count can include any of those replacements. The business-return failure counts come from the separately asserted operation results. [Repetition totals](repetitions.txt) · [Per-round requests, test results and exception events](acceptance.zip)

| Method | Successful calls / attempts | Failed calls | File exceptions observed during repetitions |
| --- | ---: | ---: | --- |
| Receipt correction and approval | 300 / 300 | 0 | 0 observed file exceptions |
| Promoted sale and reopen | 300 / 300 | 0 | 0 observed file exceptions |

## Controlled Windows refusals

A real read handle opened with `NOSHARE_DELETE` protected the target. A logging observer released or retained that handle only after receiving an actual `AccessDeniedException` from the attempted atomic move with the expected stage and target path. The named observations in the [Windows logs](windows-cases.log) distinguish the filesystem exception, the business result and the reopened ledger. Elapsed milliseconds below measure the complete held call, including I/O and scheduling. For the temporary holds Surefire timed the entire case, including setup and reopen checks. Those durations were 0.148 s for receipt creation, 0.142 s for the sale, 0.113 s for installing the backup and 0.085 s for explicit recovery.

| Move and fixture | OS observations | Call result and independently checked persisted state |
| --- | --- | --- |
| CURRENT, temporary hold on receipt creation | 1 denied move(s) | First call SUCCESS. Request `993e865e-aeb6-422e-904d-a9aeb8575384` created receipt `b4787283-900c-3cae-8c73-abcae689e016` / `abad7541-35e8-3954-b1b0-70b459708632` at ordinal 2. The accepted clock and preparation hooks each ran once. Approval `287226db-0c72-47f0-b9a7-2b31e706d190` produced one W +3 at 5. Reopen and original-key replay preserved all facts and bytes. |
| CURRENT, temporary hold on promoted sale | 1 denied move(s) | First call SUCCESS. Request `14949035-b000-49f3-af47-8b57efa5236b` posted sale `afec7035-80a1-34ea-b01b-12f0f095cf5d` / `6d3a6856-c8ec-320d-8a4d-7ce3b033b281` once at ordinal 4, one issue of three and one +8.99. The accepted clock and preparation hooks each ran once. Price snapshot and 8.99 payment survived offer edit, reopen and replay. |
| CURRENT, persistent hold on promoted sale | 12 denials, 1014 ms | FAILED / PERSISTENCE_FAILED for `152ba6a9-3c83-4a42-b292-2c17fe7c8d66`. Reopen at 3 returned NOT_FOUND; five shelf units, zero sales, zero money rows. After release an explicit submission on that same key posted one sale at 4. A further reopen and same-key replay retained one +8.99 and two shelf units. |
| PREVIOUS, temporary hold | 1 denied move(s) | SUCCESS for `76a96d80-a59d-427b-83cb-5bdc1970cffc`. Ordinal 2 → 3. Clock, validator and preparation hook each ran once. Between backup and current installation the formal snapshot still contained the old bytes. Reopening and replay yielded the saved receipt at 3. |
| PREVIOUS, persistent hold | 12 denials, 1012 ms | FAILED / PERSISTENCE_FAILED for `4235c621-4496-48e8-a056-b2ad24af11d8`, ordinal 2. Zero calls to the before-current hook. Formal and prior files matched their respective pre-call bytes. After release the reopened store returned NOT_FOUND and the same-key submission advanced ordinal 2 → 3 once. |
| RECOVERY, temporary hold | 1 denied move(s) | Explicit recovery installed the validated prior version once and preserved its backup bytes. Reopen returned the original `846f11ab-566a-4377-8506-25ccda42b715` receipt at 1, with `60805aa0-b9ee-4d78-8963-52f50d7fdc30` absent. |
| RECOVERY, persistent hold | 12 denials, 1013 ms | Constructor raised RECOVERY_WRITE_BLOCKED, with underlying AccessDeniedException. The corrupt current bytes and valid backup were preserved independently. Normal open remained blocked. After release, a new explicit recovery restored the original receipt at 1. |
| CURRENT, interrupted wait | 1 denial(s) | `f49f9868-2ada-4e13-b713-f3d0e39e819d` returned FAILED / PERSISTENCE_FAILED, interrupt flag true, no receipt, ordinal 2 and the original current bytes. |
| RECOVERY, missing prepared file | First move, NoSuchFileException | Constructor raised RECOVERY_WRITE_BLOCKED immediately at attempt 1. The previous and current files retained their respective original bytes. |

### Byte-level comparisons from build A

| Fixture | Formal snapshot before | Comparison after the call |
| --- | --- | --- |
| Receipt released during confirmation | `dd82a5face5d79a3923671225d4ade8ef18951bca3f33d2494a09c088fb96261` | Backup matched the previous formal file byte for byte. New current SHA-256 `1ad3d5f021c7041671423708865180002d094d32bba6dae91260404a7e54effd`. |
| Sale released during confirmation | `60aac3e8173d79ae045dccbb288dde4f92ab2161fd4bcfd864b0fffe820745c5` | Backup matched the previous formal file byte for byte. New current SHA-256 `11dce4b9a1c21b13b7a337235000499366fe3e5d78c5b8f121446f7b09fc49a5`. |
| Sale held through the deadline | `7b34ff5ffbe8419863e82eee3dd1f8d235781747d82adb86572d7e1f5edf72ae` | Current SHA-256 remained `7b34ff5ffbe8419863e82eee3dd1f8d235781747d82adb86572d7e1f5edf72ae`. |
| Backup slot released | `8b6343331bd87be22849c40477032438b036ae98af79fb6bf12b978752415849` | Backup matched these old bytes. Prepared and finally installed current both had SHA-256 `5a2e0604e6f6ae8f6d794daa202ebcb3a029938b28ea5551265cc7018971c838`. |
| Backup slot held through the deadline | `67e395a1719c0e71697ad80e6898a292331d78d307cc4783ac9ce21527b59c3c` | Current kept the original bytes. Earlier backup retained SHA-256 `3754a813ed221b34fecd1902166e8a51e691d1d60af45190a76557d0f5f4bb84`. |
| Explicit recovery held through the deadline | `a3e5410026a0dd73ea296b6ee61610580cf22937fe1e6e75514da8fcd0dd5607` (deliberately damaged) | The damaged current file remained byte-identical. Verified previous SHA-256 `03cec3f2aa791da39069b4bc36f8036f771a769905ee1ac7cdd7e741d572ebc7`. |

The inherited pre-move fault, corrupt current refusing writes, missing or hash-mismatched attachments during explicit recovery, complete previous-version recovery and continuation at `last+1`, writer exclusion, authenticated original-key replay, and cross-midnight acceptance/price tests passed in both clean builds. Domain validation precedes file installation. A failed explicit recovery kept the current snapshot intact. [Test cases and original output in both builds](acceptance.zip)

## Earlier Windows candidate

The preceding two clean runs tested `081dd00f548430466228fe3c238fb670f5731b87`. Each reported 271 passed out of 272, with 218/219 P1 and 53/53 P2. The first receipt creation assertion at historical line 57 and the second sale confirmation assertion at historical line 170 each received FAILED where SUCCESS was expected. The two original Surefire runs recorded their assertion failures. The diagnostic recordings came from separate subsequent runs on the first candidate's original compiled classes. In `exact-57.jfr` and `class-6.jfr` respectively the recorded AccessDeniedException passes through WindowsFileCopy.move, Files.move and JsonStore.save at historical line 211 (installing the new formal snapshot), then the corresponding business method. The external process responsible for the denial remains unidentified. Original evidence archive commit `9645ac1a8cd80a3ac3ed955580d63fc54a55314a`. Diagnostic extracts are under `history/` in the [current archive](acceptance.zip).
