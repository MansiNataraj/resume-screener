# AI Recruitment Platform — Technical Presentation Reference

Source of truth extracted directly from the current codebase at
`com.example.recruitmentplatform` (Java 21, Spring Boot 3.4.0). Nothing
below is invented — every class, method, endpoint and annotation named
here exists in the code as described. Where something is not implemented,
that is stated explicitly rather than assumed.

---

## 1. COMPLETE PROJECT OVERVIEW

**What it does.** A recruiter-facing web app for posting jobs, collecting
candidate resumes (one at a time or in bulk), screening each candidate
against a job description using an AI model, ranking/categorizing
applicants, generating PDF reports, and emailing candidates about
outcomes. Everything is scoped to the recruiter who owns the job.

**Users/roles.** Implemented: a single role, `RECRUITER` (see
`Enums.Role`). Every registered user is a `RECRUITER`. There is no
`ADMIN` role, no candidate-facing login, and no multi-role permission
matrix — role checks in `@PreAuthorize` (`hasRole('RECRUITER')`) exist
structurally but currently gate against the only role that exists.

**Main user journeys:**
1. Register/login → create a job description.
2. Upload a candidate resume (single or bulk) against a job.
3. Screen a candidate (or "Screen All") to get an AI match evaluation.
4. View ranking / categorization (Selected / Rejected / Other Job Match).
5. Generate PDF reports for top-N candidates.
6. Email candidates (single or bulk) about their status.
7. Record the recruiter's own decision per candidate (separate from the AI's suggestion).

**Major backend features:** JWT authentication, role + resource-ownership
authorization, AOP-based audit logging, response caching, database
transactions, a custom concurrent bulk-upload pipeline, AI-based resume
screening via Spring AI, ranking/categorization business rules, PDF
report generation, and email sending with dedupe logic.

**Overall architecture.** Classic layered Spring Boot MVC: Controller →
Service → Repository → PostgreSQL, with cross-cutting concerns (security,
caching, auditing) applied via filters/AOP rather than embedded in
business logic. Thymeleaf serves a handful of static-shell HTML pages;
all real data access goes through the REST API under `/api/**`, called
from the browser via JavaScript using a JWT stored in `localStorage`.

**Tech stack:** Java 21, Spring Boot 3.4.0, Spring Security (method +
web), Spring Data JPA (Hibernate), Spring AI (`spring-ai-starter-model-openai`,
BOM `1.0.1`), Spring Mail, Spring Cache, Spring AOP, Thymeleaf +
`thymeleaf-extras-springsecurity6`, PostgreSQL (runtime), H2 (test scope
only), Apache PDFBox `3.0.3` for PDF generation, `jjwt` (`jjwt-api`/`impl`/`jackson`)
for JWT, Lombok (optional, compile-time), Maven build.

**External services/APIs.** OpenAI chat model (`gpt-4o-mini` by default,
configurable via `spring.ai.openai.chat.options.model`) via Spring AI's
`ChatClient` — the only external API call in the system. SMTP for email
(host/port/credentials fully configurable; documented for local dev to
point at MailHog/Mailtrap rather than a real provider).

**Database/storage.** PostgreSQL via Spring Data JPA (`spring.jpa.hibernate.ddl-auto=update`).
Resume files and generated PDF reports are stored on the local filesystem
(`uploads/resumes`, `uploads/reports` by default), not in the database —
only their paths are persisted (`Candidate.resumeFilePath`,
`CandidateReport.filePath`).

**Frontend (only where it touches backend flows).** Thymeleaf templates
(`login.html`, `register.html`, `dashboard.html`, `job-detail.html`, etc.)
are static shells with no server-side data binding — `PageController`
just returns the view name. Every page's own JavaScript reads the JWT
from `localStorage` and calls the protected REST API directly, redirecting
to `/login` if no token is present. This is why `SecurityConfig` permits
the page routes themselves but not the `/api/**` data behind them.

---

## 2. COMPLETE PACKAGE / FILE MAP

| Package | File | Responsibility | Important methods/concepts |
|---|---|---|---|
| root | `RecruitmentPlatformApplication` | Spring Boot entry point | `main()` |
| config | `SecurityConfig` | Wires the whole security chain | `securityFilterChain`, `authenticationProvider`, `passwordEncoder` |
| config | `AsyncConfig` | Declares the two thread pools for bulk upload | `bulkScreeningWorkerPool`, `batchCoordinatorExecutor` |
| config | `CacheConfig` | Enables Spring caching (`@EnableCaching`) | in-memory `ConcurrentMapCacheManager` via `spring.cache.type=simple` |
| config | `RecruitmentProperties` | Typed business-rule config | `matchThreshold`, `otherJobMinScoreDifference`, `workerCount`, `queueCapacity` |
| config | `LegacyOwnerBackfillRunner` | One-time startup data-migration runner | `CommandLineRunner.run` |
| controller | `AuthController` | Register/login | `register`, `login` |
| controller | `JobDescriptionController` | JD CRUD (create/list/get/deactivate) | `createJobDescription`, `deactivateJobDescription` |
| controller | `CandidateController` | Upload/list/get/download-resume/decision | `uploadCandidate`, `recordDecision` |
| controller | `BulkUploadController` | Bulk resume upload (async, 202) | `uploadBulk` |
| controller | `ScreeningController` | Trigger AI screening for one candidate | `screenCandidate` |
| controller | `ScreeningBatchController` | Poll/list bulk batch status | `getBatch`, `getMyBatches` |
| controller | `RankingController` | Ranking/screen-all/top-N/categorization | `rankCandidates`, `screenAllCandidates`, `generateTopNReports`, `categorizeCandidates` |
| controller | `ReportController` | List/download PDF reports | `getReportsForJobDescription`, `downloadReport` |
| controller | `EmailController` | Single/bulk email, email history | `sendEmail`, `sendBulkEmail`, `getEmailsForCandidate` |
| controller | `HealthController` | Liveness check | `health()` |
| controller | `PageController` | Serves Thymeleaf shells | `index`, `login`, `register`, `dashboard`, `jobDetail` |
| security | `JwtService` | Sign/parse/validate JWTs | `generateToken`, `extractUsername`, `isTokenValid` |
| security | `JwtAuthenticationFilter` | Per-request bearer-token auth | `doFilterInternal` |
| security | `CustomUserDetailsService` | Loads `User` for Spring Security | `loadUserByUsername` |
| security | `CurrentUserService` | Gets authenticated user's identity in services | `getCurrentUser`, `getCurrentUserEmailOrNull` |
| security | `ResourceOwnershipService` | SpEL-callable ownership checks | `isJobDescriptionOwner`, `canAccessCandidate`, `isReportOwner`, `isScreeningBatchOwner` |
| security | `RestAuthenticationEntryPoint` | JSON 401 body | `commence` |
| security | `RestAccessDeniedHandler` | JSON 403 body | `handle` |
| service | `AuthService` | Register/login business logic | `register`, `login` |
| service | `JobDescriptionService` | JD CRUD + caching + audit | `createJobDescription` (`@Cacheable`/`@CacheEvict`, `@Audited`) |
| service | `CandidateService` | Resume upload/storage/contact resolution/decision | `uploadCandidate`, `resolveContact`, `findOrCreateCandidate`, `recordDecision` |
| service | `ScreeningService` | Orchestrates screening + cache + DB-first cost control | `getOrCreateScreeningResult`, `rescreenCandidate`, `screenIfNeeded` |
| service | `AiScreeningService` | Builds the prompt, calls the AI model | `screenCandidate`, `buildPrompt` |
| service | `ScreeningBatchService` | Batch status lifecycle | `createBatch`, `markProcessing`, `recordItemResult` (synchronized), `markCompleted` |
| service | `BulkUploadService` | Producer side of the concurrency pipeline | `processBulkUpload`, `runBatch`, `processOneResume` |
| service | `RankingService` | Rank/categorize/top-N/other-job-match | `rankCandidates`, `categorizeCandidates`, `findBetterMatch` |
| service | `ReportService` | PDF report generation | `generateReport`, `writePdf` |
| service | `EmailService` | Send + log emails, dedupe, auto-move on alt-role | `sendEmail`, `sendBulkEmail` |
| service | `AuditService` | Persist one audit row | `record` |
| service | `ResumeTextExtractionService` | Extract text from a PDF | `extractText` |
| service | `ResumeContactExtractor` | Regex-based name/email/phone parsing | `extract` |
| concurrency | `BulkScreeningWorkerPool` | Hand-rolled producer/consumer pool | `submit` (queue.put), `runWorkerLoop` (queue.take), `shutdown` |
| aspect | `AuditLoggingAspect` | AOP advice for `@Audited` methods | `logAuditedAction` (`@AfterReturning`) |
| aspect | `AiScreeningLoggingAspect` | AOP advice logging AI-call timing/outcome | around/after advice on `AiScreeningService` |
| aspect | `Audited` | Custom marker annotation | `action()`, `resourceType()` |
| repository | (9 interfaces) | Spring Data JPA repositories | see Section 14 |
| entity | (9 entities + `Enums` + `StringMapConverter`) | JPA domain model | see Section 14 |
| dto | (~20 records/classes) | Request/response payload shapes | see Section 1 file map above |
| exception | `ApiExceptions`, `ApiError`, `GlobalExceptionHandler` | Domain exceptions + REST error mapping | see Section 16 |
| util | `InMemoryMultipartFile` | Buffers an upload's bytes for background threads | used by `BulkUploadService.bufferInMemory` |

Not listed: DTOs and entity getters/setters (trivial, not needed to understand a flow).

---

## 3. ALL API ENDPOINTS

### Auth (public, no token needed)
- **POST `/api/auth/register`** — `AuthController.register` → `AuthService.register`. Body: `RegisterRequest(fullName, email, password)`. Response: `AuthResponse(token, email, fullName, role)`, HTTP 201. Auth: none. Authz: none. Concepts: BCrypt hashing, JWT issuance, duplicate-email check.
- **POST `/api/auth/login`** — `AuthController.login` → `AuthService.login`. Body: `LoginRequest(email, password)`. Response: `AuthResponse`. Auth: none (this call performs authentication). Authz: none. Concepts: `AuthenticationManager`, `DaoAuthenticationProvider`, JWT issuance.

