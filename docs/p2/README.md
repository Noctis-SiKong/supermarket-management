# P2 design and delivery

The Windows code freeze is tagged `p2/windows-freeze-20261207` at `a1c3633`. The following records cover the development leading up to that release.

| Reader's task | Where to look |
| --- | --- |
| Run a fresh checkout and use the demonstration accounts | [Windows startup and grading route](../../README.md) |
| Trace a requirement from a reviewer's request to the code change and its observed result | [Development decisions, commits and evidence](Delivery.md#development-decisions-and-evidence) |
| Check the preceding candidate's complete test run, including its two failures | [JUnit cases](evidence/pre-freeze-windows/junit-cases.csv) · [GUI stages](evidence/pre-freeze-windows/gui-stages.csv) · [Business-route ledger extracts](evidence/pre-freeze-windows/route-ledger.txt) |
| Inspect the freeze candidate's two targeted retests or repeat them on Windows | [Freeze record and commands](Delivery.md) |
| Review sanitized P2 AI-assisted development, prompt-engineering and audit session logs | [P2 AI session logs](evidence/ai-sessions/README.md) |

## Changes after the Windows freeze

The local practice and grading profiles, dynamic activity scope, checkout search, submitted returns, manager review, counter handover and seeded-sale lookup are recorded in the [shop practice revision](Shop_Practice_Revision.md). Use that revision for the changed clauses in the current development tree. The table below identifies the original editions used for historical runs.

## Approved design editions

The user approved the business content of Spec v1.1, PRD v1.1 and ERD v1.0 together on **2026-12-03**. The first English publication and the audited corrections both date to **2026-12-04**. The business versions retain their December 3 approval. The two English columns identify the bytes before and after correction.

| Official English edition | What to read it for | First English publication SHA-256 | Corrected English SHA-256 |
| --- | --- | --- | --- |
| [Spec v1.1](Project_Spec.md) | Consolidated course constraints, scope, six December decisions and seven acceptance scenarios | `7c50b950f4966268e297399e8a52282573c93fa977602fa7031111f9f698043a` | `4a707e9c06b21f2c08b2e8bda5f93fac27f2be075266d8894a403c71048f71ff` |
| [PRD v1.1](Project_PRD.md) | Role tasks, GUI behavior, grading data and the three-step route in §2.3 | `101015338fc7c919f8ab9ca86469b89020d66eaa462e6c8db204fd87ca6b98bd` | `c2f2e77f529263c49de1b9dae4522363af1fb256f6396107bf7ee9aa3ae16b12` |
| [ERD v1.0](Project_ERD.md) | Four relationship diagrams, data dictionary, authorization, transactions and database verification | `706939e31315964f1abe0212f00fa94088bd0be6b8c9cdf76c143e99ae4f29a2` | `0f342876444df6671bc12f932cdbd90da5d475de11094b82b528a93f02b8d3ca` |

### Frozen interface contract

The user approved [Shared Boundaries and Interface Specification v1.0](Shared_Boundaries_and_Interface_Spec.md) on **2026-12-05**. It defines the calls between the GUI, application, domain and data-access layers, including authorization, transaction ownership, recovery and the expected observations for AC01–AC07.

| Edition | SHA-256 |
| --- | --- |
| Chinese text approved at review | `f79c9700710de824a0d38485a96fc55d8a9d8694d667dd28d9c512f76202b43b` |
| Chinese edition with the freeze status recorded | `7db3ae63db7f38252ab0dcceeab1532bf01672c436ac937c7f40a6f50dcd93a7` |
| Official English edition | `15d8712c5e803d62eb764e4a62949b131728fce70f66e3f15e9192f5c16138bd` |

### Source and equivalence record

The English Spec incorporates the earlier English v1.0 and the six approved amendments. The PRD and ERD follow their approved Chinese texts. Each edition was checked against both Chinese copies and the freeze record for scope, permissions, state transitions, quantities, amounts and acceptance IDs. The PRD retains its continuous grading route and independent examples. The ERD retains its diagram cardinalities, dictionary fields, transaction owners and pending assertions.

The hashes below preserve four distinct sets of Chinese bytes. The review originals precede approval. The freeze-registration column identifies the files registered on 2026-12-03. The subsequent layout edit changed relative links and shortened introductory source references in the in-project copies. The external Chinese copies retain those references. Comparison with the freeze-registration texts found the same business content in both sets. The corrected editions were checked against the Chinese baselines for AC04 request keys, document-wide exchange ordering with per-line entitlements, configuration creation, saleable stock and successful commit order. The Spec course requirements were also checked against Projects1and2.pdf, p. 8. The PRD §2.3 grading route is byte-identical to the first English edition.

| Business version | Chinese at review | Chinese at freeze registration | Chinese after project layout | External Chinese translation source |
| --- | --- | --- | --- | --- |
| Spec v1.1 | `4d31342fd089905e7f97f98e16a806b5dce9afefb28e0de6ec56a18b35d982f1` | `5edc5fdb006312e57e1bfb7ece8f09e9d83be3bf742535af40be9216a7358173` | `9bed6c7c8b54f2df6da3e18759af8094e14907fec271acb1bfc792128d03a337` | `a5babf33e36981d4f4b7bc741f1e1beca84b20920b930eb663ac3ff78e0ffc35` |
| PRD v1.1 | `9b02d0783f8a82cee73a37cc5b75d5491143a522422a01bc3c14e000af8e7a03` | `74286380b0648f4aa2f57261913fc57ec1f80ee33dfffadd9fdf80f25e0a232e` | `59b0be9487c4a609806bc057a9198ec2bae7e57b2af3d26944c402c8126da49b` | `473708b74c46a7c732df6497e367e7203aa3878af1fc5163bd9738c9e1652304` |
| ERD v1.0 | `f972addb8b23c4589c409fd4de994d5b490fe76c44ba27028a223d6451843d88` | `ec8f942f7f625eeba0d20e7526ee706b731fc52e54a7e964f144494c46e5c3b3` | `29c52ee40afa0a9ebae2b84710f102b972c57aab750617b9468dee477d4c5fe4` | `2ac4a39083a21666d4a808aac5af824b0f89c02bfd507f78623df8075486c460` |

### Inherited implementation and verification

The [P1 baseline](../p1/README.md) at `ca0aa0a` defines the inherited business. Consult the [P1 implementation log](../p1/P1_Implementation_Log.md) and [P1 interface contracts](../p1/Shared_Boundaries_and_Interface_Spec.md) for original commit-specific evidence. The [archived P1 test log](evidence/audit-test.log) reports 219 tests in the P1 build, with zero failures, errors or skips. Its SHA-256 is `7ab077d0ac227ba3c3487ebc279d6de028f9e2acbd364b6596a15dc018706358`.

The four frozen documents capture the requirements as approved. The [P2 delivery record](Delivery.md) links the Swing and Derby implementation, the two measured business routes, the seven GUI scenarios and the subsequent human visual review.

### Submission planning

The course requires a single ZIP with the runnable project, report and video. Retain the Git history and include the project's own `.git/` directory. When packaging from a linked worktree use a standalone clone. See [course constraints in the Spec](Project_Spec.md#1-course-constraints).

[Documentation index](../README.md) · [Project home](../../README.md)
