# Graph Report - NDR-RP  (2026-12-25)

## Corpus Check
- 187 files · ~97,661 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 9 file(s) not represented in the graph (top: .properties 5, (none) 2, .example 1)

## Summary
- 1562 nodes · 2994 edges · 123 communities (68 shown, 55 thin omitted)
- Extraction: 83% EXTRACTED · 17% INFERRED · 0% AMBIGUOUS · INFERRED: 498 edges (avg confidence: 0.85)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `acc784df`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- AppProperties
- page.jsx
- .handleCustomerTurn
- ChatController.java
- AiUsageLog
- Jedis — Redis Search quick reference
- .ingestNdrCreated
- redis-py — Redis Search quick reference
- RedisVL — Redis Search quick reference
- Message
- RescueOutcome
- Add Agent Playbooks
- BrandConfig
- PricingProps
- DeliveryPolicyValidator
- ShipmentEvent
- IdempotencyRecord
- .health
- Changelog
- TmsClientTest.java
- .enforceRateAndCooldown
- SlaProps
- Redis Connections
- InboundTurnOrchestratorTest
- Choose HNSW vs FLAT Based on Requirements
- Supabase
- TmsClient.java
- Changelog
- 3. Provision
- Writing Guidelines for Postgres References
- Redis Search Query Syntax Primitives
- Intent
- RedisProps
- Redis Security
- healthcheck
- Redis Search
- run_eval.py
- Add Lens
- Redis Observability
- Redis Semantic Cache
- Add Agent Memory
- Redis Clustering
- Redis Core
- Build FT.AGGREGATE Pipelines in the Correct Stage Order
- Section Definitions
- Add Intent Router
- ConversationStatus
- DESIGN.md — Dellivery NDR Rescue
- spec.md
- Dellivery NDR Rescue
- Add Redis Iris
- PendingAction
- Dellivery NDR Rescue — Reconciled Context Summary
- Dellivery NDR Rescue — Project Context & Specification
- Redis Docs MCP
- Redis setup in this project
- Choose the Right FT Command for the Job
- Shape Search Results with RETURN, SORTBY, HIGHLIGHT, SUMMARIZE
- NdrRescueApplication.java
- Issue tracker: GitHub
- context-summary.md
- Dellivery NDR Rescue — Specification
- Agent skills
- Debug Queries with FT.EXPLAIN, FT.PROFILE, FT.INFO
- Index Only Fields You Query
- Master Redis Search Query Syntax
- Implement RAG Retrieval Against Redis Correctly
- Control Tokenization with NOSTEM, LANGUAGE, STOPWORDS, PHONETIC
- Supabase Postgres Best Practices
- Antigravity Step-by-Step Prompts — Dellivery NDR Rescue
- Domain Docs
- Paginate Large Aggregations with FT.CURSOR
- Tune FT.CREATE Options for Memory and Indexing Cost
- Combine Lexical and Vector Search Correctly
- Manage Indexes for Zero-Downtime Updates
- Implementation Decisions
- Use DIALECT 2 for Query Syntax
- Write Performant Queries
- Day 1 — Backend Foundation, Memory, Safety Gates & Dual AI
- Dellivery NDR Rescue — Discovery Summary
- Run KNN, Range, and Pre-Filtered Vector Queries
- next.config.mjs
- advanced-full-text-search.md
- advanced-jsonb-indexing.md
- conn-idle-timeout.md
- conn-limits.md
- conn-pooling.md
- conn-prepared-statements.md
- data-batch-inserts.md
- data-n-plus-one.md
- data-pagination.md
- data-upsert.md
- lock-advisory.md
- lock-deadlock-prevention.md
- lock-short-transactions.md
- lock-skip-locked.md
- monitor-explain-analyze.md
- monitor-pg-stat-statements.md
- monitor-vacuum-analyze.md
- query-composite-indexes.md
- query-covering-indexes.md
- query-index-types.md
- query-missing-indexes.md
- query-partial-indexes.md
- schema-constraints.md
- schema-data-types.md
- schema-foreign-key-indexes.md
- schema-lowercase-identifiers.md
- schema-partitioning.md
- schema-primary-keys.md
- security-privileges.md
- security-rls-basics.md
- security-rls-performance.md
- _template.md
- 0002-webhook-only-prod-no-flyway.md
- triage-labels.md
- ai-usage-log.md
- com.dellivery:ndr-rescue