### Job Descriptions
- **POST `/api/job-descriptions`** — `JobDescriptionController.createJobDescription`. Body: `JobDescriptionRequest`. Auth: JWT required. Authz: `hasRole('RECRUITER')`. Calls `JobDescriptionService.createJobDescription` (`@Transactional`, `@Audited(JD_CREATED)`). Response: `JobDescriptionResponse`, HTTP 201.
- **GET `/api/job-descriptions?activeOnly={bool}`** — list all or active-only JDs. Auth: JWT required (any authenticated user — JDs are shared reference data). Authz: none beyond authentication.
- **GET `/api/job-descriptions/{id}`** — single JD, `@Cacheable("jobDescriptions")`. Auth: JWT required.
- **DELETE `/api/job-descriptions/{id}`** — deactivates (soft-delete) a JD. Authz: `hasRole('RECRUITER') and isJobDescriptionOwner`. Calls `deactivateJobDescription` (`@Transactional`, `@CacheEvict`, `@Audited(JD_DELETED)`). Response: 204. **Not implemented:** there is no update/PUT endpoint for job descriptions — JDs are created and deactivated only.

### Candidates
- **POST `/api/job-descriptions/{jobId}/candidates`** (multipart) — `CandidateController.uploadCandidate`. Request: `CandidateCreateRequest` (a plain class bound via `@ModelAttribute`, holding the resume `MultipartFile` plus optional name/email/phone overrides). Authz: owner of `jobId`. Calls `CandidateService.uploadCandidate` (`@Transactional`, `@CacheEvict("screeningResults")`, `@Audited(RESUME_UPLOADED)`). Response: `CandidateApplicationResponse`, HTTP 201.
- **GET `/api/job-descriptions/{jobId}/candidates`** — list candidates/applications for a JD. Authz: owner of `jobId`.
- **GET `/api/candidates/{id}`** — single candidate. Authz: `canAccessCandidate` (recruiter owns some JD this candidate applied to).
- **GET `/api/candidates/{id}/resume`** — downloads the stored PDF. Authz: `canAccessCandidate`. Response: `application/pdf` with `Content-Disposition: attachment`.
- **PUT `/api/candidates/{id}/decision`** — records SELECTED/HOLD/REJECTED/PENDING_REVIEW. Body: `CandidateDecisionRequest(jobDescriptionId, decision, notes)`. Authz: `isJobDescriptionOwner(#request.jobDescriptionId())`. Calls `CandidateService.recordDecision` (`@Transactional`, manual `AuditService.record` call — see Section 15/16).

### Bulk Upload
- **POST `/api/job-descriptions/{jobId}/candidates/bulk`** (multipart) — `BulkUploadController.uploadBulk`. Params: `resumes` (list of files), optional `candidatesJson` (per-file metadata overrides matched by original filename). Authz: owner of `jobId`. Calls `BulkUploadService.processBulkUpload`. Response: `ScreeningBatchResponse` with status `PENDING`, **HTTP 202 Accepted** (returns immediately, does not wait for processing).

### Screening
- **POST `/api/candidates/{candidateId}/screen?jobDescriptionId={id}&force={bool}`** — `ScreeningController.screenCandidate`. Authz: `isJobDescriptionOwner(#jobDescriptionId)`. `force=false` (default) → `getOrCreateScreeningResult` (`@Cacheable`); `force=true` → `rescreenCandidate` (`@CachePut`). Response: `ScreeningResponse`.

### Screening Batches (bulk-upload polling)
- **GET `/api/screenings/{id}`** — batch status/progress. Authz: `isScreeningBatchOwner`.
- **GET `/api/screenings?page=&size=`** — paged list of the current recruiter's own batches (`Pageable`, default size 10). Authz: `hasRole('RECRUITER')`.

### Ranking / Categorization
- **GET `/api/job-descriptions/{jobId}/ranking`** — read-only ranked list of already-screened applicants. Authz: `isJobDescriptionOwner`.
- **POST `/api/job-descriptions/{jobId}/screening/screen-all`** — screens every not-yet-screened applicant, then ranks. Authz: `isJobDescriptionOwner`. POST because it can trigger paid AI calls.
- **POST `/api/job-descriptions/{jobId}/top-n`** — Body: `TopNRequest(topN)`. Generates PDF reports for the top N ranked candidates. Authz: `isJobDescriptionOwner`.
- **GET `/api/job-descriptions/{jobId}/categorization`** — buckets applicants into SELECTED/REJECTED/OTHER_JOB_MATCH. Authz: `isJobDescriptionOwner`.

### Reports
- **GET `/api/job-descriptions/{jobId}/reports`** — list generated reports for a JD. Authz: `isJobDescriptionOwner`.
- **GET `/api/reports/{id}/download`** — downloads the PDF. Authz: `isReportOwner` (transitively via the JD it was generated for).

### Emails
- **POST `/api/emails`** — Body: `EmailRequest(candidateId, jobDescriptionId, emailType, customMessage)`. Authz: `canAccessCandidate(#request.candidateId())`. Calls `EmailService.sendEmail` (`@Transactional`, `@Audited(EMAIL_SENT)`). Response: `EmailLogResponse`, HTTP 201.
- **POST `/api/emails/bulk`** — Body: `BulkEmailRequest(candidateIds, jobDescriptionId, emailType, customMessage)`. Authz: `isJobDescriptionOwner(#request.jobDescriptionId())`. Calls `sendBulkEmail` (`@Transactional`).
- **GET `/api/emails/candidates/{candidateId}`** — email history for a candidate. Authz: `canAccessCandidate`.

### Misc
- **GET `/api/health`** — public liveness check, `{"status":"UP", ...}`.
- **GET `/`, `/login`, `/register`, `/dashboard`, `/jobs/{id}`** — `PageController`, public Thymeleaf shells (no data).

---

## 4. AUTHENTICATION + SECURITY FLOW

**Registration/Login (`POST /api/auth/register` / `/login`):**
`AuthController` → `AuthService.register`/`login`. Register: checks
`UserRepository.existsByEmail`, throws `DuplicateEmailException` if
present; otherwise builds a `User` with `Role.RECRUITER`, hashes the
password with `passwordEncoder.encode()` (a `BCryptPasswordEncoder` bean
declared in `SecurityConfig`), saves it, loads `UserDetails` via
`CustomUserDetailsService.loadUserByUsername`, and calls
`JwtService.generateToken`. Login: calls
`authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(email, password))`
— this internally routes to the `DaoAuthenticationProvider` bean, which
uses `CustomUserDetailsService` to load the user and the same
`BCryptPasswordEncoder` to verify the password (throwing
`BadCredentialsException` → mapped to 401 on mismatch), then also issues
a JWT the same way. Both paths return `AuthResponse(token, email,
fullName, role)`.

**JWT generation (`JwtService`):** the configured secret
(`security.jwt.secret`, required env var) is SHA-256 hashed into a
fixed-size HMAC key (`Keys.hmacShaKeyFor`) so any secret length works.
`generateToken` sets subject=email, issuedAt=now, expiration=now+`security.jwt.expiration-ms`
(default 24h), signs with that key.

**Subsequent authenticated request:** `JwtAuthenticationFilter` (a
`OncePerRequestFilter`, registered via
`.addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)`
in `SecurityConfig`) reads the `Authorization: Bearer <token>` header on
every request. If present and valid, it extracts the username
(`JwtService.extractUsername`), loads `UserDetails`
(`CustomUserDetailsService`), validates the token against that user
(`isTokenValid` — subject match + not expired), and — if all pass —
populates `SecurityContextHolder` with a `UsernamePasswordAuthenticationToken`.
Any exception during this (invalid/expired token) clears the security
context and lets the request continue unauthenticated; Spring Security
then rejects it downstream if the endpoint requires auth.

**Authentication vs. Authorization.** Authentication = "is this a valid
token for a real user?" (the filter above). Authorization = "is this
authenticated user *allowed* to do this specific thing?" — handled by
`@PreAuthorize` at the method level (`hasRole('RECRUITER')` = role-based;
`@resourceOwnershipService.isJobDescriptionOwner(...)` etc. = resource
ownership, evaluated via SpEL against `ResourceOwnershipService`, a
`@Service` bean callable directly from `@PreAuthorize` expressions).

**Resource ownership.** `ResourceOwnershipService` has four methods:
`isJobDescriptionOwner` (direct owner check via
`existsByIdAndOwner_Email`), `canAccessCandidate` (a candidate has no
direct owner — true if the candidate has at least one application
against a JD the recruiter owns), `isReportOwner` (transitive through the
report's JD), `isScreeningBatchOwner` (transitive through the batch's
JD).

**Stateless sessions.** `SecurityConfig` sets
`.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))`
and disables CSRF (`csrf.disable()`) since there is no session cookie to
forge a request against — every request is authenticated independently
via its bearer token.

**401 vs 403.** `RestAuthenticationEntryPoint` (wired via
`.exceptionHandling().authenticationEntryPoint(...)`) returns a 401 JSON
body when no/invalid authentication is present at all.
`RestAccessDeniedHandler` (wired via `.accessDeniedHandler(...)`) returns
a 403 JSON body when an authenticated user is denied by a `@PreAuthorize`
check. **Bug found and fixed during this project's cleanup:** `@PreAuthorize`
denials throw `org.springframework.security.access.AccessDeniedException`
from inside the controller method invocation, which was being caught by
`GlobalExceptionHandler`'s generic `@ExceptionHandler(Exception.class)`
catch-all and turned into a misleading 500 before `RestAccessDeniedHandler`
ever ran. The fix: an explicit `@ExceptionHandler(AccessDeniedException.class)`
in `GlobalExceptionHandler` that rethrows the exception so it propagates
to Spring Security's own filter-chain-level handling.

---

## 5. JOB DESCRIPTION FLOW

`POST /api/job-descriptions` → `JobDescriptionController.createJobDescription`
(validates `@Valid JobDescriptionRequest` via Bean Validation) →
`JobDescriptionService.createJobDescription`:
1. Builds a `JobDescription` entity from the request DTO.
2. `CurrentUserService.getCurrentUser()` reads the authenticated principal
   from `SecurityContextHolder` and looks up the `User` — this becomes the JD's `owner`.
3. `jobDescriptionRepository.save(jobDescription)`.
4. `@Transactional` wraps the whole method — one logical write, explicit
   rather than relying on `save()`'s own implicit transaction, "so the
   boundary is visible at the service method that owns the business
   operation" (code comment).
