# AI Recruitment Platform

A single Spring Boot application for managing job descriptions, uploading and
screening candidate resumes with AI, ranking candidates, generating reports,
and emailing candidates. Built as an intern-level, understandable full-stack
Java project — no microservices, no message brokers, no frontend framework.

## Tech stack

- Java 21, Maven
- Spring Boot 3.4 (Web/MVC, Data JPA, Security, Validation, Cache, Mail, AOP)
- PostgreSQL
- Spring Security + JWT (`io.jsonwebtoken`)
- Spring AI + OpenAI (`gpt-4o-mini`) for resume screening
- Apache PDFBox for resume text extraction and PDF report generation
- Thymeleaf + plain HTML/CSS/JS for the UI (pages call the JSON REST API)
- JUnit 5 + Mockito for tests (H2 in-memory DB for test context)

## Architecture at a glance

Standard layered Spring MVC flow: `Controller -> Service -> Repository -> DB`.

```
controller/   REST endpoints (DTOs in, DTOs out) + Thymeleaf page routes
service/      business logic (incl. ScreeningBatchService for async batch tracking)
repository/   Spring Data JPA repositories
entity/       JPA entities
dto/          request/response records
security/     JWT filter, JwtService, UserDetailsService, entry points,
              CurrentUserService, ResourceOwnershipService (per-resource
              authorization backing @PreAuthorize)
config/       SecurityConfig, CacheConfig, AsyncConfig, RecruitmentProperties
ai/           AiScreeningService + AiScreeningResult (Spring AI)
concurrency/  BlockingQueue-based worker pool for bulk uploads
audit/        @Audited annotation + AuditLoggingAspect (AOP) + AuditService
email/        EmailService (Spring Mail)
exception/    custom exceptions + centralized @RestControllerAdvice
```

### Ownership & authorization

Every recruiter only sees their own data. `JobDescription` has an `owner`
(the `User` who created it); every other resource (a `Candidate`'s
application, a `CandidateReport`, a `ScreeningBatch`) is reachable only
through a JD, so ownership is checked transitively via that JD's owner.
`ResourceOwnershipService` is a small bean with four boolean methods
(`isJobDescriptionOwner`, `canAccessCandidate`, `isReportOwner`,
`isScreeningBatchOwner`), each backed by a single `existsBy...` repository
query — no generic permission framework, just enough to answer "does this
resource belong to the authenticated recruiter?" Controllers reference it
directly in `@PreAuthorize`, e.g.:

```java
@PreAuthorize("hasRole('RECRUITER') and @resourceOwnershipService.isJobDescriptionOwner(#id, authentication)")
```

A request for another recruiter's job description (or anything under it)
gets `403 Forbidden`, not a 404 — the resource exists, the caller just isn't
allowed to see it.

### Entity relationships

- `User` — a recruiter login. There is a single role (`RECRUITER`) - no
  separate admin role, since this app has no admin-only capability.
- `JobDescription` — a job posting; has a `status` (ACTIVE/INACTIVE) instead
  of being hard-deleted, and an `owner` (the `User` who created it).
- `Candidate` — a person, identified by a unique email. **Not** tied to a
  single job description.
- `CandidateJobApplication` — the join entity between `Candidate` and
  `JobDescription` (many-to-many via an explicit join entity, one row per
  application). This is what lets the same candidate apply to multiple JDs.
  Also carries the recruiter's own decision on this application:
  `recruiterDecision` (`PENDING_REVIEW` / `SELECTED` / `HOLD` / `REJECTED`),
  `decisionAt`, and optional `recruiterNotes` — deliberately separate from
  whatever the AI recommended, since the AI never makes this call.
- `ScreeningResult` — one AI screening outcome for a (candidate, JD) pair.
  Multiple rows accumulate over time (history); the latest one is used by
  ranking/categorization. Beyond the match percentage and skills, it stores
  `experienceGap`, `educationMatch`, an `AiRecommendation` enum
  (`STRONG_MATCH`/`GOOD_MATCH`/`WEAK_MATCH`/`NOT_A_MATCH`), and `evidence` —
  a `Map<String,String>` of per-skill/conclusion supporting text extracted
  from the resume, so a recruiter can see *why* a score was given, not just
  the number.
- `ScreeningBatch` — one bulk-upload job: `status`
  (`PENDING`/`PROCESSING`/`COMPLETED`/`PARTIALLY_COMPLETED`/`FAILED`),
  `totalResumes`/`processedResumes`/`successfulResumes`/`failedResumes`,
  timestamps, and an error message if the whole batch failed outright. This
  is what a recruiter polls to watch a bulk upload progress.
