# Sequence — Issue Analysis, Retrieval Degradation, and Debugging

```mermaid
sequenceDiagram
  actor D as Developer
  participant C as API Controller
  participant A as Authorization Service
  participant O as Workflow Orchestrator
  participant R as Retrieval Capability
  participant P as PostgreSQL / pgvector + FTS
  participant E as Embedding Adapter
  participant G as Debugging Capability
  participant L as Chat Model Adapter

  D->>C: POST issue analysis
  C->>A: authorize project + capability
  A-->>C: allowed project scope
  C->>O: request analysis enqueue
  O->>P: check/insert unique active execution
  alt Existing QUEUED or RUNNING execution
    P-->>O: existing execution ID
    O-->>C: conflict with existing execution
    C-->>D: 409 ANALYSIS_ALREADY_IN_PROGRESS + executionId
  else No active execution
    P-->>O: execution persisted with pre_analysis_status
    O-->>C: new execution ID
    C-->>D: 202 Accepted
  end
  O->>R: issue + authorized scope
  R->>E: embed query (if semantic retrieval enabled)
  alt Embedding provider available
    E-->>R: query vector
    R->>P: hybrid SQL query with tenant/project/lifecycle predicates
    P-->>R: authorized lexical + vector candidates
    R->>R: deterministic applicability evaluation
    alt Applicable candidate
      R-->>O: candidate(s), provenance, caveats
    else No sufficient candidate
      R-->>O: NO_MATCH or INSUFFICIENT_EVIDENCE
      O->>G: redacted issue + retrieval context
      G->>L: structured hypothesis request
      L-->>G: structured hypotheses
      G-->>O: validated hypotheses + uncertainty
    end
  else Embedding provider unavailable
    R->>P: lexical-only query if configured
    alt Lexical fallback enabled and available
      P-->>R: lexical candidates
      R-->>O: SUCCESS with lexical candidates + degradedMode=LEXICAL_ONLY
    else
      R-->>O: MEMORY_UNAVAILABLE (not NO_MATCH; no semantic or lexical result)
      O->>G: redacted issue + retrieval-unavailable context
      G->>L: structured hypothesis request
      L-->>G: structured hypotheses
      G-->>O: hypotheses with explicit no-history caveat
    end
  end
  O->>P: persist result and terminal execution state
  D->>C: GET execution
  C->>A: authorize execution/project
  C->>P: read result
  C-->>D: result/status
```

## Guarantees

Authorization scope is established before retrieval and passed to the SQL repository. Embedding failure is not interpreted as zero historical matches. The MVP applicability evaluator is deterministic/rule-based: it checks component, error signature, root-cause compatibility, version/environment constraints, prerequisites, verification strength, and lifecycle/provenance. No LLM is called for applicability scoring in MVP; AI may summarize the reasons after the deterministic decision, but cannot override it. AI debugging hypotheses remain unverified.


Concurrency invariant: at most one QUEUED/RUNNING ISSUE_ANALYSIS execution per issue. Preserve `pre_analysis_status` so a reopened issue returns to `REOPENED` when analysis ends without a verified resolution.