5. `@Audited(action = JD_CREATED, resourceType = "JOB_DESCRIPTION")` — after
   the method returns, `AuditLoggingAspect` fires and records who created
   it and the JD's id/title (read reflectively off the returned DTO).
6. No caching on create (only reads are cached).

Delete (`deactivateJobDescription`) is a soft delete — sets `status =
INACTIVE`, does not remove the row (candidate applications/screening
results reference it) — annotated `@Transactional`, `@CacheEvict("jobDescriptions", key="#id")`,
`@Audited(JD_DELETED)`.

**Files to open for this flow:** `JobDescriptionController.java`
(`createJobDescription`), `JobDescriptionService.java` (full class — it's
short and shows `@Transactional`+`@Cacheable`+`@CacheEvict`+`@Audited`
together), `CurrentUserService.java` (ownership stamping),
`ResourceOwnershipService.isJobDescriptionOwner` (how ownership is later
enforced), `Audited.java` + `AuditLoggingAspect.java` (what the annotation
does).

---

## 6. AOP + AUDITING — COMPLETE IMPLEMENTATION

**Custom annotation:** `com.example.recruitmentplatform.aspect.Audited`
— an `@interface` with `action()` (an `AuditAction` enum value) and
`resourceType()` (a `String`, e.g. `"JOB_DESCRIPTION"`, `"CANDIDATE"`).

**Aspect:** `AuditLoggingAspect` (`@Aspect @Component`).