- `CandidateReport` — a generated PDF report tied to a `ScreeningResult`.
- `EmailLog` — a record of every email a recruiter sent (or attempted) to a
  candidate.
- `AuditLog` — one row per audited recruiter action (see AOP below):
  actor, action, resource type/id, a human-readable message, and a
  timestamp.

## Prerequisites

- Java 21
- Maven (or use the bundled `./mvnw`)
- PostgreSQL 13+ running locally (or reachable via `DB_URL`)
- An OpenAI API key (for AI screening)
- Optionally, a local fake SMTP catcher for testing email (MailHog or
  Mailtrap) so you don't accidentally email real candidates

## Environment variables

Copy `.env.example` to `.env` (or export these directly in your shell) and
fill in real values. Secrets are **never** hardcoded or committed.

| Variable | Required | Purpose |
|---|---|---|
| `DB_URL` | no (defaults to local Postgres) | JDBC URL |
| `DB_USERNAME` | yes | Postgres username |
| `DB_PASSWORD` | yes | Postgres password |
| `JWT_SECRET` | yes | Any non-trivial string; hashed (SHA-256) before use as the signing key |
| `JWT_EXPIRATION_MS` | no (default 86400000 = 24h) | Token lifetime |
| `OPENAI_API_KEY` | yes (for screening) | OpenAI API key |
| `MAIL_HOST` / `MAIL_PORT` | no (default localhost:1025) | SMTP server |
| `MAIL_USERNAME` / `MAIL_PASSWORD` | no | SMTP credentials |
| `RECRUITMENT_MATCH_THRESHOLD` | no (default 65) | Match % at/above which a candidate is `SELECTED` for their applied-for JD |
| `RECRUITMENT_OTHER_JOB_MIN_SCORE_DIFFERENCE` | no (default 10) | How much better another JD's score must be than the current one before a below-threshold candidate is flagged `OTHER_JOB_MATCH` instead of `REJECTED` |
| `RECRUITMENT_MAX_FILE_SIZE` | no (default 5MB) | Max accepted resume PDF size |
| `RECRUITMENT_WORKER_COUNT` | no (default 4) | Fixed worker-thread pool size for bulk resume processing |
| `RECRUITMENT_QUEUE_CAPACITY` | no (default 50) | Bounded queue capacity in front of the worker pool |

## Running

```bash
export $(grep -v '^#' .env | xargs)   # or set the vars another way
./mvnw spring-boot:run
```

The database schema is created/updated automatically by Hibernate
(`spring.jpa.hibernate.ddl-auto=update`) against an empty PostgreSQL
database — no manual SQL scripts and no demo data are inserted.

Once running:
- UI: `http://localhost:8080/`
- Health check: `GET /api/health`

## Testing

```bash
./mvnw test
```

Tests run against an in-memory H2 database and dummy config
(`src/test/resources/application.properties`), so no live Postgres, OpenAI
key, or SMTP server is required to run the test suite.

