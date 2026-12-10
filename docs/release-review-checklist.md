# Final release review

A technical acceptance artifact is generated from the exact clean commit only after three full green runs, eight detected service defects and the strict quality job. It is not independent human approval.

The reviewer must inspect the exact tested revision and the linked CI artifacts. Confirm:

- 210 catalogued scenario invocations in each of three fresh full environments, with no failed/skipped invocations or omitted categories.
- Pact provider, PostgreSQL migrations, measured coverage and real monitoring/Allure evidence.
- All eight controlled service defects detected by their designated business assertions; original sources were not changed during defect verification.
- Explicit lifecycle, cancellation ordering, bounded recovery and notification acknowledgement behavior (D21, K21, R16–R19, A12, I27–I30).
- Scoped SBOM/advisory/license results, source review, pinned external dependencies, and no committed actual credentials.
- No unresolved critical/high findings, no fictitious results, and reproducible one-command disposable lab execution.
- Publication uses the synthetic source/documentation only, not the raw authenticated lab logs.

Record the reviewed commit, decision, reviewer identity, review date, actual observations and supporting artifact hashes in the final review evidence. Do not mark the review PASS on missing evidence or count the automated checker as independent human review.

The release workflow verifies the exact revision and all review artifact hashes. Publication remains an explicit separate operation.