**Pointcut / advice type:** `@AfterReturning(pointcut = "@annotation(audited)", returning = "result")`
on `logAuditedAction(JoinPoint joinPoint, Audited audited, Object result)`
— fires after any method annotated `@Audited` returns successfully (never
on exception, since it's `@AfterReturning` not `@Around`/`@After`).

**JoinPoint usage:** `joinPoint.getSignature()` (cast to
`MethodSignature`) gets the method name for the audit message;
`joinPoint.getArgs()` is scanned for the first `Long` argument as a
resource-id fallback (`firstLongArgument`).

**Actor determination:** `CurrentUserService.getCurrentUserEmailOrNull()`
— reads the authenticated principal from `SecurityContextHolder`; falls
back to `"system"` in `AuditService.record` if null.

**Resource id determination:** reflection over the method's *return
value* first — tries `getId`, `id`, `getCandidateId`, `candidateId` as
zero-arg accessor names (`ID_ACCESSORS`); if none of those exist on the
returned object, falls back to the first `Long` among the method's
*arguments*.

**Label determination:** same reflective approach against
`LABEL_ACCESSORS` = `{getTitle, title, getCandidateName, candidateName,
getEmail, email}` — used to make the audit message human-readable (e.g.
"createJobDescription - Senior Backend Engineer").

**Where saved:** `AuditService.record(actor, action, resourceType,
resourceId, message)` → builds an `AuditLog` entity → `auditLogRepository.save(...)`,
inside its own `@Transactional`.

**Failure handling:** the entire body of `logAuditedAction` is wrapped in
try/catch; any exception (reflection failure, DB failure) is caught and
only logged as a warning (`log.warn(...)`) — it never propagates, so
audit logging can never break the business operation it's observing.
This is explicitly called out in the class Javadoc.

**What problem AOP solves here:** without it, every one of the ~5
audited methods (`createJobDescription`, `deactivateJobDescription`,
`uploadCandidate`, `sendEmail`, `generateReport`) would need its own
manual "who did this, what did it affect" logging call mixed into
business logic — AOP pulls that repeated, incidental concern out into one
place.

**Note — `recordDecision` is deliberately NOT `@Audited`.** `CandidateService.recordDecision`
calls `AuditService.record(...)` manually instead, because the audit
*action* itself needs to vary (implicitly SELECTED/HOLD/REJECTED,
depending on the decision) — something the fixed-action annotation can't
express. This is a good "why not just use AOP everywhere" talking point.

**Best code to show:** `Audited.java` (the annotation, 10 lines),
`AuditLoggingAspect.java` (the whole class — compact and self-contained),
and `JobDescriptionService.createJobDescription` as the simplest example
of the annotation in use.

---

## 7. CACHING

Two named caches, both backed by Spring's `ConcurrentMapCacheManager`
(`spring.cache.type=simple` — in-memory, no Redis), enabled via
`CacheConfig` (`@EnableCaching`).

**`jobDescriptions` cache** — `JobDescriptionService`:
- `@Cacheable(value = "jobDescriptions", key = "#id")` on `getJobDescriptionById`.
- What's cached: the `JobDescriptionResponse` DTO for one JD id.
- Key: the JD's `id`.
- Read: every call to `getJobDescriptionById` (used on every job-detail
  page load, and internally wherever a JD needs to be looked up by id
  through this method).
- Updated: not explicitly updated (`@CachePut` is not used here) —
  entries are only ever evicted, not refreshed in place.
- Evicted: `@CacheEvict(value = "jobDescriptions", key = "#id")` on
  `deactivateJobDescription` — a write invalidates that one JD's entry.
- Cache miss: falls through to `findByIdOrThrow` → repository query →
  throws `JobDescriptionNotFoundException` if absent, otherwise caches
  and returns the DTO.

**`screeningResults` cache** — `ScreeningService` + `CandidateService`:
- `@Cacheable(value = "screeningResults", key = "#candidateId + '-' + #jobDescriptionId")`
  on `getOrCreateScreeningResult`.
- `@CachePut(value = "screeningResults", key = "#candidateId + '-' + #jobDescriptionId")`
  on `rescreenCandidate` — always runs the method body (a fresh AI call)
  and overwrites the cache entry with the new result, used for an
  explicit "force re-screen."
- `@CacheEvict(value = "screeningResults", key = "#result.candidateId() + '-' + #result.jobDescriptionId()")`
  on `CandidateService.uploadCandidate` — if a candidate's resume is
  re-uploaded, any stale cached screening result for that
  candidate/JD pair is invalidated (a SpEL expression evaluated against
  the *return value* of `uploadCandidate`, note the `#result.` prefix).
- Key: composite string `candidateId + "-" + jobDescriptionId`.
- Why cached: each cache miss on `getOrCreateScreeningResult` can trigger
  a paid OpenAI API call — caching avoids repeat calls for the same pair
  on every view.
- **Database is also checked, not just the cache — this is the important
  design point.** `getOrCreateScreeningResult`, before ever calling the
  AI, first calls `screeningResultRepository.findLatestScreeningResult(...)`.
  Only if *no persisted row* exists does it call the AI
  (`runScreeningAndPersist`). This means a cold cache (e.g. after an app
  restart, since the cache is in-memory only) can never cause a duplicate
  paid AI call for a pair that was already screened — the DB is the real
  source of truth for "has this been screened," and the cache is purely a
  latency/throughput optimization on top of it. The code's own comment
  calls this out explicitly as "the app's main cost-control point."
- `getExistingResult` and `screenIfNeeded` bypass the `@Cacheable` proxy
  entirely (self-invocation from within the bean doesn't trigger Spring's
  proxy-based AOP) but replicate the same "check DB first" behavior
  manually.

**Not implemented:** no Redis or other external cache store; no
cache-size limits/eviction policy beyond explicit `@CacheEvict` calls; no
TTL/expiration on cache entries (the simple `ConcurrentMapCacheManager`
has none).

---

## 8. CANDIDATE / RESUME UPLOAD FLOW (single upload)

`POST /api/job-descriptions/{jobId}/candidates` (multipart) →
`CandidateController.uploadCandidate` (`@ModelAttribute CandidateCreateRequest`,
`@Valid`) → `CandidateService.uploadCandidate` (`@Transactional`,
`@CacheEvict`, `@Audited(RESUME_UPLOADED)`):

1. **Job lookup:** `jobDescriptionRepository.findById(jobId)` or throws `JobDescriptionNotFoundException`.
2. **File validation** (`validateResumeFile`): not null/empty; size ≤ 5MB
   (`MAX_FILE_SIZE_BYTES`, hardcoded — note this used to be a
   configurable `RecruitmentProperties.maxFileSize` property, which was
   removed as dead/unused config during cleanup; the actual enforced
   limit is this hardcoded constant plus Spring's own
   `spring.servlet.multipart.max-file-size=5MB`); and a real PDF, checked
   by reading the file's magic bytes (`%PDF-`) rather than trusting the
   filename extension or client-supplied content type
   (`looksLikePdf`) — throws `InvalidFileException` on any failure.
3. **File storage** (`storeResumeFile`): generates a random
   `UUID`-based filename (never derived from the client's original
   filename, to avoid path-traversal via a crafted filename), copies the
   bytes to `uploads/resumes/`.
4. **Text extraction** (`ResumeTextExtractionService.extractText`) — pulls
   plain text out of the stored PDF.
5. **Contact resolution** (`resolveContact`): any explicitly-supplied
   name/email/phone wins; otherwise `ResumeContactExtractor.extract` reads
   them out of the resume text via regex. Email is required one way or
   another — if neither supplied nor found, throws `InvalidRequestException`.
   If no name is found either, falls back to the local part of the email.
6. **Candidate find-or-create** (`findOrCreateCandidate`): looks up by
   email (`candidateRepository.findByEmail`) — an existing candidate's
   profile/resume is updated in place (`saveResumeForCandidate`); a new
   email creates a new `Candidate` row. This is how one candidate can
   apply to multiple JDs over time.
7. **Application creation** (`ensureApplication`): checks
   `applicationRepository.existsByCandidateIdAndJobDescriptionId`; if not
   already applied, creates a `CandidateJobApplication` join row.
8. **Deliberately NOT screened here** — upload only stores the resume and
   creates the application; the candidate sits "not yet screened" until
   an explicit screen action. (See Section 9/21 for why.)
9. Returns `CandidateApplicationResponse` (candidate + JD + application
   fields, plus the latest screening result and recruiter decision if
   any).

**Error handling:** `InvalidFileException` (bad/oversized/non-PDF file),
`InvalidRequestException` (no email detectable),
`JobDescriptionNotFoundException` — all mapped to 400/404 by
`GlobalExceptionHandler`.

**Best files/methods to show:** `CandidateService.uploadCandidate` (the
whole orchestration + the `@Transactional`/`@CacheEvict`/`@Audited` stack
on one method), `validateResumeFile`/`looksLikePdf` (a nice concrete
security detail — magic-byte checking), `resolveContact` +
`ResumeContactExtractor` (a genuinely interesting "extract structured
data from unstructured text" feature).

---

## 9. AI SCREENING — COMPLETE FLOW

`POST /api/candidates/{candidateId}/screen?jobDescriptionId=&force=`
→ `ScreeningController.screenCandidate` → either
`ScreeningService.getOrCreateScreeningResult` (default) or
`rescreenCandidate` (if `force=true`).

**`getOrCreateScreeningResult`** (`@Cacheable("screeningResults")`):
1. Checks the DB first: `screeningResultRepository.findLatestScreeningResult(candidateId, jobDescriptionId)`.
2. If a result already exists, converts it to a `ScreeningResponse` and returns — **no AI call**.
3. Otherwise calls `runScreeningAndPersist`.

**Why AI isn't automatically called during upload:** confirmed in code —
`BulkUploadService.processOneResume` has an explicit comment: "Deliberately
NOT screened here — upload only stores the resume and creates the
application... nothing about uploading resumes ever triggers a paid AI
call on its own." Same for single upload. Screening only happens via an
explicit action: the per-candidate Screen button (this endpoint), or
"Screen All" (`RankingService.screenAllAndRank`).

**`runScreeningAndPersist`** (private, deliberately NOT `@Transactional` —
see below):
1. Loads the `Candidate` and `JobDescription` entities.
2. Throws `ResumeTextExtractionException` if the candidate has no
   extracted resume text.
3. Calls `AiScreeningService.screenCandidate(jobDescription, resumeText)`.
4. Maps the returned `AiScreeningResult` record onto a new `ScreeningResult`
   entity (match %, summary, matching/missing skills, relevant experience,
   experience gap, education match, strengths, concerns, evidence map,
   recommendation enum).
5. Saves it via `screeningResultRepository.save(...)`.
6. Converts to `ScreeningResponse` and returns.

**`AiScreeningService.screenCandidate`:**
- `PromptTemplate` (Spring AI) with a large multi-line prompt (`SCREENING_PROMPT`)
  containing placeholders: `{jobTitle}`, `{jobDepartment}`, `{jobDescription}`,
  `{requiredSkills}`, `{preferredSkills}`, `{responsibilities}`,
  `{minimumExperience}`, `{resumeText}`.
- **Dynamic prompt values:** built in `buildPrompt` from the actual
  `JobDescription` entity fields plus the candidate's resume text, each
  defaulted to `"Not specified"` if blank/null (`valueOrDefault`).
- **Resume character limit:** `MAX_RESUME_CHARS = 8000` — resumes longer
  than this are truncated (`resumeText.substring(0, MAX_RESUME_CHARS)`)
  before being sent, to bound prompt size/cost. **Limitation, explicitly
  acknowledged as a design tradeoff:** information beyond the first 8000
  characters is simply dropped from the AI's view — the prompt itself
  instructs the model to only use information actually present in the
  (possibly truncated) resume text, so a truncated resume can only ever
  under-report a candidate's qualifications, never fabricate them.
- **Structured AI output:** `chatClient.prompt(prompt).call().entity(AiScreeningResult.class)`
  — Spring AI maps the model's JSON response directly onto the
  `AiScreeningResult` record (`matchPercentage`, `summary`, `matchingSkills`,
  `missingSkills`, `relevantExperience`, `experienceGap`, `educationMatch`,
  `strengths`, `concerns`, `evidence` (a `Map<String,String>`),
  `recommendation`).
- **AI exception handling:** the whole call is wrapped in try/catch — any
  exception is logged and rethrown as `AiScreeningException` (mapped to
  HTTP 502 Bad Gateway by `GlobalExceptionHandler`); a null result is
  also treated as a failure.
- **Match percentage validation** (`validateMatchPercentage`): rejects
  (throws `AiScreeningException`) if the AI didn't return a value in
  0–100 — guards against a malformed/unexpected model response before it
  ever reaches the database.
- The prompt itself explicitly instructs the model to ignore protected
  characteristics (name, gender, age, ethnicity, etc.) and to ground every
  conclusion in an actual resume quote/paraphrase (the `evidence` field),
  and states plainly that this is a screening aid, not a final hiring
  decision — the recruiter's own `recordDecision` is the real outcome.

**`rescreenCandidate`** (`@CachePut`): identical flow to
`getOrCreateScreeningResult` but skips the "check DB first" shortcut —
always calls the AI, saves a new `ScreeningResult` row, and overwrites the
cache. Backs the `force=true` query param.

**Why `runScreeningAndPersist` is NOT `@Transactional`:** explicit code
comment — it is only ever called via self-invocation from the other
public methods on the same bean, and Spring's proxy-based AOP (which both
`@Transactional` and `@Cacheable` rely on) only intercepts calls that
arrive through the bean's Spring proxy from *outside* the class; an
internal `this.`-style call bypasses the proxy entirely, so a
`@Transactional` there would silently do nothing. It's also just a single
`INSERT`, already atomic on its own.

**Files/methods to open:** `AiScreeningService.java` (the whole class —
short, self-contained, shows `PromptTemplate` + `ChatClient` +
`.entity()` structured output end to end), `ScreeningService.java`
(the class Javadoc explaining the DB-first cost-control design, plus
`getOrCreateScreeningResult`/`rescreenCandidate`/`runScreeningAndPersist`),
`dto/AiScreeningResult.java` (the record shape).

---

## 10. BULK UPLOAD + CONCURRENCY (most important section)

**Full call chain:**
`BulkUploadController.uploadBulk` (multipart, `resumes` + optional
`candidatesJson`) → `BulkUploadService.processBulkUpload` →
`ScreeningBatchService.createBatch` (status `PENDING`) →
`batchCoordinatorExecutor.submit(() -> runBatch(...))` → controller
returns immediately with `ScreeningBatchResponse` + **HTTP 202 Accepted**.

**On the coordinator thread — `runBatch`:**
1. `screeningBatchService.markProcessing(batchId)`.
2. Audit: `SCREENING_STARTED`.
3. `CountDownLatch latch = new CountDownLatch(resumes.size())`.
4. For each resume file: `workerPool.submit(() -> processOneResume(...))`
   — this is `BulkScreeningWorkerPool.submit`, i.e. `queue.put(task)`.
5. `awaitCompletion(latch)` — blocks the coordinator thread (not the HTTP
   thread) on `latch.await(10, TimeUnit.MINUTES)`.
6. `screeningBatchService.markCompleted(batchId)` — decides
   COMPLETED/PARTIALLY_COMPLETED/FAILED from the batch's success/failure counts.
7. Audit: `SCREENING_COMPLETED`.
8. Any exception in this whole method → `markFailed(batchId, e.getMessage())`.

**`BulkScreeningWorkerPool` (in plain terms):** a small class hand-built
directly on `java.util.concurrent.BlockingQueue` (specifically
`ArrayBlockingQueue<Runnable>`), **not** `ExecutorService`. On
construction, it spins up a fixed number of daemon worker `Thread`s
(count from `recruitment.worker-count`, default 4), each looping forever
on `queue.take()`. `submit(task)` calls `queue.put(task)`.

- **`queue.put()`** blocks the *producer* (the coordinator thread) if the
  bounded queue (capacity from `recruitment.queue-capacity`, default 50)
  is already full — this is the **backpressure**: a batch bigger than the
  queue capacity doesn't overwhelm memory or spawn unlimited threads, the
  submitting thread simply waits until a worker frees a slot.
- **`queue.take()`** blocks each *worker* thread when there's no work,
  waking immediately when a task is queued — the **producer/consumer**
  pattern.
- **`task.run()`** — the worker just runs the submitted `Runnable`
  (`processOneResume`) directly; a `try/catch` around it ensures one
  failing task can never kill the worker thread, which just loops back to
  `queue.take()` for the next task.
- **Why `BlockingQueue` instead of a plain `ExecutorService`:** the code
  comment is explicit — this is "deliberately built directly on
  BlockingQueue rather than handed off to an ExecutorService, so the
  producer/consumer mechanics are visible." It's a teaching/demonstration
  choice as much as an engineering one. (Note: an `ExecutorService` *is*
  also used elsewhere in this same pipeline — see below — so the project
  demonstrates both approaches side by side, for different purposes.)
- **`shutdown()`:** flips a `volatile boolean running` flag and interrupts
  every worker thread; wired as the bean's `destroyMethod` in `AsyncConfig`.

**`ExecutorService` usage — `batchCoordinatorExecutor`:** declared in
`AsyncConfig` as `Executors.newFixedThreadPool(2, ...)` with a custom
`ThreadFactory` naming threads `batch-coordinator-N` and marking them
daemon. Deliberately small and separate from the worker pool: its only
job is to run the coordination logic (submit all tasks, block on the
latch, finalize batch status) off the HTTP thread — it never does the
actual per-resume work itself, so it doesn't need to be large.

**`processOneResume`** (runs on a worker thread): validate file → store
file → extract text → resolve contact → find-or-create candidate → save
resume → `ensureApplication`. Deliberately does **not** call AI screening
(see Section 9). Wrapped in try/catch/finally:
- `catch`: logs and swallows any exception — one bad resume can't crash the worker or the batch.
- `finally` (always runs, success or failure): `screeningBatchService.recordItemResult(batchId, success)`
  — a `synchronized` read-modify-write of the batch's counters (see
  Section 15) — then `latch.countDown()`. Progress update happens
  *before* `countDown()` so that by the time `await()` returns on the
  coordinator, every worker's update has already happened (`CountDownLatch`'s
  own happens-before guarantee covers `countDown()`→`await()`; program
  order covers progress-update→`countDown()` within the same thread).

**`InMemoryMultipartFile` / buffering:** before any of this, on the
*request* thread, `processBulkUpload` reads every uploaded file's bytes
into a `InMemoryMultipartFile` (`bufferInMemory`). This matters because
the original `MultipartFile` objects Spring provides are only backed by
valid data for the lifetime of the HTTP request — but the worker/coordinator
threads run after the request has already returned 202. Without this
buffering step, a worker reading the original file later would
intermittently find its backing temp file already cleaned up.

**Async HTTP behavior:** the controller returns 202 Accepted immediately
with the batch in `PENDING` status; the client is expected to poll
`GET /api/screenings/{id}` (via `ScreeningBatchController`) to watch
`processedResumes`/`successfulResumes`/`failedResumes`/`status` advance.

