
# Issue Analysis Worker Operations

**Status:** Implemented backend behavior.

## 1. Purpose

Issue analysis is processed asynchronously by a background worker.

The API persists an analysis request in PostgreSQL before acknowledging it. The worker subsequently claims queued analyses, invokes the configured chat model, and persists the result.

The worker is designed to support bounded concurrency, recoverable execution leases, and protection against stale workers completing an analysis after losing ownership.

## 2. Configuration

The following application properties control background analysis.

| Property | Default | Description |
|---|---|---|
| `ai.chat.enabled` | `false` | Enables chat integration |
| `ai.worker.enabled` | `false` | Enables background worker |
| `ai.worker.concurrency` | `2` | Maximum concurrent worker executions |
| `ai.worker.poll-interval` | `1000` | Delay between polling attempts, in milliseconds |
| `ai.worker.heartbeat-interval` | `30s` | Interval between lease renewals |
| `ai.worker.lease-duration` | `120s` | Duration of an execution lease |

Both `ai.chat.enabled` and `ai.worker.enabled` must be true for background processing to run.

The worker is disabled by default.

The lease duration must exceed the heartbeat interval.

Example environment configuration:

```properties
AI_CHAT_ENABLED=true
AI_WORKER_ENABLED=true
AI_WORKER_CONCURRENCY=2
AI_WORKER_POLL_INTERVAL=1000
AI_WORKER_HEARTBEAT_INTERVAL=30s
AI_WORKER_LEASE_DURATION=120s
```

Provider configuration and API credentials must also be supplied separately.

## 3. Execution lifecycle

The analysis lifecycle is:

```text
QUEUED
   |
   | Worker claims analysis
   v
PROCESSING
   |
   +------> COMPLETED
   |
   +------> FAILED
```

The worker claims queued work using PostgreSQL row locking with `FOR UPDATE SKIP LOCKED`.

This prevents multiple workers from simultaneously claiming the same queued row.

The claim operation assigns:
- A unique claim token.
- Provider and model information.
- A lease expiry timestamp.

## 4. Concurrency control

The worker uses a semaphore to limit the number of active executions.

A slot is acquired before attempting to claim work.

If no execution slot is available, the worker skips the polling attempt without claiming another analysis.

The execution task is submitted to a bounded `ThreadPoolTaskExecutor` with zero queue capacity.

This avoids accumulating an unbounded backlog of already-claimed tasks in application memory.

Execution slots are released when:
- Background execution finishes.
- Claiming work fails.
- No queued analysis is available.
- Executor submission is rejected.

## 5. Lease renewal and ownership

While an analysis is running, a scheduled heartbeat periodically renews its lease.

The heartbeat uses:
- Analysis ID.
- Claim token.

A renewal is valid only for the execution that owns the current claim token.

If a worker loses its lease, it must not be allowed to finalize the analysis using an outdated claim token.

Completion and failure operations therefore validate claim ownership.

The heartbeat is cancelled when execution finishes.

## 6. Expired lease recovery

Expired processing leases are recovered during subsequent claim operations.

Recovery checks lease expiry and transitions eligible stale processing records back into a recoverable state according to the implemented lifecycle rules.

A recovered analysis can then be claimed again.

The claim-token check prevents an earlier worker from overwriting the result of a newer execution.

Recovery should be monitored because repeated lease expiration may indicate:
- Chat provider latency.
- Application shutdown.
- Worker resource exhaustion.
- Database connectivity problems.
- Heartbeat scheduling or renewal failures.

## 7. Failure handling

### Claim failure

If the worker cannot claim an analysis, it logs the error and releases its execution slot.

### Executor rejection

If task submission is rejected, the worker attempts to mark the analysis as failed using its claim token.

If failure persistence also fails, the error is logged separately. The execution slot is still released.

### Chat provider failure

If the chat model invocation or result serialization fails, the execution service attempts to persist a failure state.

### Heartbeat failure

A failed lease renewal is logged as a warning.

The worker continues execution, but final completion remains protected by claim-token validation.

### Database failure

Database failures during completion or failure persistence are propagated to the execution boundary and logged. Operational monitoring should investigate these failures.

## 8. Logging and observability

The worker and execution service provide logs for:

| Event | Level |
|---|---|
| Analysis execution started | INFO |
| Background submission accepted | INFO |
| Analysis completed | INFO |
| Analysis marked failed | WARN |
| Claim failure | ERROR |
| Executor rejection | ERROR |
| Failure persistence failure | ERROR |
| Unexpected background execution failure | ERROR |
| Successful heartbeat renewal | DEBUG |
| Failed heartbeat renewal | WARN |

Logs include analysis identifiers and execution duration where applicable.

Prompts, AI responses, credentials, authorization headers, and claim tokens must not be logged.

Successful heartbeat messages are DEBUG-level to avoid excessive production log volume.

## 9. Shutdown behavior

The execution executor is configured to wait for submitted tasks during shutdown, with a bounded termination wait.

The heartbeat scheduler must remain available while active execution tasks are shutting down.

The Spring bean dependency ordering ensures that the execution executor is destroyed before its heartbeat scheduler dependency.

If a process terminates before an analysis completes, lease expiry and subsequent recovery provide the mechanism for reclaiming stale work.

## 10. Operational checks

When an analysis remains in `PROCESSING` unexpectedly:

1. Check application logs for execution start and completion.
2. Check for heartbeat renewal failures.
3. Check chat provider latency and availability.
4. Check database connectivity.
5. Inspect `lease_expires_at` for the affected analysis.
6. Verify whether another worker has reclaimed the analysis.
7. Check for repeated lease expiration or failure persistence errors.

When background processing does not start:

1. Verify `AI_CHAT_ENABLED=true`.
2. Verify `AI_WORKER_ENABLED=true`.
3. Verify chat provider credentials and model configuration.
4. Verify worker concurrency and timing properties.
5. Check application startup logs for bean configuration errors.

## 11. Reliability invariants

- An analysis must be durably persisted before background execution.
- Only a valid claim token can finalize the current execution.
- Worker concurrency is bounded.
- No queued work is claimed without an available execution slot.
- Lease renewal is independent of the chat model invocation.
- Stale workers cannot overwrite results belonging to a newer claim.
- Executor rejection must not silently leave an analysis without failure handling.
- Execution slots must be released on every submission and execution exit path.