## God Nodes (most connected - your core abstractions)
1. `Conversation` - 64 edges
2. `AppProperties` - 63 edges
3. `Shipment` - 62 edges
4. `AiUsageLog` - 45 edges
5. `Message` - 44 edges
6. `RescueOutcome` - 41 edges
7. `TmsClient` - 41 edges
8. `InboundTurnOrchestrator` - 40 edges
9. `ShipmentEvent` - 35 edges
10. `BrandConfig` - 32 edges

## Surprising Connections (you probably didn't know these)
- `5. State Machine (`ConversationStatus`)` --references--> `ConversationStatus`  [INFERRED]
  docs/context-summary.md → backend/src/main/java/com/dellivery/ndr/domain/ConversationStatus.java
- `End-to-End Flow` --references--> `PiiProtectionService`  [INFERRED]
  project_context_specification.md → backend/src/main/java/com/dellivery/ndr/safety/PiiProtectionService.java
- `Backend JUnit 5 Suite (`cd backend && .\mvnw.cmd test`)` --references--> `InboundTurnOrchestratorTest`  [INFERRED]
  docs/test-log.md → backend/src/test/java/com/dellivery/ndr/service/InboundTurnOrchestratorTest.java
- `Backend JUnit 5 Suite (`cd backend && .\mvnw.cmd test`)` --references--> `TmsClientTest`  [INFERRED]
  docs/test-log.md → backend/src/test/java/com/dellivery/ndr/tms/TmsClientTest.java
- `4. Safety Gates & Policy Rules (Owner-Locked)` --references--> `PiiProtectionService`  [INFERRED]
  docs/context-summary.md → backend/src/main/java/com/dellivery/ndr/safety/PiiProtectionService.java

## Import Cycles
- None detected.

## Communities (123 total, 55 thin omitted)

### Community 0 - "AppProperties"
Cohesion: 0.07
Nodes (27): AiCostLedgerService, DecisionResult, GeminiConversationService, GeminiDecisionService, ChatController, OpsController, RedisScratchpadService, AppProperties (+19 more)

### Community 1 - "page.jsx"
Cohesion: 0.05
Nodes (62): inter, metadata, HomePage(), handleLogin(), handleSelectTab(), loadSimChat(), logout(), notify() (+54 more)

### Community 3 - "ChatController.java"
Cohesion: 0.07
Nodes (11): AuthController, LoginRequest, HealthController, DemoNdrRequest, WebhookController, AdminAuthService, LoginResponse, AdminProps (+3 more)

### Community 5 - "Jedis — Redis Search quick reference"
Cohesion: 0.05
Nodes (44): 10. Vector queries, 11. FT.HYBRID, 12. Debugging, 13. Index management, 14. Common errors & version gotchas, 15. Upstream examples index, 1. Minimum supported versions, 2. Client class choice (+36 more)

### Community 7 - "redis-py — Redis Search quick reference"
Cohesion: 0.05
Nodes (40): 10. FT.HYBRID, 11. Debugging, 12. Index management, 13. Common errors & version gotchas, 14. Upstream examples index, 1. Minimum supported versions, 2. Connection setup, 3. Schema imports (+32 more)

### Community 8 - "RedisVL — Redis Search quick reference"
Cohesion: 0.05
Nodes (39): 10. Vectorizers, 11. Hybrid retrieval, 12. Async, 13. LLM primitives (summary level), 14. Common errors & version gotchas, 15. Upstream examples index, 1. When to choose RedisVL over raw redis-py, 2. Minimum supported versions (+31 more)

### Community 12 - "Add Agent Playbooks"
Cohesion: 0.06
Nodes (25): Author and publish content, Maintain the content, Execute, inspect, correct, repeat, Handoff, Select one useful scenario, Verify the first application turn, Integrate Playbooks with the agent, Use Agent Memory as a proposal source (+17 more)