**Concrete example (5 resumes, 2 workers, per the actual implementation):**
Coordinator submits 5 tasks to the queue. Workers 1 and 2 each `take()`
one task immediately and start processing (2 running concurrently).
Tasks 3, 4, 5 sit in the `ArrayBlockingQueue` waiting. As soon as worker 1
finishes task 1 (whatever the outcome — recorded via `recordItemResult`,
then `countDown()`), it loops back to `take()` and picks up task 3;
worker 2 does the same with task 4 once it finishes task 2. This repeats
until all 5 have been processed and the latch (initialized to 5) has been
counted down 5 times, at which point the coordinator's `await()` returns
and the batch is finalized.

**Error handling summary:** a bad file fails only its own task
(`InvalidFileException`, caught inside `processOneResume`); the batch as
a whole only reaches `FAILED` via `markFailed` if the *coordinator itself*
throws (not an individual resume failure) — individual failures instead
push the batch toward `PARTIALLY_COMPLETED`.

**Shutdown:** both pools are declared with `@Bean(destroyMethod = "shutdown")`
(worker pool) / Spring's own executor shutdown (coordinator pool), so
they're cleaned up on application context close.

**Best code to show:** `BulkScreeningWorkerPool.java` (the whole class —
under 80 lines, shows `ArrayBlockingQueue`, `put`/`take`, the worker
loop, `shutdown`), `BulkUploadService.runBatch` + `processOneResume` +
the class-level Javadoc (which is literally an ASCII diagram of the whole
pipeline), `AsyncConfig.java` (both pools declared side by side with
their reasoning in comments), `ScreeningBatchService.recordItemResult`
(the `synchronized` counter update).

---

## 11. RANKING + CATEGORIZATION

**`rankCandidates(jobDescriptionId)`** (`RankingService`, read-only):
loads all `CandidateJobApplication`s for the JD, then for each applicant
calls `ScreeningService.getExistingResult` — a pure read that **never**
triggers the AI (it just checks the DB). Applicants with no screening
result yet are simply excluded from the ranked list rather than being
screened on the spot. Sorts by `matchPercentage` descending, assigns rank
numbers 1..N. **AI is not called again here.**

**`screenAllAndRank(jobDescriptionId)`** — the explicit, recruiter-triggered
counterpart: calls `ScreeningService.screenIfNeeded` for every applicant
(screens anyone not already screened, using the same DB-first cost-control
as everywhere else), then delegates to `rankCandidates`. Backs the
"Screen All Candidates" button — the only bulk-screening action left,
since upload itself no longer screens automatically.

**`categorizeCandidates(jobDescriptionId)`:** starts from `rankCandidates`,
then for each candidate:
- If `matchPercentage >= recruitmentProperties.getMatchThreshold()`
  (config: `recruitment.match-threshold`, default 65) → bucketed **SELECTED**.
- Otherwise, tries `findBetterMatch` against every other `ACTIVE` job
  description (`jobDescriptionRepository.findByStatusAndIdNot`) — this
  actively calls `ScreeningService.getOrCreateScreeningResult` for the
  candidate against each other active JD (this is the one deliberate
  exception to "never screen without an explicit action," since it only
  ever runs for a candidate already screened on the JD being viewed). If
  the best other-JD score beats the current score by at least
  `recruitment.other-job-min-score-difference` points (default 10) →
  bucketed **OTHER_JOB_MATCH**; otherwise → **REJECTED**.
- The 10-point minimum exists specifically to stop small amounts of AI
  scoring noise from bouncing a candidate to a different posting for no
  meaningful reason (explicit code comment).

**Cross-job matching:** implemented, as described above, via
`findBetterMatch` / `findOtherJobMatch` (the latter looks up one specific
candidate's alternative match, used by `EmailService` to name the actual
alternative role in an `ALTERNATIVE_ROLE_SUGGESTION` email, and to
auto-move the candidate's application once that email is sent — see
Section 13).

**Missing screening results:** handled by simple exclusion in
`rankCandidates` (`Optional::stream` filters out empty results) — never
an error, never an implicit screen.

**Important repositories/methods:** `CandidateJobApplicationRepository.findByJobDescriptionId`,
`JobDescriptionRepository.findByStatusAndIdNot`, `ScreeningResultRepository.findLatestScreeningResult`
(via `ScreeningService`).

**Files to open:** `RankingService.java` (whole class — every rule is
explained in comments right above the code implementing it), especially
`categorizeCandidates` and `findBetterMatch`.

---

## 12. REPORT GENERATION

`GET/POST` flow starts from **`RankingController.generateTopNReports`**
(`POST /api/job-descriptions/{jobId}/top-n`) → `RankingService.generateTopNReports`
(ranks candidates, takes the top N, calls `ReportService.generateReport`
once per candidate) — reports are generated **on request for the
recruiter's chosen top N only**, never automatically for every candidate.

**`ReportService.generateReport(candidateId, jobDescriptionId)`**
(`@Transactional`, `@Audited(REPORT_GENERATED)`):
1. Loads the `Candidate` and `JobDescription` entities.
2. Loads the latest `ScreeningResult` via
   `screeningResultRepository.findLatestScreeningResult` — **throws**
   (`ResumeTextExtractionException`) if the candidate hasn't been
   screened yet for this JD. A report cannot be generated without a
   screening result.
