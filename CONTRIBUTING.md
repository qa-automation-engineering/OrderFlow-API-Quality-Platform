# Contributing

Keep domain logic independent of transport. Write a regression test for each defect; do not suppress a failing test or use an automatic retry to disguise flakiness. State which requirements a change affects. Update the versioned contracts only through reviewed compatibility decisions. Use unique synthetic data and service-owned database writes. Never commit credentials or generated local environment files. A pull request must contain actual test evidence and the limitations of that evidence. The release gate is mandatory and cannot be bypassed to publish a stable release.