> **Note on this build**: this codebase was written and reviewed file-by-file
> in this environment, but a full `mvn clean verify` could not be executed
> here because this sandbox has no network access to Maven Central (all
> dependency downloads are blocked by the environment's egress policy). Please
> run `./mvnw clean verify` yourself as the first step and send back any
> compiler or test failures — the code has been checked for structural
> consistency (constructor signatures, DTO field order, no duplicate route
> mappings, etc.) but an actual compiler pass is the only real guarantee.

## Authentication

- `POST /api/auth/register` — `{ fullName, email, password }`. Every account
  is a recruiter (`RECRUITER`) - there is no admin role to choose. Returns a JWT.
- `POST /api/auth/login` — `{ email, password }`. Returns a JWT.

Send the token on every other request: `Authorization: Bearer <token>`.

Method-level security (`@PreAuthorize("hasRole('RECRUITER')")`) is enabled
on all business endpoints. The Thymeleaf page *routes* themselves are
public (they're stateless shells); the real protection is on the REST API
they call from the browser, using the JWT stored in `localStorage`.

## REST API

All business endpoints require a Bearer JWT unless noted.

### Job descriptions
- `POST /api/job-descriptions` — create
- `GET /api/job-descriptions?activeOnly=true|false` — list
- `GET /api/job-descriptions/{id}` — get one (cached)
- `PUT /api/job-descriptions/{id}` — update (evicts JD cache + all screening cache, since requirements changed)
- `DELETE /api/job-descriptions/{id}` — deactivates (sets status to INACTIVE; does not hard-delete)

### Candidates & resumes
- `POST /api/job-descriptions/{jobId}/candidates` (multipart: `name`, `email`, `phone`, `resume` file) — upload one resume, create/reuse the candidate by email, and link them to the JD
- `POST /api/job-descriptions/{jobId}/candidates/bulk` (multipart: `resumes` = multiple files, `candidatesJson` = JSON array of `{fileName, name, email, phone}`) — returns `202 Accepted` immediately with a `ScreeningBatchResponse` (`{screeningId, status: "PENDING", ...}`); processing happens in the background (see Concurrency below)
- `GET /api/job-descriptions/{jobId}/candidates` — candidates applied to this JD
- `GET /api/candidates/{id}` — candidate details
- `GET /api/candidates/{id}/resume` — download the original resume PDF
- `PUT /api/candidates/{id}/decision` — `{ jobDescriptionId, decision, notes? }`; records the recruiter's own `SELECTED`/`HOLD`/`REJECTED` decision on that candidate's application — this is never set automatically by AI screening or ranking

### Screening batches (bulk upload progress)
- `GET /api/screenings/{id}` — poll a batch's live progress (`status`, `totalResumes`, `processedResumes`, `successfulResumes`, `failedResumes`)
- `GET /api/screenings?page=0&size=10` — paginated list of the current recruiter's own batches

### Screening
- `POST /api/candidates/{candidateId}/screen?jobDescriptionId={jobId}&force=false` — get (or create) the AI screening result for this pair; `force=true` always re-screens

### Ranking / categorization
- `GET /api/job-descriptions/{jobId}/ranking` — all applicants ranked by match percentage, highest first (includes each candidate's AI recommendation)
- `POST /api/job-descriptions/{jobId}/top-n` — `{ topN }`; generates PDF reports for only the top N ranked candidates — this only produces reports, it never marks anyone as hired/selected
- `GET /api/job-descriptions/{jobId}/categorization` — buckets every applicant into `selected`, `rejected`, or `otherJobMatches` based on the configured thresholds — a suggestion for the recruiter to act on via the decision endpoint above, not a final outcome by itself

### Reports
- `GET /api/job-descriptions/{jobId}/reports` — list generated reports for a JD
- `GET /api/reports/{id}/download` — download a report PDF

### Email
- `POST /api/emails` — `{ candidateId, jobDescriptionId?, emailType, customMessage? }`; `emailType` is one of `SELECTED_CANDIDATE`, `NEXT_STAGE_INVITATION`, `ALTERNATIVE_ROLE_SUGGESTION`, `ASSESSMENT_INVITATION`, `REJECTION`. Recruiter-triggered only — never sent automatically.
- `GET /api/emails/candidates/{candidateId}` — email history for a candidate

## How AI screening works

`AiScreeningService` sends the job description (title, skills, responsibilities)
and the candidate's extracted resume text (truncated to ~8000 characters to
bound cost) to OpenAI via Spring AI, using a structured-output call
(`.call().entity(AiScreeningResult.class)`) so the response is parsed
directly into a typed record rather than manual string parsing. The prompt
explicitly instructs the model not to invent skills or experience that
aren't in the resume text, and not to consider protected characteristics, and
asks for supporting **evidence** (a short quote/paraphrase per skill or
conclusion) alongside the score, so a recruiter can see *why* a candidate got
82% instead of just the number. The result — match percentage, matching/
missing skills, experience assessment and gap, education match, strengths,
concerns, evidence, and an `AiRecommendation` (`STRONG_MATCH` /
`GOOD_MATCH` / `WEAK_MATCH` / `NOT_A_MATCH`) — is validated
(`matchPercentage` must be 0–100) before it's persisted as a
`ScreeningResult` row. **The AI only ever recommends — see "Human-in-the-loop
decisions" below for who actually decides.**

## Human-in-the-loop decisions

AI screening produces a `recommendation`, never a decision. The recruiter is
the one who calls `PUT /api/candidates/{id}/decision` to record
`SELECTED`/`HOLD`/`REJECTED` against a candidate's application
(`CandidateJobApplication.recruiterDecision`, defaulting to
`PENDING_REVIEW`), along with a timestamp and optional notes. Ranking,
categorization, and Top-N report generation all surface the AI's opinion —
none of them write to `recruiterDecision` themselves.

## Threshold, ranking, and other-job matching

- `recruitment.match-threshold` (default 65, env `RECRUITMENT_MATCH_THRESHOLD`)
  — candidates at or above this percentage on their applied-for JD are
  categorized `SELECTED`.
- Everyone below threshold is checked against every other **active** job
  description's most recent (or freshly computed) screening result; if the
  best alternative score beats the candidate's own-JD score by at least
  `recruitment.other-job-min-score-difference` (default 10, env
  `RECRUITMENT_OTHER_JOB_MIN_SCORE_DIFFERENCE`), the candidate is categorized
  `OTHER_JOB_MATCH` (with both scores and an explanation) instead of
  `REJECTED`. E.g. 60% on the applied-for JD vs. 74% elsewhere (a 14-point
  gap) → `OTHER_JOB_MATCH`; 60% vs. 62% (a 2-point gap) → stays `REJECTED` —
  small differences shouldn't bounce a candidate to a different posting.
  This never contacts the candidate automatically — a recruiter has to
  explicitly send the "other job match" email.
- Screening results are persisted and cached, so this process doesn't
  re-call the (paid) AI for a pair that's already been screened.

## Caching

Spring's simple in-memory cache abstraction is used for two caches, kept
deliberately small in scope (no Redis — this is a single-instance app with
no need for a distributed cache):
- `jobDescriptions` — evicted on update/deactivate of that JD.
- `screeningResults` — keyed by `candidateId-jobDescriptionId`; evicted when
  a candidate's resume is re-uploaded, or (in bulk) when a JD's requirements
  change. `getOrCreateScreeningResult` is `@Cacheable` (reuses cached/
  persisted results, avoiding AI calls); `rescreenCandidate` is `@CachePut`
  (always calls the AI and refreshes the cache) — this split exists because a
  single `@Cacheable` with a "force" flag can't both skip the cache read
  *and* correctly update the cache entry. Note the self-invocation caveat
  documented on `ScreeningService`: an internal `this.xyz()` call from one
  method of the bean to another bypasses the cache/transaction proxy
  entirely, since Spring's proxy-based AOP only intercepts calls that arrive
  through the bean's proxy from outside the class.

## Concurrency (bulk resume upload)

The core pipeline is unchanged from the original design and is the same
`BlockingQueue` + `CountDownLatch` mechanism throughout — it was improved,
not replaced:

```
Resume files -> BulkUploadService (producer) -> BlockingQueue.put()
             -> fixed worker threads take() one task each -> screen it
             -> CountDownLatch.countDown() (in a finally block, always)
             -> once the latch reaches zero -> batch marked COMPLETED/PARTIALLY_COMPLETED
```

- `BulkScreeningWorkerPool` hand-rolls a bounded `ArrayBlockingQueue<Runnable>`
  plus a **fixed-size** pool of daemon worker threads that call `queue.take()`
  in a loop — this makes the `put()`/`take()`/blocking backpressure behavior
  explicit rather than hiding it inside a generic `ExecutorService`. Pool
  size defaults to 4 workers (`recruitment.worker-count`) — enough to
  parallelize AI calls (which are I/O-bound, waiting on OpenAI) without
  opening dozens of concurrent connections to a paid external API; queue
  capacity defaults to 50 (`recruitment.queue-capacity`), so a burst of
  uploads backpressures the producer via a blocking `put()` instead of
  growing memory unboundedly.
- **What's new**: `BulkUploadService` used to block the HTTP request thread
  until the whole batch finished. Now it creates a `ScreeningBatch` row,
  submits it to a small, separate two-thread `batchCoordinatorExecutor`
  (`Executors.newFixedThreadPool(2, ...)`), and returns immediately with the
  batch's `PENDING` status — the coordinator thread is the one that submits
  each resume as a task to the worker pool, awaits the `CountDownLatch`, and
  finalizes the batch. This is what makes `POST .../candidates/bulk` return
  `202 Accepted` right away and lets the recruiter poll `GET
  /api/screenings/{id}` for live progress.
- **Task isolation**: each worker task is wrapped so a single resume's
  failure (corrupt PDF, text extraction error, AI call failure) is caught,
  recorded, and does **not** propagate — the latch still counts down in a
  `finally` block, so one bad resume can never hang or fail the rest of the
  batch.
- **Thread-safety**: batch progress counters (`processedResumes`,
  `successfulResumes`, `failedResumes`) are updated from multiple worker
  threads concurrently. `ScreeningBatchService.recordItemResult` is
  `synchronized` (plus `@Transactional` for the DB write) — a deliberately
  simple, obviously-correct design for a handful of counter increments,
  rather than reaching for `AtomicInteger`s or lock-free structures that
  would add complexity without a real throughput need here.
- **Shutdown**: both the worker pool and the batch coordinator executor
  expose a clean `shutdown()`, verified by `BulkUploadConcurrencyTest`.

## AOP (audit logging)

`AuditLoggingAspect` uses `@AfterReturning` advice on methods annotated
`@Audited(AuditAction.XYZ)` to record fixed-shape recruiter actions
(`JD_CREATED`/`JD_UPDATED`/`JD_DELETED`, `RESUME_UPLOADED`,
`SCREENING_STARTED`/`COMPLETED`, `EMAIL_SENT`, `REPORT_GENERATED`) as
`AuditLog` rows — actor, action, resource type/id, message, timestamp. One
action, recording a recruiter's candidate decision, is logged with a direct
`AuditService.record(...)` call instead of the annotation, because the
audit message needs data (which decision, whose notes) that isn't cleanly
expressible from method arguments alone — a deliberate mix of both styles
rather than forcing every audited action through one mechanism. Not every
method is audited — only actions a recruiter would plausibly want a history
of.

## Security testing checklist

`SecurityIntegrationTest` runs real HTTP requests through the full Spring
Security filter chain (`@SpringBootTest @AutoConfigureMockMvc`, H2 in place
of Postgres) and covers: an unauthenticated request is rejected (401), a
recruiter can create/read their own job description (200/201), and a
recruiter cannot update another recruiter's job description (403).
`ResourceOwnershipServiceTest` unit-tests the ownership logic itself in
isolation. There is a single role (`RECRUITER`), so role-restriction testing
isn't applicable here — the meaningful authorization boundary is per-owner,
not per-role.

## Tests

- **Business logic** (`RankingServiceTest`): selection threshold,
  other-job-match routing including the small-score-difference case
  (60% vs 62% stays rejected; 60% vs 74% becomes `OTHER_JOB_MATCH`), Top-N.
- **Cost control** (`ScreeningServiceTest`): a candidate/JD pair that
  already has a persisted `ScreeningResult` never triggers a second AI
  call; a pair with no existing result calls the AI exactly once.
- **Security** (`SecurityIntegrationTest`, `ResourceOwnershipServiceTest`):
  see above.
- **Concurrency** (`BulkUploadConcurrencyTest`): exercises the *real*
  `BlockingQueue`-backed worker pool and a real `ExecutorService` (nothing
  concurrency-related is mocked) against a 6-file batch where some resumes
  are deliberately invalid, and asserts: the call returns immediately with
  `PENDING` status; the batch eventually reaches `markCompleted` (signaled
  via a `CountDownLatch` released from a stubbed `markCompleted` call, not a
  `Thread.sleep`); all 6 tasks are processed exactly once; the
  processed/successful/failed counts are exactly correct despite two worker
  threads updating them concurrently; and the pool shuts down cleanly.
- **Existing unit tests** (`CandidateServiceTest`, `JobDescriptionServiceTest`)
  updated for the new constructor signatures and DTO shapes introduced by
  this upgrade.

## Using the Thymeleaf UI

1. Open `http://localhost:8080/` and register a recruiter account, or log in.
2. From the dashboard, create a job description.
3. Open a job description's detail page to: upload resumes (single or bulk),
   screen candidates, rank them, generate top-N reports, categorize
   candidates into selected/rejected/other-job-match, and send emails.

The pages are deliberately plain (no styling framework) — every page's
JavaScript calls the same JSON REST API described above, using the JWT
stored in `localStorage`.

## Testing via Postman

Import `postman_collection.json`. Run **Register** or **Login** first — it
saves the returned token into a collection variable (`token`) that every
other request uses automatically via `Authorization: Bearer {{token}}`. The
app is fully usable through Postman alone, without the Thymeleaf UI.

## Known limitations / not implemented

- **Assessment / Question entities**: not implemented. Building a proper
  assessment feature (creating assessments, assigning them to candidates,
  collecting and scoring answers) would have meaningfully expanded scope
  beyond what could be built and kept consistent alongside everything else
  above; it's left as a documented gap rather than a half-built, unstable
  feature.
- **Build verification**: see the note under "Testing" above — dependency
  downloads from Maven Central were not reachable from this environment, so
  `mvn clean verify` needs to be run in an environment with normal internet
  access as the first real check. This applies to this upgrade too: the code
  was reviewed file-by-file for structural consistency (constructor
  signatures matching their new callers/tests, DTO field order, no
  duplicate route mappings), but a real compiler pass is the only actual
  guarantee, and hasn't been run here.
- **`OtherJobMatchResponse` doesn't carry an AI recommendation**: unlike
  `RankedCandidateResponse` (selected/rejected), the other-job-match DTO
  doesn't include `aiRecommendation` — a minor, deliberate inconsistency
  left as-is rather than expanding that DTO for a field the "other job"
  case doesn't clearly need (the recommendation was for the *original* JD,
  not the alternative one).