3. Loads the `CandidateJobApplication` (for recruiter decision/notes, if any).
4. Writes a PDF directly with **Apache PDFBox** (`writePdf`) — a
   single-page `PDPage(PDRectangle.LETTER)`, hand-drawn text lines via
   `PDPageContentStream` (no external template engine — deliberate,
   per the class Javadoc, "no external template engine needed for this
   simple a layout"). Content includes candidate/JD identification, match
   %, AI recommendation, recruiter decision, and full sections (summary,
   matching/missing skills, relevant experience, experience gap,
   education match, strengths, concerns, evidence, recruiter notes) —
   each wrapped to ~95 characters per line (`wrap`). Non-ASCII characters
   are stripped (`sanitize`) since PDFBox's base-14 fonts can't render
   arbitrary Unicode. **Single-page only — content beyond page height is
   truncated** (explicit code comment/behavior in `writePdf`'s loop).
5. Saves the PDF to `uploads/reports/{UUID}.pdf`.
6. Persists a `CandidateReport` row (candidate, JD, screening result, file path).
7. Returns `ReportResponse`.

**Download:** `ReportController.downloadReport` (`GET /api/reports/{id}/download`)
→ `ReportService.getReportFile` → wraps the on-disk path in a Spring
`UrlResource`, served with `Content-Type: application/pdf` and a
`Content-Disposition: attachment` header.

**Authorization:** listing reports for a JD requires
`isJobDescriptionOwner`; downloading a specific report requires
`isReportOwner` (checked transitively through the JD the report was
generated for — see `ResourceOwnershipService.isReportOwner`).

**Transactions/caching/AOP:** `@Transactional` (the report row + PDF file
write are treated as one logical operation), `@Audited(REPORT_GENERATED)`
(logs via `AuditLoggingAspect`). No caching on report generation (each
call always regenerates a fresh PDF file, even if one already exists for
that pair — **not implemented:** there's no dedupe/reuse of an existing
report for the same candidate/JD, unlike the email-send dedupe in
Section 13).

**Files to open:** `ReportService.java` (`generateReport` + `writePdf`),
`RankingController.generateTopNReports` (where the flow starts).

---

## 13. EMAIL SENDING — COMPLETE FLOW

**Single send:** `POST /api/emails` → `EmailController.sendEmail` →
`EmailService.sendEmail(EmailRequest)` (`@Transactional`, `@Audited(EMAIL_SENT)`):
1. Loads the `Candidate`; resolves `emailType` (an `EmailType` enum:
   `SELECTED_CANDIDATE`, `NEXT_STAGE_INVITATION`,
   `ALTERNATIVE_ROLE_SUGGESTION`, `ASSESSMENT_INVITATION`, `REJECTION`) —
   throws `InvalidRequestException` on an unknown value.
2. Loads the `JobDescription` if `jobDescriptionId` was supplied.
3. **Dedupe check:** if a JD is present and
   `emailLogRepository.existsByCandidateIdAndJobDescription_IdAndEmailTypeAndStatus(candidate, jd, type, SENT)`
   is true, skips sending entirely and returns an `"ALREADY_SENT"` response
   — makes re-clicking a bulk "email this category" action safe, never
   double-sends the same kind of email for the same job.
4. For `ALTERNATIVE_ROLE_SUGGESTION`, looks up the specific
   `RankingService.findOtherJobMatch` so the email can name the actual
   alternative role instead of speaking generically.
5. **Subject/body generation** (`buildSubject`/`buildBody`): a `switch`
   over `EmailType` builds hardcoded template text per type (not an
   external template engine — plain string building), appending an
   optional recruiter-supplied `customMessage`.
6. **Sending:** builds a `SimpleMailMessage` (from/to/subject/text) and
   calls `mailSender.send(message)` — `JavaMailSender`, configured via
   `spring.mail.*` (host/port/username/password/starttls, all env-var
   driven, defaulting to `localhost:1025` for local dev with a catcher
   like MailHog).
7. **Error handling:** `MailException` is caught — the send failure is
   logged and the `EmailLog` row is saved with `status = FAILED` and the
   error message, rather than throwing out of the method. The method
   itself never throws for a mail-server problem; the caller always gets
   a definitive `EmailLogResponse` (SENT or FAILED).
8. `emailLogRepository.save(emailLog)` persists the attempt regardless of
   outcome — "the recruiter always gets an accurate log of what was
   tried" (code comment) — this is exactly why the method is `@Transactional`.
9. **Auto-move on alternative-role acceptance:** if the send succeeded
   AND it was an `ALTERNATIVE_ROLE_SUGGESTION` with a resolved match, the
   candidate is automatically applied to the alternative job
   (`candidateService.ensureApplication`) and their original application
   is deleted (`applicationRepository.delete`) — they "belong to the new
   role now, not both at once" (code comment). Their screening result and
   past email history for the original job are left in place (no FK
   forces cleanup).

**Bulk send:** `POST /api/emails/bulk` → `EmailController.sendBulkEmail`
→ `EmailService.sendBulkEmail(BulkEmailRequest)` (`@Transactional`):
loops over `candidateIds`, skips any id with no application against the
target `jobDescriptionId` (quietly, since ids come straight from the
client), otherwise delegates to `sendEmail` for each — one candidate's
failure never stops the rest of the batch (per-item isolation, mirroring
the bulk-resume-screening pattern). Records one summary audit entry
(`EMAIL_SENT` on the JOB_DESCRIPTION, with sent/already-sent/failed
counts) via a direct `AuditService.record` call rather than `@Audited`
(same reasoning as `recordDecision` — the message content is data-dependent).

**Async processing:** **not implemented** — email sending happens
synchronously on the request thread (no `@Async`, no queue); a slow SMTP
server would slow down the HTTP response. Bulk email similarly sends
sequentially, not concurrently (unlike bulk resume upload, which uses the
worker pool) — a good contrast point if asked "why is bulk resume upload
concurrent but bulk email isn't?"

**Classes/config:** `EmailService` (orchestration), `JavaMailSender`
(Spring Boot auto-configured bean from `spring.mail.*` properties),
`EmailLogRepository`/`EmailLog` (the audit trail table for sends),
`EmailRequest`/`BulkEmailRequest` (request DTOs), `EmailLogResponse`
(response DTO), `EmailController`.

**Best 1–3 code sections to show:** `EmailService.sendEmail` (the whole
method — dedupe check, try/catch around the actual send, the auto-move
side effect); the `buildSubject`/`buildBody` `switch` statements (quick,
concrete); the dedupe check line itself
(`existsByCandidateIdAndJobDescription_IdAndEmailTypeAndStatus`) as a
one-line "why re-clicking this button is safe" story.

---

## 14. DATABASE / JPA DESIGN

| Entity | Purpose | Important fields | Relationships | Repository |
|---|---|---|---|---|
| `User` | A recruiter account | `fullName`, `email` (unique), `passwordHash`, `role` (enum, `@Enumerated(STRING)`) | Referenced by `JobDescription.owner` | `UserRepository` (`findByEmail`, `existsByEmail`) |
| `JobDescription` | A job posting | `title`, `department`, `description`, `requiredSkills`, `preferredSkills`, `responsibilities`, `minimumExperience`, `location`, `employmentType`, `status` (enum `JobStatus`) | `@ManyToOne(LAZY)` → `User owner` | `JobDescriptionRepository` (`findByStatus`, `findByStatusAndIdNot`, `existsByIdAndOwner_Email`) |
| `Candidate` | A candidate profile (one row per unique email) | `name`, `email` (unique), `resumeFileName`, `resumeFilePath`, `resumeText` (TEXT) | Referenced by `CandidateJobApplication`, `ScreeningResult`, `CandidateReport` | `CandidateRepository` (`findByEmail`) |
| `CandidateJobApplication` | Join entity: one candidate's application to one JD | `appliedAt`, `recruiterDecision` (enum), `decisionAt`, `recruiterNotes` | `@ManyToOne(LAZY)` → `Candidate`; `@ManyToOne(LAZY)` → `JobDescription` | `CandidateJobApplicationRepository` (`findByJobDescriptionId`, `findByCandidateIdAndJobDescriptionId`, `existsByCandidateIdAndJobDescriptionId`, `existsByCandidateIdAndJobDescription_Owner_Email`) — this relationship exists because the same candidate can legitimately apply to many JDs owned by different recruiters, so ownership of a *candidate* has to be derived through this join rather than stored directly on `Candidate`. |
| `ScreeningResult` | One AI screening outcome for a candidate/JD pair | `matchPercentage`, `summary`, `matchingSkills`/`missingSkills` (delimited TEXT), `relevantExperience`, `experienceGap`, `educationMatch`, `strengths`, `concerns`, `evidence` (via `StringMapConverter`), `recommendation` (enum `AiRecommendation`), `screenedAt` | `@ManyToOne(LAZY)` → `Candidate`; `@ManyToOne(LAZY)` → `JobDescription` | `ScreeningResultRepository` — `findLatestScreeningResult` (custom `@Query`, `ORDER BY screenedAt DESC LIMIT 1`) — the one query the whole cost-control design (Sections 7/9) hinges on. |
| `ScreeningBatch` | Status/progress of one bulk upload job | `status` (enum `ScreeningBatchStatus`), `totalResumes`, `processedResumes`, `successfulResumes`, `failedResumes`, `errorMessage`, `createdAt`/`startedAt`/`completedAt` | `@ManyToOne(LAZY)` → `JobDescription` | `ScreeningBatchRepository` (`findByJobDescription_Owner_EmailOrderByCreatedAtDesc`, `existsByIdAndJobDescription_Owner_Email`) |
| `CandidateReport` | Metadata for a generated PDF report | `filePath`, `generatedAt` | `@ManyToOne(LAZY)` → `Candidate`; → `JobDescription`; → `ScreeningResult` | `CandidateReportRepository` (`findByJobDescriptionId`, `existsByIdAndJobDescription_Owner_Email` — used by `ResourceOwnershipService` for report-download authorization) |
| `EmailLog` | Record of one email send attempt | `recipientEmail`, `emailType` (enum), `subject`, `status` (enum `EmailStatus`), `errorMessage`, `sentAt` | `@ManyToOne(LAZY)` → `Candidate`; `@ManyToOne(LAZY)` → `JobDescription` | `EmailLogRepository` (`findByCandidateId`, `existsByCandidateIdAndJobDescription_IdAndEmailTypeAndStatus` — the dedupe query) |
| `AuditLog` | One recorded audited action | `actor`, `action` (enum `AuditAction`), `resourceType`, `resourceId`, `message`, timestamp | none (flat log row, no FK) | `AuditLogRepository` — currently a bare marker interface (no custom query methods; one was removed as unused during cleanup) |
| `Enums` (not an entity) | Container for all shared enums | `Role`, `JobStatus`, `RecruiterDecision`, `AiRecommendation`, `ScreeningBatchStatus`, `EmailType`, `EmailStatus`, `AuditAction` | — | — |
| `StringMapConverter` (not an entity) | JPA `AttributeConverter<Map<String,String>, String>` | serializes `ScreeningResult.evidence` into one TEXT column | — | — |

**Notable derived/custom queries worth presenting:**
- `findLatestScreeningResult` — a custom `@Query` (JPQL) replacing what
  used to be a long Spring-Data-derived method name
  (`findFirstByCandidateIdAndJobDescriptionIdOrderByScreenedAtDesc`) —
  good talking point on readable naming vs. derived-query verbosity.
- `existsByIdAndOwner_Email` / `existsByCandidateIdAndJobDescription_Owner_Email`
  / `existsByIdAndJobDescription_Owner_Email` — Spring Data's
  underscore-nested-property traversal syntax, used throughout
  `ResourceOwnershipService` to push ownership checks down into a single
  SQL `EXISTS` query rather than loading and checking in Java.
- `existsByCandidateIdAndJobDescription_IdAndEmailTypeAndStatus` — a
  four-condition derived query backing the email dedupe logic.

---

## 15. TRANSACTIONS

Every `@Transactional` usage found in the codebase:

| File | Method | Protects | R/W | Why |
|---|---|---|---|---|
| `JobDescriptionService` | `createJobDescription` | JD insert | write | Explicit boundary on a single logical write |
| `JobDescriptionService` | `deactivateJobDescription` | JD status update | write | Soft-delete write |
| `CandidateService` | `uploadCandidate` | Candidate save + `CandidateJobApplication` save | write | **Two writes that must succeed or fail together** — a saved candidate with no application row (or vice versa) would be a silently broken "applied" state |
| `CandidateService` | `recordDecision` | Application decision update | write | Single logical write plus a follow-up audit call |
| `EmailService` | `sendBulkEmail` | Loop of `sendEmail` calls + summary audit | write | Wraps the whole batch's writes |
| `EmailService` | `sendEmail` | `EmailLog` save (SENT or FAILED) | write | So the log row is saved as one atomic write per attempt, "even though the send itself never throws out of this method" |
| `ReportService` | `generateReport` | PDF write + `CandidateReport` save | write | Report file + DB row as one logical operation |
| `ScreeningBatchService` | `createBatch`, `markProcessing`, `recordItemResult`, `markCompleted`, `markFailed` | Each batch-status transition | write | Each is one atomic state transition on the `ScreeningBatch` row |
| `AuditService` | `record` | `AuditLog` insert | write | Standalone atomic write |
| `LegacyOwnerBackfillRunner` | (startup method) | Backfill of legacy owner data | write | One-time startup migration |

**Deliberately NOT `@Transactional`** (explicitly explained in code comments):
- `ScreeningService.runScreeningAndPersist` — only ever called via
  self-invocation from other methods on the same bean
  (`getOrCreateScreeningResult`/`rescreenCandidate`/`screenIfNeeded`).
  Spring's proxy-based AOP (which both `@Transactional` and `@Cacheable`
  depend on) only intercepts calls arriving through the bean's *external*
  proxy — an internal `this.`-style call never goes through that proxy,
  so the annotation would silently do nothing. It's also just one atomic
  `INSERT` already. **This is one of the single best "do you actually
  understand Spring AOP" talking points in the whole codebase.**

**No read-only transactions are used** (`@Transactional(readOnly = true)`
does not appear anywhere) — **not implemented**, worth noting if asked.

---

## 16. EXCEPTION HANDLING

**Global handler:** `GlobalExceptionHandler` (`@RestControllerAdvice`).

**Custom exceptions** (`ApiExceptions`, all `RuntimeException` static
nested classes): `JobDescriptionNotFoundException`, `CandidateNotFoundException`,
`ResumeNotFoundException`, `ReportNotFoundException`, `ScreeningBatchNotFoundException`
(→ 404), `InvalidFileException`, `ResumeTextExtractionException`,
`DuplicateEmailException`, `InvalidRequestException` (→ 400),
`AiScreeningException` (→ 502 Bad Gateway), `EmailSendException`
(→ 502 Bad Gateway — declared but not currently thrown anywhere in the
codebase's normal flow, since `EmailService.sendEmail` catches
`MailException` internally instead of letting one escape).

**Built-in Spring exceptions handled:** `BadCredentialsException`
(→ 401, "Invalid email or password" — thrown by the `AuthenticationManager`
during login), `MethodArgumentNotValidException` (→ 400, with a field→message
map built from `BindingResult` — this is what makes `@Valid` DTO
validation failures return structured errors), `MaxUploadSizeExceededException`
(→ 400, "Uploaded file exceeds the maximum allowed size" — Spring's own
multipart size guard, `spring.servlet.multipart.max-file-size=5MB`),
`AccessDeniedException` (rethrown, see Section 4 — the fix that makes
`RestAccessDeniedHandler` actually produce a 403).

**Generic fallback:** `@ExceptionHandler(Exception.class)` →
`handleUnexpected` → logs the full stack trace server-side, returns a
generic 500 with no internal detail leaked to the client.

**Response shape:** every handler builds an `ApiError` record
(`timestamp`, `status`, `error` (reason phrase), `message`, optional
`fieldErrors` map) via the private `build(...)` helper — one consistent
JSON error shape across the whole API.

**Concurrency-specific failure handling** is not centralized in
`GlobalExceptionHandler` at all — it's handled locally inside the
concurrency code itself: a resume-processing task's exception is caught
inside `processOneResume`/`BulkScreeningWorkerPool.runWorkerLoop` and
never propagates to an HTTP response (the client only sees it later, as
an incremented `failedResumes` count when polling the batch).

**Example responses a client receives:**
- Bad JD id → `404 {"status":404,"error":"Not Found","message":"Job description not found: 42", ...}`
- Missing/invalid registration field → `400 {"status":400,"error":"Bad Request","message":"Validation failed","fieldErrors":{"email":"must not be blank"}}`
- Wrong password → `401 {"status":401,"error":"Unauthorized","message":"Invalid email or password"}`
- `@PreAuthorize` denial → `403 {"status":403,"error":"Forbidden","message":"You do not have permission to perform this action"}`
- AI call failure → `502 {"status":502,"error":"Bad Gateway","message":"AI screening failed: <detail>"}`

---

## 17. CROSS-CUTTING CONCEPTS MATRIX

| Concept | Where used | Why used | Best file/method to demonstrate |
|---|---|---|---|
| REST | All `controller/*` | Standard resource-oriented API surface | `JobDescriptionController` |
| DTOs | `dto/*` records | Never expose JPA entities directly over the wire | `JobDescriptionRequest`/`Response` |
| Bean Validation (`@Valid`) | Controller method params | Reject malformed input before it reaches services | `AuthController.register` |
| Dependency Injection | Every `@Service`/`@Component`, constructor injection throughout | Testability, no static wiring | any service constructor |
| JPA / Hibernate | `entity/*`, `repository/*` | ORM over PostgreSQL | `CandidateJobApplication` (join entity) |
| Transactions | Section 15 | Atomicity across multi-step writes | `CandidateService.uploadCandidate` |
| Spring Security | `config/SecurityConfig` | Authn/authz framework | `SecurityConfig.securityFilterChain` |
| JWT | `security/JwtService`, `JwtAuthenticationFilter` | Stateless auth | `JwtService.generateToken` |
| BCrypt | `SecurityConfig.passwordEncoder`, `AuthService` | One-way password hashing | `AuthService.register` |
| `@PreAuthorize` | All controllers except `Auth`/`Health`/`Page` | Method-level authorization next to the endpoint it protects | `CandidateController.uploadCandidate` |
| Resource ownership | `ResourceOwnershipService` | Multi-tenant data isolation beyond role checks | `isJobDescriptionOwner` |
| AOP | `aspect/*` | Cross-cutting concerns out of business logic | `AuditLoggingAspect` |
| Custom annotations | `Audited` | Declarative marking of what to audit | `Audited.java` |
| Audit logging | `AuditService`, `AuditLog` | Compliance/traceability trail | `AuditLoggingAspect.logAuditedAction` |
| Caching | `CacheConfig`, `@Cacheable`/`@CachePut`/`@CacheEvict` | Avoid repeat paid AI calls / repeat JD lookups | `ScreeningService.getOrCreateScreeningResult` |
| Exception handling | `GlobalExceptionHandler` | Consistent error contract | `GlobalExceptionHandler.handleAccessDenied` |
| AI integration | `AiScreeningService` | Core product feature | `AiScreeningService.screenCandidate` |
| `PromptTemplate` | `AiScreeningService.buildPrompt` | Parameterized, reusable prompt | `SCREENING_PROMPT` constant |
| External API calls | `ChatClient` (OpenAI), `JavaMailSender` (SMTP) | AI screening, email delivery | `AiScreeningService`, `EmailService.sendEmail` |
| Multithreading | `concurrency/BulkScreeningWorkerPool` | Concurrent resume processing | whole class |
| `ExecutorService` | `AsyncConfig.batchCoordinatorExecutor` | Off-request-thread coordination | `AsyncConfig.java` |
| `BlockingQueue` | `BulkScreeningWorkerPool.queue` | Bounded work handoff | `submit`/`runWorkerLoop` |
| Producer/consumer | Coordinator (producer) + workers (consumers) | Decouple submission from processing | `BulkUploadService.runBatch` + `BulkScreeningWorkerPool` |
| `CountDownLatch` | `BulkUploadService.runBatch`/`processOneResume` | Coordinator waits for all workers without polling | `runBatch` |
| Asynchronous processing | Bulk upload returns 202 immediately | Don't block the HTTP thread on a whole batch | `BulkUploadController.uploadBulk` |
| Ranking | `RankingService.rankCandidates` | Surface best-fit candidates first | `RankingService.java` |
| Report generation | `ReportService` + PDFBox | Shareable, durable candidate summary | `ReportService.writePdf` |
| Email | `EmailService` | Candidate communication, with dedupe | `EmailService.sendEmail` |

---

## 18. PRESENTATION FLOW RECOMMENDATION

Seven flows chosen to cover the concept matrix above with minimal file-hopping (same as the earlier study guide, now cross-checked against the completed final cleanup):

1. **Register → Login → JWT issuance.** UI: the login form. Controller:
   `AuthController`. Service: `AuthService`. Files: `AuthService.java`,
   `JwtService.java`. Concepts: BCrypt, `AuthenticationManager`, JWT
   generation. ~2 min.
2. **Authenticated request → `@PreAuthorize` → 401/403.** UI: any
   protected page load. Files: `JwtAuthenticationFilter.java`,
   `SecurityConfig.java`, `ResourceOwnershipService.java`,
   `GlobalExceptionHandler.java` (the `AccessDeniedException` fix).
   Concepts: stateless auth, authn vs authz, resource ownership. ~2.5 min.
3. **Create Job Description.** UI: "New Job" form. Controller/Service:
   `JobDescriptionController`/`Service`. Concepts: `@Transactional`,
   `@Cacheable`/`@CacheEvict`, `@Audited`+AOP together on one small class.
   ~2 min.
4. **Upload a resume (single).** UI: upload form on a job's detail page.
   Files: `CandidateController.java`, `CandidateService.java` (`uploadCandidate`,
   `resolveContact`). Concepts: multipart handling, file validation
   (magic bytes), text extraction, find-or-create, `@Transactional`
   two-write atomicity. ~2.5 min.
5. **Bulk upload + concurrency (the star of the show).** UI: bulk upload
   button. Files: `BulkUploadController.java`, `BulkUploadService.java`,
   `BulkScreeningWorkerPool.java`, `AsyncConfig.java`,
   `ScreeningBatchService.java`. Concepts: `ExecutorService` +
   `BlockingQueue` + producer/consumer + `CountDownLatch` + 202 Accepted +
   polling. ~4 min (give this the most time).
6. **AI Screening.** UI: "Screen" button / result card. Files:
   `ScreeningController.java`, `ScreeningService.java`,
   `AiScreeningService.java`. Concepts: `PromptTemplate`, structured AI
   output, DB-first cache design, `@Cacheable`/`@CachePut`. ~2.5 min.
7. **Ranking/Categorization → Reports → Email (one combined pass).** UI:
   Ranking tab, Categorization tab, "Email this category" button. Files:
   `RankingService.java`, `ReportService.java` (`generateReport` only),
   `EmailService.java` (`sendEmail` dedupe check). Concepts: threshold
   config, cross-job matching, PDFBox generation, email dedupe + auto-move.
   ~3 min.

Total: ~18–19 minutes of content that can be trimmed to fit whatever slot is actually given.

---

## 19. EXACT FILES TO OPEN DURING PRESENTATION

### MUST OPEN
- **`BulkScreeningWorkerPool.java`** — open the whole file. Point at the
  constructor (worker thread spawn loop), `submit()` (`queue.put`), and
  `runWorkerLoop()` (`queue.take()` + try/catch). Say: "this is a hand-built
  producer/consumer pool on a bounded `ArrayBlockingQueue` — `put` blocks
  the producer under backpressure, `take` blocks idle workers, and one
  bad task can never kill a worker thread."
- **`BulkUploadService.java`** — open `runBatch` and `processOneResume`.
  Point at the `CountDownLatch` creation, the `finally` block
  (`recordItemResult` then `countDown()`), and the class-level Javadoc
  diagram. Say: "the coordinator submits everything then blocks on
  `await()` — this is what lets the HTTP thread return 202 immediately."
- **`ScreeningService.java`** — open the whole class (it's short). Point
  at `getOrCreateScreeningResult`'s DB-first check before the `@Cacheable`
  even matters, and read the class Javadoc aloud — it explains the whole
  cost-control design in the developer's own words.
- **`AiScreeningService.java`** — open `screenCandidate` and
  `buildPrompt`. Point at the `PromptTemplate` placeholders,
  `MAX_RESUME_CHARS`, and `.entity(AiScreeningResult.class)`. Say: "Spring
  AI maps the model's JSON straight onto this record — no manual parsing."
- **`SecurityConfig.java`** — point at
  `.sessionManagement(...STATELESS)`, `.exceptionHandling(...)`, and the
  filter chain order (`addFilterBefore`).
- **`AuditLoggingAspect.java`** + **`Audited.java`** — open both side by
  side (they're both short). Point at `@AfterReturning(pointcut =
  "@annotation(audited)")` and the try/catch that swallows audit
  failures.
- **`GlobalExceptionHandler.java`** — point at the `AccessDeniedException`
  handler and its Javadoc, and be ready to explain the bug it fixes if
  asked.

### GOOD TO OPEN IF ASKED
- `JobDescriptionService.java` (the `@Transactional`/`@Cacheable`/`@Audited` combo in one small class)
- `ResourceOwnershipService.java` (all four ownership checks in one place)
- `RankingService.java` (`categorizeCandidates`/`findBetterMatch`)
- `ReportService.java` (`generateReport`/`writePdf`)
- `EmailService.java` (`sendEmail` — dedupe + auto-move)
- `AsyncConfig.java` (both thread pools side by side)
- `CandidateService.java` (`uploadCandidate`, `resolveContact`)
- `application.properties` (shows every externalized config value at once)

### DO NOT OPEN
- Any DTO record file individually (they're one-liners — mention them, don't open them)
- Entity files (unless asked specifically about a relationship)
- `ResumeTextExtractionService.java`/`ResumeContactExtractor.java` (real
  but not conceptually interesting for this audience)
- `PageController.java` (trivial view-returning controller)
- Repository interfaces individually (reference method names verbally instead)

---

## 20. LIKELY QUESTIONS

1. **Why JWT instead of sessions?** Stateless — no server-side session
   store needed, fits a REST API that a JS frontend calls directly;
   confirmed by `SessionCreationPolicy.STATELESS` and CSRF being disabled
   in `SecurityConfig`.
2. **Why BCrypt?** One-way, salted, deliberately slow hashing — the plain
   password never touches the database (`AuthService.register`).
3. **Why `@PreAuthorize` instead of URL-pattern security rules?**
   Authorization logic (especially resource ownership, which needs the
   path variable's actual value) lives right next to the method it
   protects instead of being centralized and disconnected from context.
4. **Why resource ownership on top of role checks?** One role
   (`RECRUITER`) isn't enough — every recruiter must be confined to their
   own job descriptions/candidates/reports, not just "any recruiter."
5. **Why AOP for auditing instead of manual logging calls?** Removes
   repeated "who did this" logging code from every audited business
   method; a fixed, declarative set of actions (`@Audited`) is exactly
   what AOP is meant to factor out — but note `recordDecision` and bulk
   email use manual `AuditService.record` calls instead, because their
   action value is data-dependent, which the annotation can't express.
6. **Why cache screening results?** Each miss can trigger a paid OpenAI
   API call — caching avoids repeat calls for the same candidate/JD view.
7. **Why check the database if a cache already exists?** The in-memory
   cache is not durable (an app restart empties it) — the DB is the real
   source of truth for "has this pair already been screened," so a cold
   cache can never cause a duplicate paid AI call.
8. **Why not automatically screen resumes on upload?** Screening is a
   paid AI call — upload just stores the resume; screening only happens
   via an explicit action (Screen button / Screen All), so nothing costs
   money without the recruiter asking for it.
9. **Why use AI at all here, instead of just keyword matching?** The
   prompt asks for a structured, evidence-backed judgment (matching
   skills, gaps, experience relevance) — richer than a keyword filter —
   while explicitly telling the model to ignore protected characteristics
   and ground every claim in an actual resume quote.
10. **Why limit resume length (8000 characters) before sending to the AI?**
    Bounds prompt size and cost; resumes are rarely meaningfully longer
    than that for the purposes of this evaluation.
11. **What if important resume information is truncated?** It's simply
    not seen by the model — the prompt instructs the AI to only use
    information actually present in what it's given, so truncation can
    only cause an under-evaluation, never a fabricated one. This is a
    known, accepted tradeoff, not a bug.
12. **Why `BlockingQueue` instead of just an `ExecutorService.submit()` per resume?**
    To make the producer/consumer mechanics (bounded queue, blocking
    put/take, natural backpressure) explicit rather than hidden inside a
    thread pool's internal queue — an explicit design/teaching choice per
    the code's own comments. (Note: the project *does* also use a plain
    `ExecutorService` — for the coordinator, not the workers — so both
    approaches are demonstrated for different jobs.)
13. **Why `CountDownLatch`?** So the coordinator thread can wait for an
    entire batch of worker tasks to finish without polling — it counts
    down from the batch size to zero, one decrement per finished task.
14. **What happens if a worker fails on one resume?** Caught inside
    `processOneResume`/the worker loop; logged; that resume is recorded
    as failed via `recordItemResult`; the worker thread keeps running and
    picks up the next task — one bad PDF can't take down the batch or the
    worker.
15. **What happens if the AI API call fails?** `AiScreeningService` wraps
    the call in try/catch and throws `AiScreeningException`, mapped to
    HTTP 502; in the bulk path, that failure is caught per-item so it
    only fails that one resume's screening, not the whole batch.
16. **Why save the AI result in the database rather than just returning it?**
    So it never needs to be (re-)paid for again for the same pair, and so
    ranking/categorization/reports can all read a stable, persisted
    result later without re-calling the AI.
17. **Why `@CachePut` for rescreening instead of `@CacheEvict` + a plain call?**
    `@CachePut` always executes the method (the fresh AI call) *and*
    updates the cache with the new value in one step — a caller gets the
    new result immediately, and the cache is consistent with it, without
    a separate eviction-then-repopulate round trip.
18. **What would you improve for production?** Reasonable, code-grounded
    answers: externalize the cache to Redis (the in-memory
    `ConcurrentMapCacheManager` doesn't survive a restart or scale across
    instances); make email sending asynchronous; add a real update
    endpoint for job descriptions; add pagination to more list endpoints;
    consider a per-batch lock instead of the single `synchronized` method
    in `ScreeningBatchService` if concurrent-batch volume grew (the code's
    own Javadoc names this exact limitation already).

---

## 21. IMPORTANT DESIGN DECISIONS + LIMITATIONS

| Decision | Why | Benefit | Limitation/tradeoff | How to explain it |
|---|---|---|---|---|
| AI not auto-called on upload | Screening costs money per call | No accidental spend on every upload | Recruiter must remember to screen (mitigated by "Screen All") | "Upload is free; screening is a deliberate, explicit action." |
| DB checked before/alongside cache | In-memory cache isn't durable | A restart can never cause duplicate paid AI calls | Slightly more DB reads than a pure-cache design | "The cache is a speed optimization on top of the database, not a substitute for it." |
| 8000-char resume truncation | Bound prompt size/cost | Predictable, bounded AI cost | Information beyond that point isn't seen by the AI | "The AI is told to only use what it's given — truncation can under-evaluate, never fabricate." |
| Custom `BlockingQueue` worker pool (not a bare `ExecutorService.submit` loop) | Make producer/consumer + backpressure mechanics explicit | Bounded, predictable resource usage under a huge batch | More code to maintain than `Executors.newFixedThreadPool()` alone | "This makes the queue's bounded capacity and blocking behavior visible instead of hidden inside a pool." |
| Separate small `ExecutorService` for the coordinator | Keep HTTP thread non-blocking without growing the worker pool | Recruiter gets a batch id back immediately | Slight extra complexity (two pools instead of one) | "The coordinator only waits on a latch — it doesn't need worker-pool-sized capacity." |
| Resource ownership beyond role checks | One role isn't enough to isolate multiple recruiters' data | Real multi-tenant isolation | More `@PreAuthorize` SpEL expressions to maintain | "Role says *what kind* of user; ownership says *which* recruiter's data." |
| Audit failure never breaks the operation | Auditing is observability, not business logic | A logging bug can never take down a feature | An audit gap could theoretically go unnoticed | "Audit logging is deliberately best-effort — never load-bearing." |
| Email dedupe by (candidate, JD, type, SENT) | Bulk actions get re-clicked | Safe to re-run "Email this category" | An email correctly resent as a *different type* isn't blocked (by design) | "The same message never gets sent twice, but a different follow-up type still goes through." |
| JD soft-delete (deactivate) not hard-delete | Applications/screening results reference the JD | History isn't destroyed | Inactive JDs still occupy storage indefinitely | "Deleting a JD out from under its own history would be destructive." |
| Single-page PDF report, truncated if it overflows | Kept the PDF generation simple (no pagination logic) | Simple, predictable PDFBox code | A very long screening result could be cut off | Acknowledge directly if asked — this is a real, present limitation, not a hidden one. |

---

## 22. FINAL CHEAT SHEET

| Feature | Controller | Service | Key concept | Key file | One-sentence explanation |
|---|---|---|---|---|---|
| Auth | `AuthController` | `AuthService` | JWT + BCrypt | `JwtService.java` | Register/login hash the password and hand back a signed, stateless token. |
| Authorization | (all protected controllers) | `ResourceOwnershipService` | `@PreAuthorize` + ownership | `ResourceOwnershipService.java` | Role says what kind of user; ownership SpEL checks say which recruiter's data. |
| Job Descriptions | `JobDescriptionController` | `JobDescriptionService` | `@Transactional`+`@Cacheable`+`@Audited` | `JobDescriptionService.java` | Reads are cached since JDs change rarely but are read constantly. |
| Resume Upload | `CandidateController` | `CandidateService` | Multipart + find-or-create | `CandidateService.java` | One candidate (by email) can apply to many JDs over time. |
| Bulk Upload | `BulkUploadController` | `BulkUploadService` + `BulkScreeningWorkerPool` | `BlockingQueue` producer/consumer + `CountDownLatch` | `BulkScreeningWorkerPool.java` | A bounded queue and fixed worker threads process resumes concurrently while the HTTP call returns instantly (202). |
| AI Screening | `ScreeningController` | `ScreeningService` + `AiScreeningService` | `PromptTemplate` + DB-first caching | `AiScreeningService.java` | The database, not just the cache, is checked first so a paid AI call is never duplicated. |
| Ranking/Categorization | `RankingController` | `RankingService` | Threshold-driven business rules | `RankingService.java` | A configurable percentage threshold buckets candidates into Selected/Rejected/Other-Job-Match. |
| Reports | `ReportController` | `ReportService` | PDFBox generation | `ReportService.java` | Generates a single-page PDF on request for the recruiter's chosen top-N candidates only. |
| Email | `EmailController` | `EmailService` | Dedupe + audit | `EmailService.java` | Won't send the same email type to the same candidate for the same job twice. |
| Auditing | (cross-cutting) | `AuditService` + `AuditLoggingAspect` | AOP `@AfterReturning` | `AuditLoggingAspect.java` | A custom `@Audited` annotation triggers a reflective, failure-safe audit log write. |
| Exception Handling | (cross-cutting) | `GlobalExceptionHandler` | `@RestControllerAdvice` | `GlobalExceptionHandler.java` | Every exception maps to one consistent JSON error shape and the correct HTTP status. |

---

*Compiled directly from the codebase at the project repository. Every
class, annotation, method and endpoint named above exists in the source
as described; anything not implemented is flagged explicitly rather than
assumed.*
