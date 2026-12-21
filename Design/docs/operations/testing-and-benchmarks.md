# Testing Strategy and Retrieval Benchmark

**Status:** Revised v0.4.0 proposal

## 1. Test layers

- Unit: domain transitions, authorization policies, applicability rules, redaction, prompt/output validation, retry decisions.
- Repository integration: Flyway migrations, tenant predicates, pgvector query behavior, FTS, constraints, query plans.
- API integration: authentication, validation, error contract, IDOR, reviewer actions.
- Worker integration: outbox atomicity, locking, retries, idempotency, revision mismatch, reconciliation.
- Contract: embedding/chat adapters, malformed output, timeout, rate limit, incompatible vector dimensions.
- End-to-end: Developer A publishes verified learning; Developer B retrieves; unauthorized C cannot.

## 2. Synthetic benchmark

Create at least 60 labeled engineering cases across database, Spring configuration, auth, HTTP/API, Docker/deployment, concurrency/performance, build/dependency, and observability. Include paraphrases, exact stack traces, near-duplicate symptoms with different root causes, version mismatches, stale fixes, no-match cases, and malicious prompt-injection text.

## 3. Compare retrieval modes

- Keyword-only baseline.
- Vector-only baseline.
- Hybrid lexical + vector + metadata filters.

Use the same corpus, query labels, and access scopes. Tune on a development split and report final results on a held-out split. Measure results separately for same-project, organization-shared (if enabled later), and unauthorized cross-project attempts.

## 4. Metrics

- Recall@k and precision@k for candidate retrieval.
- MRR or nDCG for ranking quality.
- False-positive applicability rate.
- Abstention precision for no-match/insufficient-evidence cases.
- Cross-tenant/project leakage count (must be zero).
- p50/p95 retrieval latency and index lag.
- Confirmed memory reuse rate and time-to-confirmed-resolution.
- Provider error rate, retry count, token/embedding cost.

## 5. Release gates

- Zero cross-tenant/project leakage in automated tests.
- Zero unapproved/revoked learning returned in normal search.
- No false `NO_MATCH` when retrieval provider is unavailable.
- Duplicate event replay creates one current index revision.
- A stale revision is never served.
- Report benchmark data and limitations; do not invent performance claims.


## Release-gate targets (initial demo-scale thresholds)

- **Authorization:** zero cross-tenant or cross-project retrieval leaks across the full security test suite; any leak blocks release.
- **Database-only retrieval latency:** p95 < 2 seconds at the documented demo workload, excluding LLM and embedding provider latency.
- **Retrieval quality:** Recall@5 >= 0.85 on held-out cases where a valid approved learning exists. Report precision@5 alongside it; do not optimize recall by returning weak matches.
- **Abstention:** >= 0.90 precision on the benchmark subset where the system abstains (abstentions should generally be correct), and false-positive applicability <= 0.05 on held-out negative/different-root-cause cases.
- **Dataset:** at least 60 synthetic cases, split by root-cause family into development and held-out sets to prevent near-duplicate leakage. Publish dataset version, query labels, relevance judgments, and calculation scripts with benchmark results.
- Thresholds are acceptance targets, not claimed achieved metrics. If the dataset is too small for stable estimates, report confidence intervals and expand it before production claims.
