# Test strategy

The priority is business-risk coverage: duplicate monetary effects, negative stock, ownership boundaries, incompatible contracts, partial failure, explicit lifecycle transitions, bounded recovery and concurrent cancellation/shipment.

Current authored invocation inventory: functional 58/45, integration 34/30, contract 25/25, E2E 20/20, asynchronous 21/20, data 21/15, resilience 19/15, authorization 12/10. Total 210, exceeding the original 180 minimum. Source inventory is not execution evidence.

The exact baseline e5a333c completed 199/199 invocations in each of three clean full runs, with 8/8 service-level controlled defects detected. Its scope predates the new explicit lifecycle and DLT work. The candidate must complete all 210 cases in three fresh independent environments, 8/8 service defect experiments, the coverage and contract gates, actual monitoring and Allure, dependency review and final engineering review. No old result can be counted against the new commit.