### Community 14 - "PricingProps"
Cohesion: 0.10
Nodes (7): DecisionRate, GenerativeRate, PricingProps, AiCostLedgerServiceTest, 300-Conversation Eval Harness (`python eval/run_eval.py`), Backend JUnit 5 Suite (`cd backend && .\mvnw.cmd test`), Test Log — Dellivery NDR Rescue

### Community 15 - "DeliveryPolicyValidator"
Cohesion: 0.11
Nodes (4): CoreConfig, WebMvcConfigurer, DeliveryPolicyValidator, ValidationResult

### Community 19 - "Changelog"
Cohesion: 0.10
Nodes (20): [0.1.3](https://github.com/supabase/agent-skills/compare/v0.1.2...v0.1.3) (2026-06-02), [0.1.4](https://github.com/supabase/agent-skills/compare/v0.1.3...v0.1.4) (2026-06-05), [0.1.5](https://github.com/supabase/agent-skills/compare/v0.1.4...v0.1.5) (2026-07-10), [0.1.6](https://github.com/supabase/agent-skills/compare/v0.1.5...supabase-v0.1.6) (2026-07-30), [0.1.7](https://github.com/supabase/agent-skills/compare/v0.1.6...supabase-v0.1.7) (2026-08-12), [0.1.8](https://github.com/supabase/agent-skills/compare/v0.1.7...supabase-v0.1.8) (2026-09-24), [0.1.9](https://github.com/supabase/agent-skills/compare/v0.1.8...supabase-v0.1.9) (2026-09-28), Bug Fixes (+12 more)

### Community 21 - ".enforceRateAndCooldown"
Cohesion: 0.12
Nodes (3): TmsRateLimitException, PincodeServiceability, TmsShipment

### Community 23 - "Redis Connections"
Cohesion: 0.11
Nodes (13): Avoid Slow Commands in Production, Use Client-Side Caching for Frequently Read Data, Use Pipelining for Bulk Operations, Use Connection Pooling or Multiplexing, Configure Connection Timeouts, 1. Pool or multiplex — never one connection per request, 2. Pipeline bulk work, 3. Avoid commands that scan everything (+5 more)

### Community 25 - "InboundTurnOrchestratorTest"
Cohesion: 0.36
Nodes (3): AddressForm, TurnRequest, InboundTurnOrchestratorTest

### Community 26 - "Choose HNSW vs FLAT Based on Requirements"
Cohesion: 0.11
Nodes (15): Choose HNSW vs FLAT Based on Requirements, Client mirrors, Tuning HNSW recall vs latency, Upstream sources, When to use FLAT, When to use HNSW, Choose the Correct Field Type, Client mirrors (+7 more)

### Community 27 - "Supabase"
Cohesion: 0.11
Nodes (15): Fix suggestion, Source, What happened, Skill Feedback, Steps, Core Principles, Debugging, Making and Committing Schema Changes (+7 more)

### Community 28 - "TmsClient.java"
Cohesion: 0.20
Nodes (7): TmsModels, AddressUpdateRequest, OptOutRequest, PaymentModeRequest, RtoRequest, TmsActionResult, TmsWebhookRegisterRequest

### Community 29 - "Changelog"
Cohesion: 0.12
Nodes (16): [1.2.0](https://github.com/supabase/agent-skills/compare/v1.1.1...v1.2.0) (2026-06-02), [1.3.0](https://github.com/supabase/agent-skills/compare/v1.2.0...v1.3.0) (2026-06-05), [1.4.0](https://github.com/supabase/agent-skills/compare/v1.3.0...v1.4.0) (2026-07-10), [1.5.0](https://github.com/supabase/agent-skills/compare/supabase-postgres-best-practices-v1.4.0...supabase-postgres-best-practices-v1.5.0) (2026-07-30), [1.6.0](https://github.com/supabase/agent-skills/compare/supabase-postgres-best-practices-v1.5.0...supabase-postgres-best-practices-v1.6.0) (2026-07-30), Bug Fixes, Bug Fixes, Bug Fixes (+8 more)

### Community 30 - "3. Provision"
Cohesion: 0.12
Nodes (15): 1. Discover, 2. Get current facts from MCP, 3. Provision, 4. Repoint the agent, 5. Verify, 6. Report, Add Context Gateway, Gateway switches and database (+7 more)

### Community 31 - "Writing Guidelines for Postgres References"
Cohesion: 0.12
Nodes (15): 1. Concrete Transformation Patterns, 2. Error-First Structure, 3. Quantified Impact, 4. Self-Contained Examples, 5. Semantic Naming, Code Example Standards, Comments, Impact Level Guidelines (+7 more)

### Community 32 - "Redis Search Query Syntax Primitives"
Cohesion: 0.13
Nodes (15): Cross-references, Field Identifier, Filtering, Grouping, Operators, Query Attributes, Query Delimiters, Query Expression (+7 more)

### Community 33 - "Intent"
Cohesion: 0.13
Nodes (13): DecisionModels, Intent, ABUSIVE_OR_ANGRY, ADDRESS_UPDATE, CONFIRM_NO, CONFIRM_YES, NOT_ORDERED, OPT_OUT_REQUEST (+5 more)

### Community 35 - "Redis Security"
Cohesion: 0.15
Nodes (9): Use ACLs for Fine-Grained Access Control, Always Use Authentication in Production, Secure Network Access, 1. Always authenticate (and use TLS), 2. ACLs for least-privilege access, 3. Restrict network access, Redis Security, References (+1 more)

### Community 36 - "healthcheck"
Cohesion: 0.15
Nodes (12): interval, retries, start_period, test, timeout, container_name, healthcheck, image (+4 more)

### Community 37 - "Redis Search"
Cohesion: 0.17
Nodes (12): 1. Pick the right command, 2. Schema basics — `FT.CREATE`, 3. Common queries, 4. Vector basics, 5. Hybrid retrieval, 6. Aggregations and shaping, 7. RAG pattern, 8. Operations (+4 more)

### Community 38 - "run_eval.py"
Cohesion: 0.27
Nodes (4): build_dataset(), deterministic_predict(), EvalCase, main()

### Community 39 - "Add Lens"
Cohesion: 0.18
Nodes (10): 1. Discover, 2. Get current facts from MCP, 3. Install and configure, 4. Wire, 5. Close the gaps, 6. Live with existing telemetry, 7. Verify, 8. Report (+2 more)

### Community 40 - "Redis Observability"
Cohesion: 0.18
Nodes (8): Use Observability Commands for Debugging, Monitor Key Redis Metrics, 1. Monitor these metrics, 2. Built-in commands for debugging, 3. Redis Insight, Redis Observability, References, When to apply

### Community 41 - "Redis Semantic Cache"
Cohesion: 0.18
Nodes (8): Configure Semantic Cache Properly, Use LangCache for LLM Response Caching, 1. The cache-aside flow, 2. Tune the similarity threshold, 3. Separate caches per task type, Redis Semantic Cache, References, When to apply

### Community 42 - "Add Agent Memory"
Cohesion: 0.20
Nodes (9): 1. Discover, 2. Get current facts from MCP, 3. Configure, 4. Wire the two seams, 5. Verify, 6. Report, Add Agent Memory, Already on Redis Agent Memory (+1 more)

### Community 43 - "Redis Clustering"
Cohesion: 0.20
Nodes (7): Use Hash Tags for Multi-Key Operations, Use Read Replicas for Read-Heavy Workloads, 1. Hash tags for multi-key operations, 2. Read replicas for read-heavy workloads, Redis Clustering, References, When to apply

### Community 44 - "Redis Core"
Cohesion: 0.20
Nodes (7): Choose the Right Data Structure, Use Consistent Key Naming Conventions, 1. Choose the right data structure, 2. Use consistent key names, Redis Core, References, When to apply

### Community 45 - "Build FT.AGGREGATE Pipelines in the Correct Stage Order"
Cohesion: 0.20
Nodes (10): APPLY functions, Build FT.AGGREGATE Pipelines in the Correct Stage Order, Client mirrors, Common reducers — quick reference, Counting tokens, not fields, FILTER and LOAD discipline, Multi-step pipeline patterns, Reducer by intent (+2 more)

### Community 46 - "Section Definitions"
Cohesion: 0.20
Nodes (9): 1. Query Performance (query), 2. Connection Management (conn), 3. Security & RLS (security), 4. Schema Design (schema), 5. Concurrency & Locking (lock), 6. Data Access Patterns (data), 7. Monitoring & Diagnostics (monitor), 8. Advanced Features (advanced) (+1 more)

### Community 47 - "Add Intent Router"
Cohesion: 0.22
Nodes (8): 1. Discover, 2. Get current facts from MCP, 3. Configure, 4. Wire the decision point, 5. Verify, 6. Report, Add Intent Router, Run the CLI as an agent

### Community 48 - "ConversationStatus"
Cohesion: 0.22
Nodes (9): ConversationStatus, ACTION_PENDING, COLLECTING_DETAILS, CREATED, ESCALATED, OPTED_OUT, RESOLVED, WAITING_FOR_CONFIRMATION (+1 more)

### Community 49 - "DESIGN.md — Dellivery NDR Rescue"
Cohesion: 0.22
Nodes (8): 1. Visual Direction & Principles, 2. Color Tokens, 3. Semantic Status Badges, 4. Typography, 5. Layout & Spacing, 6. Browser Surface & Accessibility, 7. Policy Invariants Preserved in UI, DESIGN.md — Dellivery NDR Rescue

### Community 50 - "spec.md"
Cohesion: 0.22
Nodes (5): Dual AI Recommends, Java Validates and Executes, Consequences, Exact Token-Based AI Cost Ledger in USD, Dellivery NDR Rescue, Language

### Community 51 - "Dellivery NDR Rescue"
Cohesion: 0.22
Nodes (8): 1. Backend, 2. Frontend, 3. Evaluation Harness (Offline Deterministic, $0.00), Dellivery NDR Rescue, Golden Rule (ADR 0001), Layout, Quick Start, Safety & Policy Highlights

### Community 52 - "Add Redis Iris"
Cohesion: 0.25
Nodes (7): 1. Find the agent, 2. Detect the framework, 3. Find what it lacks, 4. Install, 5. Route, Add Redis Iris, Rules

### Community 54 - "PendingAction"
Cohesion: 0.25
Nodes (7): PendingAction, ADDRESS_UPDATE, NOT_ORDERED_CHECK, OPT_OUT_DISAMBIGUATION, PREPAID_SWITCH, REATTEMPT, RTO

### Community 55 - "Dellivery NDR Rescue — Reconciled Context Summary"
Cohesion: 0.25
Nodes (8): 1. Golden Rule & Architecture, 2. Database & Memory (No Flyway), 3. Dual AI Layer & Real Token Pricing (Zero Mock Prices), 5. State Machine (`ConversationStatus`), 6. TMS Endpoints (`https://d2fx6o52qv8n2b.cloudfront.net`), 7. Admin Auth (Hackathon Demo), 8. Submission Deliverables, Dellivery NDR Rescue — Reconciled Context Summary

### Community 56 - "Dellivery NDR Rescue — Project Context & Specification"
Cohesion: 0.25
Nodes (8): 1. Objective & Deadline, 2. Technology Stack & Tools, 3. Core Architecture & Golden Rule, 4. TMS Integration Reference, 5. Starter & Closing Chat Variants (Java Templates — 0 AI Tokens), 6. UI Requirements (Next.js), Dellivery NDR Rescue — Project Context & Specification, End-to-End Flow

### Community 57 - "Redis Docs MCP"
Cohesion: 0.29
Nodes (6): 1. Ids address sections, not pages, 2. `metadata.version` means "added in", not "current as of", 3. What the corpus covers, 4. `ask` costs more than it looks, Redis Docs MCP, When to apply

### Community 58 - "Redis setup in this project"
Cohesion: 0.29
Nodes (6): Connection, Conventions, Handy commands, Redis Iris product recommendations, Redis setup in this project, Tooling

### Community 59 - "Choose the Right FT Command for the Job"
Cohesion: 0.29
Nodes (7): Choose the Right FT Command for the Job, Client mirrors, Count-question routing, Cross-links, Decision tree, Question-phrase cheatsheet — route by the *shape* of the answer, not the verb, Upstream sources

### Community 60 - "Shape Search Results with RETURN, SORTBY, HIGHLIGHT, SUMMARIZE"
Cohesion: 0.29
Nodes (7): Client mirrors, FT.SEARCH `SORTBY` has NO nargs, Pagination patterns, RETURN counts tokens, not fields, Shape Search Results with RETURN, SORTBY, HIGHLIGHT, SUMMARIZE, Upstream sources, Why these matter

### Community 62 - "Issue tracker: GitHub"
Cohesion: 0.29
Nodes (6): Conventions, Issue tracker: GitHub, Pull requests as a triage surface, Wayfinding operations, When a skill says "fetch the relevant ticket", When a skill says "publish to the issue tracker"

### Community 63 - "context-summary.md"
Cohesion: 0.29
Nodes (4): Day 2 — Next.js Frontend, Evaluation Harness & Final Submission, Dellivery NDR Rescue — 2-Day Sprint Plan & Ticket Backlog, Track E: Frontend (`frontend/` — Next.js JS, Tailwind, shadcn/ui), Track F: Evaluation, Architecture Map & Deliverables

### Community 64 - "Dellivery NDR Rescue — Specification"
Cohesion: 0.29
Nodes (7): Dellivery NDR Rescue — Specification, Further Notes, Out of Scope, Problem Statement, Solution, Testing Decisions, User Stories

### Community 65 - "Agent skills"
Cohesion: 0.33
Nodes (5): Agent skills, Dellivery NDR Rescue, Domain docs, Issue tracker, Triage labels

### Community 66 - "Debug Queries with FT.EXPLAIN, FT.PROFILE, FT.INFO"
Cohesion: 0.33
Nodes (6): Client mirrors, Common errors and what they mean, Debug Queries with FT.EXPLAIN, FT.PROFILE, FT.INFO, Reading `FT.PROFILE` output, Upstream sources, What to look for in `FT.INFO`

### Community 67 - "Index Only Fields You Query"
Cohesion: 0.33
Nodes (6): Client mirrors, Index Only Fields You Query, Required vector attributes, Tips, Upstream sources, Vector fields

### Community 68 - "Master Redis Search Query Syntax"
Cohesion: 0.33
Nodes (6): Client mirrors, Dates indexed as TEXT, Master Redis Search Query Syntax, Multi-word TEXT — phrase vs AND-of-words, TAG escaping rules, Upstream sources

### Community 69 - "Implement RAG Retrieval Against Redis Correctly"
Cohesion: 0.33
Nodes (6): Cross-links, End-to-end pattern (Jedis), End-to-end pattern (redis-py), Implement RAG Retrieval Against Redis Correctly, Retrieval-quality checklist, Upstream sources

### Community 70 - "Control Tokenization with NOSTEM, LANGUAGE, STOPWORDS, PHONETIC"
Cohesion: 0.33
Nodes (6): Choosing TEXT vs TAG, Client mirrors, Control Tokenization with NOSTEM, LANGUAGE, STOPWORDS, PHONETIC, Diagnose tokenization with `FT.EXPLAIN`, Option reference, Upstream sources

### Community 71 - "Supabase Postgres Best Practices"
Cohesion: 0.33
Nodes (5): How to Use, References, Rule Categories by Priority, Supabase Postgres Best Practices, When to Apply

### Community 72 - "Antigravity Step-by-Step Prompts — Dellivery NDR Rescue"
Cohesion: 0.33
Nodes (5): Antigravity Step-by-Step Prompts — Dellivery NDR Rescue, Prompt 1 — Onboard Context, Pull Repo & Verify Skills, Prompt 2 — Grill Edge Cases & Generate GitHub Issues (Tickets), Prompt 3 — Build Backend, Memory, Safety Gates & Dual AI, Prompt 4 — Build Next.js UI, Evaluation Harness & Final Docs

### Community 73 - "Domain Docs"
Cohesion: 0.33
Nodes (5): Before exploring, read these, Domain Docs, File structure, Flag ADR conflicts, Use the glossary's vocabulary

### Community 74 - "Paginate Large Aggregations with FT.CURSOR"
Cohesion: 0.40
Nodes (5): Client mirrors, Cursor lifecycle, Paginate Large Aggregations with FT.CURSOR, Upstream sources, When to use cursors

### Community 75 - "Tune FT.CREATE Options for Memory and Indexing Cost"
Cohesion: 0.40
Nodes (5): Client mirrors, `SKIPINITIALSCAN` — when to use it, Trade-off table, Tune FT.CREATE Options for Memory and Indexing Cost, Upstream sources

### Community 76 - "Combine Lexical and Vector Search Correctly"
Cohesion: 0.40
Nodes (5): Client mirrors, Combine Lexical and Vector Search Correctly, Performance notes, Upstream sources, When to use which

### Community 77 - "Manage Indexes for Zero-Downtime Updates"
Cohesion: 0.40
Nodes (5): Client mirrors, `FT.ALTER` limitations — when you must rebuild, Manage Indexes for Zero-Downtime Updates, Upstream sources, Useful management commands

### Community 78 - "Implementation Decisions"
Cohesion: 0.40
Nodes (5): Architecture & Module Boundaries, Deployment, Configuration & Database (ADR 0002), Dual AI Layer & Real Token Pricing (ADR 0003), Implementation Decisions, Safety Routing Order & TMS Resilience

### Community 79 - "Use DIALECT 2 for Query Syntax"
Cohesion: 0.50
Nodes (3): Client mirrors, Upstream sources, Use DIALECT 2 for Query Syntax

### Community 80 - "Write Performant Queries"
Cohesion: 0.50
Nodes (4): Client mirrors, The performance levers — in priority order, Upstream sources, Write Performant Queries

### Community 81 - "Day 1 — Backend Foundation, Memory, Safety Gates & Dual AI"
Cohesion: 0.50
Nodes (4): Day 1 — Backend Foundation, Memory, Safety Gates & Dual AI, Track A: Backend & TMS Integration, Track B: Database, Redis & Admin Auth, Track D: Dual AI Layer & Real Token Pricing

### Community 82 - "Dellivery NDR Rescue — Discovery Summary"
Cohesion: 0.50
Nodes (3): Dellivery NDR Rescue — Discovery Summary, Key Constraints & Decisions, Problem

### Community 83 - "Run KNN, Range, and Pre-Filtered Vector Queries"
Cohesion: 0.67
Nodes (3): Client mirrors, Run KNN, Range, and Pre-Filtered Vector Queries, Upstream sources

## Knowledge Gaps
- **26 isolated node(s):** `com.dellivery:ndr-rescue`, `OPT_OUT_REQUEST`, `REFUSE_DELIVERY`, `ABUSIVE_OR_ANGRY`, `REQUEST_HUMAN` (+21 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 786 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **55 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `AppProperties` connect `AppProperties` to `ChatController.java`, `AiUsageLog`, `InboundTurnOrchestratorTest.java`, `PricingProps`, `DeliveryPolicyValidator`, `.health`, `TmsClientTest.java`, `.enforceRateAndCooldown`, `SlaProps`, `TmsClient.java`, `RedisProps`, `AdminAuthService.java`?**
  _High betweenness centrality (0.068) - this node is a cross-community bridge._
- **What connects `com.dellivery:ndr-rescue`, `OPT_OUT_REQUEST`, `REFUSE_DELIVERY` to the rest of the system?**
  _26 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `AppProperties` be split into smaller, more focused modules?**
  _Cohesion score 0.06630223946393934 - nodes in this community are weakly interconnected._
- **Why does `Shipment` connect `.ingestNdrCreated` to `AppProperties`, `.handleCustomerTurn`, `ChatController.java`, `InboundTurnOrchestratorTest.java`, `Message`, `RescueOutcome`?**
  _High betweenness centrality (0.032) - this node is a cross-community bridge._
- **Should `page.jsx` be split into smaller, more focused modules?**
  _Cohesion score 0.05263157894736842 - nodes in this community are weakly interconnected._
- **Why does `PiiProtectionService` connect `AppProperties` to `.handleCustomerTurn`, `.ingestNdrCreated`, `AdminAuthService.java`, `Dellivery NDR Rescue — Project Context & Specification`?**
  _High betweenness centrality (0.024) - this node is a cross-community bridge._
- **Should `.handleCustomerTurn` be split into smaller, more focused modules?**
  _Cohesion score 0.06284153005464481 - nodes in this community are weakly interconnected._