# Presentation Script — AI Recruitment Platform

**How to use this document:** every flow below is written as OPEN → SHOW → SAY → THEN OPEN. Follow it top to bottom for a full walkthrough, or jump straight to one flow if a reviewer asks about it. Every file, class, method, and endpoint named here is real and currently in the codebase (verified today, post the single/bulk-upload merge). Wherever I could not verify something confidently from the code, it is explicitly marked "This cannot be determined confidently from the code" — do not improvise past that point, just say it plainly.

---

## 0. Presentation order (recommended, ~12–15 minutes of live demo/code)

1. 30-second elevator pitch (below)
2. Registration/Login → JWT issuance (2 min)
3. Authenticated request + `@PreAuthorize` authorization (2 min) — do this right after login, using the JD-create call as the example
4. Create Job Description (1 min)
5. Resume upload — unified single/bulk flow (3 min) — this is the centerpiece; spend real time here
6. AI Screening (2 min)
7. Ranking / Categorization (2 min)
8. Reports + Email (1–2 min, can be brief/combined)
9. Close with cross-cutting concerns if time remains: AOP/auditing, caching, exception handling

If time is short, cut Reports/Email to one sentence each and do NOT cut the upload flow — it's the flow you specifically need to defend (see Section 20).

**30-second elevator pitch (say this first, verbatim or close to it):**
"This is a recruitment platform where a recruiter posts a job description, uploads one or many candidate resumes, and an AI model — via Spring AI — screens each resume against that job description and returns a structured match score with evidence. The recruiter reviews the ranked results, categorizes candidates, generates PDF reports, and emails candidates — but every hiring decision is made by the recruiter, never automatically by the AI. It's a Spring Boot 3.4 / Java 21 backend with a lightweight server-rendered frontend, stateless JWT auth, and a hand-built concurrent pipeline for processing resumes in bulk."

---

## 1. MUST / SHOULD / NICE-TO-KNOW

**MUST KNOW (if you remember nothing else, know these cold):**
- The single-vs-bulk upload merge: there is exactly ONE upload path now, `BulkUploadController` → `BulkUploadService`, and a single resume is literally "a batch of one."
- JWT flow: `JwtAuthenticationFilter` reads the header on every request, `JwtService` issues/validates tokens, stateless sessions (`SessionCreationPolicy.STATELESS`).
- `@PreAuthorize` + `ResourceOwnershipService`: role check (`hasRole('RECRUITER')`) plus a resource-ownership SpEL call (e.g. `@resourceOwnershipService.isJobDescriptionOwner(...)`).
- The concurrency pipeline: `ArrayBlockingQueue` (`BulkScreeningWorkerPool`) + `CountDownLatch` + a separate coordinator `ExecutorService`, and why upload returns immediately (202 Accepted) instead of blocking.
- Screening never happens automatically — only an explicit Screen / Screen All action calls the paid AI API. Upload only stores + creates the application.
- The AI call: Spring AI `ChatClient` + `PromptTemplate` + `.entity(AiScreeningResult.class)` structured output in `AiScreeningService`.

**SHOULD KNOW:**
- `@Audited` + `AuditLoggingAspect` (`@AfterReturning`) for fixed-action events; manual `AuditService.record(...)` calls for data-dependent actions (decisions, batch start/complete, bulk email summary).
- Caching: `@Cacheable`/`@CachePut`/`@CacheEvict` on `jobDescriptions` and `screeningResults`, backed by `ConcurrentMapCacheManager` (`spring.cache.type=simple`).
- `ScreeningService.runScreeningAndPersist` is deliberately NOT `@Transactional` — self-invocation bypasses Spring's proxy-based AOP, so the annotation would be a no-op anyway.
- The categorization logic (SELECTED / REJECTED / OTHER_JOB_MATCH) and its two config-driven thresholds.
- The `GlobalExceptionHandler` + the `AccessDeniedException` fix (rethrow so it reaches `RestAccessDeniedHandler` and produces 403, not 500).

**NICE TO KNOW:**
- PDFBox report generation details (font, wrap width, single-page truncation).
- Email dedupe logic and the alternative-role "move the candidate" side effect.
- Exact repository method names, DTO field lists.
- The `AiScreeningLoggingAspect` (timing wrapper around the AI call).

---

## 2. Flow: Registration & Login → JWT issuance

**OPEN:** `controller/AuthController.java`

**SAY:** "Both registration and login live under `/api/auth`, and both are public — no token required, they're what issues the token. `POST /api/auth/register` creates a recruiter account and immediately logs them in; `POST /api/auth/login` authenticates existing credentials. Both return the same `AuthResponse` shape."

**THEN OPEN:** `service/AuthService.java`

**SAY:** "Registration checks `userRepository.existsByEmail(...)` first and throws `DuplicateEmailException` if taken. The password is hashed with `passwordEncoder.encode(...)` — that's a `BCryptPasswordEncoder` bean from `SecurityConfig` — the plaintext password is never stored. Every new user gets `Role.RECRUITER`; there's only one role in this app, so there's no admin/recruiter split to worry about. After saving the user, it loads `UserDetails` and calls `jwtService.generateToken(userDetails)` to hand back a token immediately — so registering logs you in, you don't have to log in separately afterward."

"Login is simpler: it delegates the actual credential check to Spring Security's `AuthenticationManager.authenticate(...)` with a `UsernamePasswordAuthenticationToken`. If the password's wrong, that throws `BadCredentialsException`, which `GlobalExceptionHandler` maps to a 401. If it succeeds, same as registration — look up the user, generate a token, return it."

**THEN OPEN:** `security/JwtService.java`

**SAY:** "The JWT secret from `security.jwt.secret` is hashed through SHA-256 before being used as the HMAC signing key — that's so a short configured secret still produces a correctly-sized key, it can't accidentally weaken the signature. `generateToken` sets the subject to the user's email, an issued-at, and an expiry (`security.jwt.expiration-ms`), then signs it. `isTokenValid` checks the username matches and the token isn't expired."

**THEN OPEN (frontend):** `templates/login.html`

**SAY:** "On the frontend side, this is a static Thymeleaf page — no server-side templating of data, it's a shell. The submit handler calls `apiJson('/api/auth/login', 'POST', {email, password})`, and on success calls `saveSession(res.token, res.email, res.fullName, res.role)` — which is a helper in `app.js` that writes those into `localStorage` — then redirects to `/dashboard`. There's no session cookie anywhere; the browser's only proof of identity from that point on is the JWT sitting in `localStorage`."

**Likely reviewer questions:**
- "Why JWT instead of sessions?" → Stateless: no server-side session store needed, scales horizontally, and it fits a REST API cleanly (`SessionCreationPolicy.STATELESS` in `SecurityConfig`).
- "What if the token is stolen?" → It's a real risk of `localStorage`-based JWTs (XSS exposure); this app doesn't currently implement refresh tokens, token revocation, or `httpOnly` cookie storage. **This is a genuine limitation, not something the code defends against — say so plainly if asked.**
- "How long does a token last?" → Configured via `security.jwt.expiration-ms`; I'd check `application.properties` for the exact current value before quoting a number.

---

## 3. Flow: Authenticated request + `@PreAuthorize` authorization

**OPEN:** `security/JwtAuthenticationFilter.java`

**SAY:** "Every single request — not just protected ones — passes through this filter once, because it extends `OncePerRequestFilter` and is wired in with `addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)` in `SecurityConfig`. It reads the `Authorization` header; if there's no `Bearer ` prefix, it just calls `filterChain.doFilter(...)` and moves on — meaning an unauthenticated request isn't rejected here, it's rejected later by the authorization rules if the endpoint requires it. If there IS a bearer token, it extracts the username (the email), loads `UserDetails` via `CustomUserDetailsService`, validates the token, and if valid, manually builds a `UsernamePasswordAuthenticationToken` and puts it into `SecurityContextHolder`. That's what makes `authentication.getName()` and `hasRole('RECRUITER')` work everywhere downstream."

**THEN OPEN:** `config/SecurityConfig.java`

**SAY:** "This is where the URL-level rules live: `/api/auth/**` and `/api/health` are public, all the Thymeleaf page routes are public too because they're just static shells with no server-side data, and `anyRequest().authenticated()` covers everything else under `/api/`. CSRF is disabled — deliberately, because there's no session cookie to forge a request against, it's a pure bearer-token API. `@EnableMethodSecurity` at the top of the class is what turns on `@PreAuthorize` checking on controller methods."

**THEN OPEN:** `controller/JobDescriptionController.java` (the `createJobDescription` method) and `security/ResourceOwnershipService.java`

**SAY:** "Here's `@PreAuthorize(\"hasRole('RECRUITER')\")` on create — role-only, because any recruiter can create a JD. But look at delete: `@PreAuthorize(\"hasRole('RECRUITER') and @resourceOwnershipService.isJobDescriptionOwner(#id, authentication)\")`. That's two things: the role check, AND a call into `ResourceOwnershipService`, referenced by its bean name with `@` in SpEL, passing the path variable `#id` and the `authentication` object. `isJobDescriptionOwner` just does `jobDescriptionRepository.existsByIdAndOwner_Email(jobDescriptionId, authentication.getName())` — a single derived-query existence check against the database. If it returns false, Spring Security throws `AccessDeniedException` before the controller method body ever runs."

**SAY (explain the ownership model):** "There are four of these ownership checks in `ResourceOwnershipService`: `isJobDescriptionOwner` (direct owner field), `canAccessCandidate` (a candidate has no direct owner — since the same candidate can legitimately apply to JDs owned by different recruiters — so it's defined as 'this candidate has at least one application against a JD I own'), `isReportOwner` (transitive through the JD the report was generated for), and `isScreeningBatchOwner` (same, transitive through the batch's JD)."

**THEN OPEN:** `exception/GlobalExceptionHandler.java`, the `handleAccessDenied` method

**SAY:** "This one's worth calling out because it was a real bug I found and fixed during testing. `@PreAuthorize` denials throw Spring Security's `AccessDeniedException`. Without this handler, that exception would fall through to the generic `@ExceptionHandler(Exception.class)` catch-all here and get turned into a misleading 500 Internal Server Error. This handler catches `AccessDeniedException` specifically and just rethrows it — which lets it propagate out to Spring Security's own `exceptionHandling().accessDeniedHandler(...)`, wired to `RestAccessDeniedHandler` in `SecurityConfig`, which is the component that actually produces the correct 403 response. I found this from a failing test, confirmed it was a real bug (denied requests really were getting 500s), and fixed it with the user's explicit go-ahead."

**Likely reviewer questions:**
- "Why not just check ownership inside the service method?" → You could, but `@PreAuthorize` keeps the rule declarative and visible right at the endpoint, and it runs before the method body executes at all — cleaner separation of "can this happen" from "what happens."
- "What happens on an expired token?" → `JwtService.isTokenValid` returns false, the filter never sets an `Authentication`, so the request proceeds unauthenticated and gets rejected by the authorization rule (401 via `RestAuthenticationEntryPoint` for missing auth, not 403).
- "Is there role-based UI hiding too, or just backend enforcement?" → Backend `@PreAuthorize` is the actual enforcement. `app.js`'s `renderNav()` conditionally shows nav based on login state, not by role (there's only one role). **Whether there's any additional client-side gating beyond that cannot be determined confidently without re-checking every template** — but functionally, backend authorization is what matters since it's what protects the API.

---

## 4. Flow: Create Job Description

**OPEN:** `templates/dashboard.html`

**SAY:** "The dashboard has a create-JD form. Its submit handler builds a `payload` object from the form fields and calls `apiJson('/api/job-descriptions', 'POST', payload)`, then resets the form and reloads the list by calling `loadJobs()` again, which calls `api('/api/job-descriptions?activeOnly=' + activeOnly)`."

**THEN OPEN:** `controller/JobDescriptionController.java`

**SAY:** "`POST /api/job-descriptions` is `@PreAuthorize(\"hasRole('RECRUITER')\")` — any recruiter, no ownership check yet since nothing exists to own. Read endpoints — `GET` all, `GET` by id — are open to any authenticated user, deliberately: JDs are shared reference data, every recruiter can see what other JDs are open, which matters for the 'other job match' feature later. There's a `DELETE /{id}` that's really a deactivate, and no update endpoint at all — nothing in the UI ever edits an existing JD."

**THEN OPEN:** `service/JobDescriptionService.java`

**SAY:** "`createJobDescription` is `@Transactional` and `@Audited(action = JD_CREATED, resourceType = \"JOB_DESCRIPTION\")`. It builds the entity, stamps `jobDescription.setOwner(owner)` using `currentUserService.getCurrentUser()` — that's the field every ownership check downstream keys off — saves it, converts to the response DTO. `getJobDescriptionById` is `@Cacheable(value = \"jobDescriptions\", key = \"#id\")`, and `deactivateJobDescription` is `@CacheEvict` on that same cache plus `@Audited(JD_DELETED)`. Deactivation sets status to `INACTIVE` rather than deleting the row, because applications and screening results reference this JD — hard-deleting would orphan history."

**Likely reviewer questions:**
- "Why deactivate instead of delete?" → Foreign key history (applications, screening results, reports all reference the JD).
- "Why can any recruiter see any JD, not just their own?" → Needed for the cross-JD 'other job match' feature in `RankingService` — a candidate rejected on JD A can be automatically checked against every other ACTIVE JD.

---

## 5. Flow: Resume Upload — the unified single/bulk pipeline (the centerpiece)

**OPEN:** `templates/job-detail.html` (the upload section)

**SAY:** "On the JD detail page, a recruiter picks one or more files. `resumeFilesSelected` is populated on the file input's `change` event. The upload button's click handler builds a `FormData` from those files and calls `POST /api/job-descriptions/{jobId}/candidates/bulk` — every upload goes through this one endpoint, whether it's one file or fifty. There is no separate single-file upload call anywhere in this UI."

**THEN OPEN:** `controller/CandidateController.java` (top of file, read the class Javadoc aloud)

**SAY (read this almost verbatim, it's the key architectural point):** "This is the file that used to have a separate single-upload endpoint, `POST /api/job-descriptions/{jobId}/candidates`. I removed it, because tracing through the frontend showed `job-detail.html` never calls it — the upload button always posts to the bulk endpoint, even for one file. A single resume is just a batch of one: same `ScreeningBatch`, same worker pool, same code path stores the file, extracts the text, and creates the candidate/application, whether one resume comes in or fifty. That's one upload flow to explain instead of two, and it's provably what production traffic actually uses."

**THEN OPEN:** `controller/BulkUploadController.java`

**SAY:** "`@PostMapping(\"/api/job-descriptions/{jobId}/candidates/bulk\")`, consuming multipart form data. `@PreAuthorize` checks role plus `isJobDescriptionOwner` — you can only upload resumes against a JD you own. It takes `resumes` as a `List<MultipartFile>` and an optional `candidatesJson` string — that's only there so a caller can override the auto-detected name/email/phone for specific files by filename; by default nothing needs to be supplied, contact info is read straight out of the resume text. It calls `bulkUploadService.processBulkUpload(...)` and returns `202 Accepted` — not 200 — because the batch has been queued, not completed."

**THEN OPEN:** `service/BulkUploadService.java` — read the class Javadoc's ASCII diagram aloud, then walk the methods in order

**SAY (part 1 — buffering, the subtle bit):** "Before anything else, `processBulkUpload` does `resumes.stream().map(this::bufferInMemory).toList()`. This matters: the `MultipartFile` objects Spring hands the controller are only backed by valid data for the lifetime of THIS HTTP request. But the actual processing happens on background worker threads, sometimes well after this request has already returned 202. Without buffering, a worker thread reading the original file later would intermittently find its backing temp file already cleaned up by the servlet container — reads would silently come back empty. `bufferInMemory` copies each file's bytes into an `InMemoryMultipartFile` (see `util/InMemoryMultipartFile.java`) right here on the request thread, once, while it's still safe to read them."

**SAY (part 2 — creating the batch and handing off):** "Then it creates a `ScreeningBatch` row via `screeningBatchService.createBatch(...)` with status `PENDING`, captures the acting recruiter's email with `currentUserService.getCurrentUserEmailOrNull()` — deliberately done here, on the request thread, because `SecurityContextHolder` is thread-local and the coordinator/worker threads that run later have no `Authentication` in their own context — and submits `runBatch(...)` to `batchCoordinatorExecutor`. Then it immediately returns `screeningBatchService.getBatch(batch.getId())`. The request thread's job is done at this point."

**SAY (part 3 — the coordinator):** "`runBatch` runs on a coordinator thread. It marks the batch `PROCESSING`, records a `SCREENING_STARTED` audit entry, creates a `CountDownLatch` sized to the number of resumes, and for every file calls `workerPool.submit(() -> processOneResume(...))` — that's `BulkScreeningWorkerPool.submit`, which does `queue.put(task)` on an `ArrayBlockingQueue`. Then it calls `awaitCompletion(latch)`, which blocks with a 10-minute timeout, and once every task has counted down, marks the batch `COMPLETED` and logs `SCREENING_COMPLETED`."

**THEN OPEN:** `concurrency/BulkScreeningWorkerPool.java`

**SAY:** "This is hand-rolled — deliberately not handed to a generic `ExecutorService` — so the producer/consumer mechanics are visible for a class like this. The constructor spins up a fixed number of daemon worker threads, each looping on `queue.take()` — that blocks when there's no work, wakes up the instant something arrives. `submit()` calls `queue.put(task)` on a bounded `ArrayBlockingQueue` — if the queue is full, `put` blocks, which is deliberate backpressure: a huge batch can't spawn unlimited threads or accept unlimited queued work, it just makes the producer wait."

**THEN OPEN:** `config/AsyncConfig.java`

**SAY:** "Two separate pools, and it's worth explaining why they're not one pool. `bulkScreeningWorkerPool` — sized by `recruitment.worker-count` / `recruitment.queue-capacity` — does the actual per-resume work: store, extract text, call the AI. `batchCoordinatorExecutor` is a tiny separate pool, just 2 threads, whose only job is to run the 'submit everything, then await the latch, then finalize the batch' coordination logic off the HTTP thread. Without a separate coordinator thread, the controller would have to block the request thread on the entire batch to return anything — which defeats the whole point of returning 202 immediately and letting the recruiter poll."

**THEN OPEN:** `BulkUploadService.processOneResume` (already open, scroll to it)

**SAY:** "Per file: `candidateService.validateResumeFile(file)` — checks non-empty, size, and PDF magic bytes; `candidateService.storeResumeFile(file)` — writes it under a random UUID filename, never the client-supplied name, so nothing about the upload (including a path-traversal-style filename) can influence where it lands on disk; `resumeTextExtractionService.extractText(storedPath)`; `candidateService.resolveContact(...)` — parses name/email/phone out of the resume text, letting any explicit override win; `findOrCreateCandidate` — dedupes by email; `saveResumeForCandidate` — persists; `ensureApplication` — links this candidate to this JD if they haven't already applied. Notice what's NOT here: no AI call. The comment in the code says it directly — upload only stores the resume and creates the application, screening only happens from an explicit action, so uploading a hundred resumes never silently triggers a hundred paid AI calls."

**SAY (the finally block — this is the concurrency correctness point):** "The `finally` block calls `screeningBatchService.recordItemResult(batchId, success)` THEN `latch.countDown()`, in that order — deliberately. That ordering matters: `CountDownLatch` guarantees a happens-before relationship between a thread's `countDown()` and another thread's `await()` returning, so by the time the coordinator's `awaitCompletion` returns, every worker's progress update is guaranteed visible. And this is in `finally`, so one corrupt PDF or one AI failure can never leave the whole batch hanging forever or drag the rest of the batch down."

**THEN OPEN:** `service/ScreeningBatchService.java`, the `recordItemResult` method

**SAY:** "This method is `synchronized` — multiple worker threads finish resumes concurrently and all call this on the same batch row, so it's a synchronized read-modify-write to avoid losing an increment to a race. The code itself is honest that this is coarse — it serializes progress updates across ALL in-flight batches project-wide, not just the one being updated — and says a per-batch lock object would be the next optimization if this needed to scale further. At this project's scale (a handful of concurrent recruiters, one bulk upload at a time each) that's a reasonable tradeoff, not a real bottleneck."

**THEN OPEN (frontend, polling):** `job-detail.html`, `pollBatchUntilDone`

**SAY:** "Since upload returns immediately, the frontend polls `GET /api/screenings/{batchId}` every 2000ms via `pollBatchUntilDone` until status is `COMPLETED`, `PARTIALLY_COMPLETED`, or `FAILED`, then calls `loadCandidates()` to refresh the table."

**Likely reviewer questions:**
- "Why not just use `@Async`?" → `@Async` alone wouldn't give the explicit bounded-queue backpressure or the producer/consumer visibility this class demonstrates; also the batch coordination (latch, per-item progress) needs its own state machine (`ScreeningBatch`) regardless of the threading primitive chosen.
- "What if the recruiter closes the browser mid-upload?" → Doesn't matter — the batch runs entirely server-side, decoupled from the HTTP request/response lifecycle after the 202 response.
- "What happens to the buffered in-memory files if the app crashes mid-batch?" → They're lost; there's no persistence of the batch's pending work itself, only of the `ScreeningBatch` row's counters. **This cannot be determined to have any crash-recovery/resume behavior from the code** — a restart would leave a batch stuck at whatever state it was in.
- "Why remove the old single-upload endpoint instead of keeping both?" → It was genuinely dead code — confirmed by reading the actual `job-detail.html` upload handler, which always posts to the bulk endpoint — and having two flows to explain/maintain for functionally identical behavior was strictly worse.
- "Is there a limit on how many files per batch?" → Not enforced explicitly in `BulkUploadController`/`BulkUploadService` beyond the multipart size limits (`spring.servlet.multipart.max-file-size`) and per-file 5MB check in `CandidateService`. **A max-files-per-request limit was not found in the code I reviewed** — worth flagging as a possible gap if asked directly.

---

## 6. Flow: AI Screening

**OPEN:** `templates/job-detail.html`, the per-candidate Screen button and "Screen All" button

**SAY:** "In the Candidates tab, each row has a Screen button — disabled/relabeled 'Screened' once a result exists — that calls `POST /api/candidates/{id}/screen?jobDescriptionId={jobId}`. There's also a 'Screen All' button on the ranking side that calls `POST /api/job-descriptions/{jobId}/screening/screen-all`."

**THEN OPEN:** `controller/ScreeningController.java`

**SAY:** "One endpoint, `screenCandidate`, `@PreAuthorize` scoped to the JD owner. It takes an optional `force` query param: if false (default) it calls `getOrCreateScreeningResult`; if true, `rescreenCandidate` — an explicit re-run, e.g. because the resume changed."

**THEN OPEN:** `service/ScreeningService.java`

**SAY:** "This is the app's main cost-control point. `getOrCreateScreeningResult` is `@Cacheable(value = \"screeningResults\", key = \"#candidateId + '-' + #jobDescriptionId\")` — but look inside `runScreeningAndPersist`: even bypassing the cache, it checks the DATABASE first via `findLatestScreeningResult` before ever calling the AI. That's deliberate — a cold cache after a restart still can't trigger a duplicate paid API call for a pair that's already been screened. `rescreenCandidate` is `@CachePut` — always calls the AI fresh and overwrites the cache. `getExistingResult` is pure read, used by ranking/categorization so just viewing those tabs never triggers screening. `screenIfNeeded` is used by bulk 'Screen All' — same 'check the DB first' logic, called via self-invocation."

**SAY (the self-invocation / no-@Transactional point — a SHOULD KNOW that shows depth):** "Notice `runScreeningAndPersist` is private and NOT `@Transactional`, even though it does a DB write. The comment explains why: it's only ever called via self-invocation from the other public methods on this same bean. Spring's proxy-based AOP — which is how both `@Transactional` and `@Cacheable` actually work — only intercepts calls that come in through the bean's Spring-managed proxy from outside the class. An internal `this.` call never goes through that proxy, so a `@Transactional` here would silently do nothing. It's fine anyway because it's a single `save()` call, already atomic as one INSERT."

**THEN OPEN:** `service/AiScreeningService.java`

**SAY:** "This is where Spring AI comes in. The constructor takes a `ChatClient.Builder` and builds a `ChatClient`. `SCREENING_PROMPT` is a `PromptTemplate` with placeholders for the JD's title, department, description, required/preferred skills, responsibilities, minimum experience, and the resume text — truncated to 8000 characters to bound cost. The prompt explicitly instructs the model to ignore name, gender, age, ethnicity, and other personal characteristics, and to only cite evidence that actually appears in the resume text, not invent qualifications. The call itself is `chatClient.prompt(prompt).call().entity(AiScreeningResult.class)` — that `.entity(...)` is Spring AI's structured-output feature, it parses the model's response directly into a Java record instead of you hand-parsing JSON."

**SAY (validation):** "If the call throws, it's wrapped and rethrown as `AiScreeningException`, which `GlobalExceptionHandler` maps to a 502 Bad Gateway — correctly modeling this as an upstream dependency failure, not a client error. If the AI returns a match percentage outside 0–100, that's also rejected as invalid."

**THEN OPEN:** `aspect/AiScreeningLoggingAspect.java` (quick mention)

**SAY:** "One more cross-cutting piece: this `@Around` aspect wraps every call to `AiScreeningService.screenCandidate` and logs how long it took and whether it succeeded — since every AI call costs money and adds latency, that's worth tracking centrally rather than sprinkling timing code inside the service itself."

**Likely reviewer questions:**
- "What AI model/provider is this using?" → Spring AI's `ChatClient` abstraction — the specific provider is whatever `spring.ai.openai.*` (or equivalent) is configured to in `application.properties`. **I'd check that file live rather than guess the exact model name.**
- "Is the AI score ever used to make a decision automatically?" → No — explicitly not. The AI result (`ScreeningResult`/`AiRecommendation`) is a suggestion; the recruiter's own decision (`RecruiterDecision` on `CandidateJobApplication`) is the only thing anyone acts on, and it's always a separate, explicit action.
- "How do you prevent prompt injection from a malicious resume?" → **Cannot be determined confidently from the code** — there's no visible sanitization of resume text before it's interpolated into the prompt beyond length truncation. Worth naming as a known limitation if pressed.

---

## 7. Flow: Ranking & Categorization

**OPEN:** `templates/job-detail.html`, the Categorization/Ranking tab JS

**SAY:** "`loadCandidates()` does `Promise.all([GET .../candidates, GET .../categorization])` and computes an 'effective' status per candidate via `computeEffectiveDecisions()` — merging the recruiter's explicit decision, other-job-match membership, and threshold-based bucketing, with a defined precedence: explicit decision beats other-job-match(HOLD), which beats selected, which beats rejected, which beats not-yet-screened. `renderCategorization` renders three columns — Selected / Hold / Rejected — with decision-override buttons wired to `recordDecision`."

**THEN OPEN:** `controller/RankingController.java` and `service/RankingService.java`

**SAY:** "`GET /{jobId}/ranking` calls `rankCandidates` — deliberately read-only, it only includes candidates who ALREADY have a screening result (`screeningService.getExistingResult`), sorted by match percentage descending. It never screens anyone on the fly — opening this tab can never trigger a paid AI call. `POST /{jobId}/screening/screen-all` is the one exception — it explicitly screens everyone unscreened first (`screenIfNeeded`), then ranks."

**SAY (categorization):** "`categorizeCandidates` buckets every applicant: at or above `recruitmentProperties.getMatchThreshold()`, they're SELECTED. Below it, `findBetterMatch` checks every other ACTIVE job description — screening the candidate against each one via `getOrCreateScreeningResult` — and if the best alternative beats their current score by at least `otherJobMinScoreDifference` points, they go to OTHER_JOB_MATCH instead of REJECTED. The code's own comment gives a concrete example: with the default threshold difference of 10, a candidate scoring 60% here and 74% elsewhere becomes OTHER_JOB_MATCH; 60% vs 62% stays REJECTED — a small amount of AI noise shouldn't bounce someone to a different posting."

**SAY (the "exception to never-auto-screen" point — worth calling out proactively):** "This IS a case where screening happens without an explicit user action per se — `findBetterMatch` actively screens against other JDs. But the code comment explains the boundary carefully: it only ever runs for a candidate who has ALREADY been screened for the job currently being viewed, because `rankCandidates` only ever hands `findBetterMatch` candidates it found via `getExistingResult`. So it can't fire from an upload, and it can't fire from opening a job that hasn't been screened yet — it's scoped specifically to 'this candidate was already screened here, now let's see if they fit better elsewhere,' which is the actual point of the feature."

**Likely reviewer questions:**
- "Are the threshold and score-difference configurable?" → Yes, `RecruitmentProperties.matchThreshold` and `otherJobMinScoreDifference` — externalized config, not hardcoded.
- "What if a candidate matches well on three other JDs?" → `findBetterMatch` iterates all other active JDs and keeps only the single best score (`bestScore`/`bestJob`), so only the strongest alternative is ever surfaced.

---

## 8. Flow: Reports

**OPEN:** `templates/job-detail.html`, the Top-N button and report list

**SAY:** "The recruiter picks a number N and clicks a button that calls `apiJson('/api/job-descriptions/{jobId}/top-n', 'POST', {topN})`. Each report row in the resulting list has a 'Download PDF' button calling `downloadBlobFile('/api/reports/{id}/download', filename)`."

**THEN OPEN:** `service/RankingService.generateTopNReports` and `service/ReportService.java`

**SAY:** "`generateTopNReports` takes the already-ranked list and generates a report for only the top N — not the whole pool, since a PDF per rejected candidate would be wasted work. `ReportService.generateReport` is `@Transactional` and `@Audited(REPORT_GENERATED)`. It requires an existing `ScreeningResult` — you can't generate a report for someone who hasn't been screened, it throws otherwise. It builds the PDF directly with Apache PDFBox — no template engine, since the layout is a single simple page: `PDPageContentStream`, Helvetica/Helvetica-Bold via `Standard14Fonts`, manual line wrapping at 95 characters, and content is truncated if it overflows one page. It writes candidate info, match percentage, AI recommendation, recruiter decision, then every screening field (summary, matching/missing skills, experience gap, education match, strengths, concerns, evidence), plus recruiter notes if present."

**SAY (a nice detail):** "There's a `sanitize()` step before writing any text — PDFBox's base-14 fonts only support WinAnsiEncoding, so any character outside printable ASCII gets replaced with `?` rather than throwing or corrupting the PDF."

**THEN OPEN:** `controller/ReportController.java`

**SAY:** "Download is `@PreAuthorize` scoped via `isReportOwner`, which checks ownership transitively through the JD the report was generated for. The download response sets `Content-Disposition: attachment` with a generated filename."

**Likely reviewer questions:**
- "Why download via a blob helper instead of a plain link?" → A plain `<a href>` navigation doesn't attach the `Authorization` header, and this endpoint requires a valid JWT — `apiBlob` fetches the file with the header attached and creates an object URL client-side.

---

## 9. Flow: Email

**OPEN:** `templates/job-detail.html`, single-email and bulk-email forms

**SAY:** "There's a single-send form (`apiJson('/api/emails', 'POST', payload)`) and a bulk-send form used from the categorization columns: `lastCategorizationBuckets[category]` — client-side state remembered from the last `renderCategorization()` call — supplies the candidate ids, and it posts to `/api/emails/bulk`."

**THEN OPEN:** `controller/EmailController.java` and `service/EmailService.java`

**SAY:** "Every send is `@Transactional`. `sendEmail` is also `@Audited(EMAIL_SENT)`. First it resolves the `EmailType` and checks `emailLogRepository.existsByCandidateIdAndJobDescription_IdAndEmailTypeAndStatus(...)` — if this exact email type was already SENT to this candidate for this job, it's skipped and returns an ALREADY_SENT response instead of resending. That's what makes re-clicking 'Email a Category' later safe — it won't spam anyone twice."

**SAY (the alternative-role side effect — a good 'shows depth' detail):** "For `ALTERNATIVE_ROLE_SUGGESTION` emails specifically, it looks up the actual matched alternative role via `rankingService.findOtherJobMatch(...)` so the email can name the real role instead of speaking generically. And once that email is actually sent, the code doesn't just log it — it calls `candidateService.ensureApplication(candidate, alternativeJob)` to apply the candidate to the new role, then deletes their `CandidateJobApplication` for the original job. So the candidate is genuinely moved, not just notified — they stop appearing in the original JD's candidate list and start appearing in the new one's."

**SAY (bulk send isolation):** "`sendBulkEmail` iterates candidate ids, skips any that don't actually have an application against the given job (protecting against stale/foreign ids from the client), and wraps each individual send in a try/catch so one failure — bad mail server, whatever — never stops the rest of the batch. It ends with one audit record summarizing sent/already-sent/failed counts."

**Likely reviewer questions:**
- "What happens on an actual send failure (SMTP down)?" → Caught as `MailException`, the `EmailLog` row is saved with status `FAILED` and the error message recorded — the method itself doesn't throw, so a caller always gets a response back describing what happened.
- "Is there a local test setup?" → The code comment recommends pointing `spring.mail.*` (`MAIL_HOST`/`MAIL_PORT`) at a local catcher like MailHog/Mailtrap for development so nothing goes to real inboxes.

---

## 10. Dedicated trace: Security (summary — see Sections 3, 2 above for the full walkthrough)

Files, in the order a request touches them: `JwtAuthenticationFilter` → `JwtService`/`CustomUserDetailsService` → `SecurityContextHolder` → `@PreAuthorize` SpEL evaluation → `ResourceOwnershipService` → (on denial) `AccessDeniedException` → `GlobalExceptionHandler.handleAccessDenied` (rethrow) → `RestAccessDeniedHandler` (403 response). On missing/invalid auth to a protected endpoint, `RestAuthenticationEntryPoint` produces 401 instead.

Password hashing: `BCryptPasswordEncoder` bean in `SecurityConfig`. Auth provider: `DaoAuthenticationProvider` wired with that encoder and `CustomUserDetailsService`.

---

## 11. Dedicated trace: AOP / Auditing

**OPEN:** `aspect/Audited.java`, then `aspect/AuditLoggingAspect.java`

**SAY:** "`@Audited` is a custom annotation with two fields, `action` (an `AuditAction` enum value) and `resourceType` (a string). It's applied to service methods where the audit action is fixed by which method ran — JD create, resume-related events, email sent, report generated. `AuditLoggingAspect` is `@AfterReturning(pointcut = \"@annotation(audited)\", returning = \"result\")` — it fires after any `@Audited`-annotated method returns successfully, never on exception, so a failed operation never gets logged as if it succeeded."

**SAY (the reflective bit — genuinely interesting to point out):** "It tries to pull a resource id and a human label off the method's return value using a small fixed list of accessor method names — `getId`/`id`/`getCandidateId`/`candidateId` for the id, `getTitle`/`getCandidateName`/`getEmail` for the label — via reflection, falling back to the first `Long` argument if no id accessor matched. If nothing matches, the row is still written with those fields null rather than failing the request — the comment is explicit that auditing must never be able to break the feature it's observing. The whole thing is wrapped in a try/catch that just logs a warning on any failure."

**SAY (when @Audited ISN'T used):** "Some audit calls are manual instead — `CandidateService.recordDecision` and `EmailService.sendBulkEmail`'s summary, for instance — because the action code itself depends on runtime data (SELECTED vs. HOLD vs. REJECTED), which the fixed-action annotation can't express. The code comment says this directly: annotating every branch with a different action would be more confusing than just calling `AuditService.record(...)` explicitly at the point that already knows the outcome."

**THEN OPEN:** `service/AuditService.java`

**SAY:** "Deliberately thin — one `@Transactional` method, `record(...)`, that builds and saves an `AuditLog` row. It exists mainly as a stable, mockable seam both the aspect and manual callers share."

---

## 12. Dedicated trace: Multithreading / Async (see Section 5 for the full walkthrough)

Summary chain: HTTP thread (buffers files, creates batch, submits to `batchCoordinatorExecutor`) → coordinator thread (marks PROCESSING, submits N tasks to `BulkScreeningWorkerPool`, awaits a `CountDownLatch`) → worker threads (`ArrayBlockingQueue.take()` loop, each running `BulkUploadService.processOneResume`) → each worker's `finally` block does a synchronized progress update then `countDown()` → coordinator's `await()` unblocks once the latch reaches zero → batch finalized COMPLETED/PARTIALLY_COMPLETED/FAILED.

Two separate pools and why: `bulkScreeningWorkerPool` (does the actual work, bounded/backpressured) vs. `batchCoordinatorExecutor` (tiny, 2 threads, only ever blocks on a latch — see `config/AsyncConfig.java`'s Javadoc for the full reasoning).

---

## 13. Dedicated trace: Caching

**OPEN:** `config/CacheConfig.java`

**SAY:** "`@EnableCaching`, backed by `spring.cache.type=simple` — a plain `ConcurrentMapCacheManager`, in-memory, no Redis, appropriate for this project's scale. Two named caches: `jobDescriptions` and `screeningResults`."

**SAY:** "`JobDescriptionService.getJobDescriptionById` is `@Cacheable(value = \"jobDescriptions\", key = \"#id\")`; `deactivateJobDescription` is `@CacheEvict` on the same key — so a deactivated JD's cached response can't go stale. `ScreeningService.getOrCreateScreeningResult` is `@Cacheable(value = \"screeningResults\", key = \"#candidateId + '-' + #jobDescriptionId\")`; `rescreenCandidate` is `@CachePut` on the same key, so an explicit re-screen overwrites the cache rather than just evicting it."

**SAY (tie back to cost control):** "The caching here isn't just a performance optimization — it's cost control, since a cache hit avoids a paid AI API call. But as covered in the screening flow, the DB check inside `runScreeningAndPersist` is the real backstop; the cache is a fast path on top of it, not the only thing preventing duplicate AI calls."

---

## 14. Dedicated trace: Error handling

**OPEN:** `exception/GlobalExceptionHandler.java`

**SAY:** "One `@RestControllerAdvice` class, kept intentionally small. Not-found exceptions (JD, candidate, resume, report, screening batch) → 404. Bad-request-shaped exceptions (invalid file, resume text extraction failure, duplicate email, invalid request) → 400. `MaxUploadSizeExceededException` → 400 with a clear message. `BadCredentialsException` → 401. `AiScreeningException` → 502 Bad Gateway — correctly modeling the AI provider as an upstream dependency. `EmailSendException` → 502. `MethodArgumentNotValidException` (bean validation failures) → 400 with a field-by-field error map. `AccessDeniedException` → rethrown so Spring Security's own handler produces 403 (see Section 3 — this was the real bug I found and fixed). Everything else falls through to a generic `Exception` handler → 500, logged server-side, with no internal stack trace leaked to the client."

**SAY (why this design):** "The comment in the file states the philosophy directly: this only handles the cases the application currently produces, and unexpected exceptions deliberately degrade to a generic 500 rather than trying to be exhaustive — so nothing about internal implementation details leaks through an error response."

---

## 15. Frontend-to-backend tracing (the real stack — not React)

**OPEN:** `src/main/resources/static/js/app.js`

**SAY:** "There is no SPA framework here — no React, no build step. It's Thymeleaf-rendered static page shells plus one shared vanilla JS helper file. `app.js` gives every page: `getToken()`/`saveSession()`/`clearSession()` (all `localStorage`-backed), `requireAuth()` (redirects to `/login` if no token), and the real workhorses — `api(path, options)`, an async fetch wrapper that attaches `Authorization: Bearer <token>`, redirects to `/login` and throws on a 401, and throws an `Error` (with `.body` set) on any other non-OK response; `apiJson(path, method, data)`, a thin convenience wrapper over `api` for JSON bodies; `apiBlob(path)`, which fetches a JWT-protected binary resource as a `Blob` — needed because a plain `<a href>` navigation can't attach the auth header; and `downloadBlobFile(path, filename)`, which turns that blob into a temporary `<a download>` click. `renderNav()` renders the top nav based on login state and is called on `DOMContentLoaded`."

**SAY (the pattern, stated plainly):** "Every page follows the same shape: a static HTML shell with no server-rendered data, a `<script>` block that calls `requireAuth()`, then one or more `api`/`apiJson` calls on page load to populate the DOM directly. `login.html` and `dashboard.html` are the simplest examples; `job-detail.html`, at 638 lines, is the richest — it's effectively a small single-page app bolted onto one Thymeleaf template, coordinating four data sources (job info, candidates, categorization, reports) and keeping them in sync after every mutating action."

**SAY (the sync pattern worth calling out):** "Look at `recordDecision` in `job-detail.html` — after `PUT /api/candidates/{id}/decision` succeeds, it calls both `loadCandidates()` AND `loadCategorization()`, not just one. That's because a decision change can move a candidate between categorization buckets, and the two views would otherwise drift out of sync. Same idea in the bulk-email handler: after `/api/emails/bulk` succeeds, it reloads categorization again, since an alternative-role email side-effect actually moves a candidate between jobs (Section 9)."

**Full endpoint-to-JS map (say this as a fast rundown if asked "walk me through every button"):**
- Login form → `apiJson('/api/auth/login', 'POST', {...})`
- Dashboard "create JD" form → `apiJson('/api/job-descriptions', 'POST', payload)`
- Dashboard job list load → `api('/api/job-descriptions?activeOnly=...')`
- Dashboard "Deactivate" button → `api('/api/job-descriptions/{id}', {method:'DELETE'})`
- Job-detail page load → `GET /api/job-descriptions/{jobId}` (`loadJob()`)
- Per-candidate "Screen" button → `POST /api/candidates/{id}/screen?jobDescriptionId={jobId}`
- Upload button → `POST /api/job-descriptions/{jobId}/candidates/bulk` (FormData), then polls `GET /api/screenings/{batchId}`
- "Screen All" button → `POST /api/job-descriptions/{jobId}/screening/screen-all`
- Top-N button → `apiJson('/api/job-descriptions/{jobId}/top-n', 'POST', {topN})`
- Reports list load → `GET /api/job-descriptions/{jobId}/reports`
- "Download PDF" button → `downloadBlobFile('/api/reports/{id}/download', ...)`
- Candidates/categorization load → `Promise.all([GET .../candidates, GET .../categorization])`
- Decision buttons (in candidates or categorization view) → `PUT /api/candidates/{id}/decision`
- Single email form → `apiJson('/api/emails', 'POST', payload)`
- Bulk email form → `apiJson('/api/emails/bulk', 'POST', payload)`

---

## 16. Database tracing (entity relationships, as used across the flows above)

**This section is based on the entities/repositories referenced throughout the services above; I have not re-read every entity/repository file column-by-column in this pass, so treat the field-level detail as directional and verify against `entity/*.java` live if a reviewer asks for an exact column name.**

- `User` — a registered recruiter (`Role.RECRUITER` always). Owns `JobDescription`s.
- `JobDescription` — has an `owner` (`User`), a `status` (`ACTIVE`/`INACTIVE`), title/department/description/skills/responsibilities/etc.
- `Candidate` — deduplicated by email; holds resume file path, filename, and extracted resume text.
- `CandidateJobApplication` — the join entity linking a `Candidate` to a `JobDescription`; carries `recruiterDecision` (`PENDING_REVIEW`/`SELECTED`/`HOLD`/`REJECTED`), `decisionAt`, `recruiterNotes`, `appliedAt`.
- `ScreeningResult` — one row per (candidate, JD) pair (latest one fetched via `findLatestScreeningResult`), holding match percentage, summary, matching/missing skills, experience gap, education match, strengths, concerns, an evidence map, and the AI's `recommendation`.
- `ScreeningBatch` — one row per bulk upload request; tracks status and progress counters (`totalResumes`, `processedResumes`, `successfulResumes`, `failedResumes`) plus `jobDescription`.
- `CandidateReport` — one row per generated PDF report, referencing `candidate`, `jobDescription`, `screeningResult`, and the file path on disk.
- `EmailLog` — one row per email attempt (sent or failed), referencing `candidate`, `jobDescription`, `emailType`, `status`, and `sentAt`.
- `AuditLog` — one row per audited action, holding actor, action, resourceType, resourceId, message, timestamp.

**Ownership-check queries worth knowing by name** (all in `ResourceOwnershipService`, all simple `existsBy...` derived queries):
- `jobDescriptionRepository.existsByIdAndOwner_Email(...)`
- `applicationRepository.existsByCandidateIdAndJobDescription_Owner_Email(...)`
- `candidateReportRepository.existsByIdAndJobDescription_Owner_Email(...)`
- `screeningBatchRepository.existsByIdAndJobDescription_Owner_Email(...)`

**The one hand-written JPQL query worth knowing** (renamed for presentation clarity earlier in this project's cleanup pass):
```java
@Query("SELECT r FROM ScreeningResult r WHERE r.candidate.id = :candidateId "
        + "AND r.jobDescription.id = :jobDescriptionId ORDER BY r.screenedAt DESC LIMIT 1")
Optional<ScreeningResult> findLatestScreeningResult(...)
```
"This used to be a Spring Data derived query name, `findFirstByCandidateIdAndJobDescriptionIdOrderByScreenedAtDesc` — same exact behavior, just spelled out as JPQL with a clear name instead, purely so it reads well when I have to say it out loud in a presentation."

---

## 17. Annotation glossary (say these definitions in plain language if asked)

- **`@RestController`** — a Spring MVC controller whose method return values are serialized straight to the HTTP response body (JSON), no view resolution.
- **`@Service`** — marks a class as a Spring-managed business-logic bean, eligible for dependency injection.
- **`@Transactional`** — wraps a method in a database transaction; only works through Spring's proxy (see the `ScreeningService.runScreeningAndPersist` self-invocation caveat in Section 6).
- **`@PreAuthorize("...")`** — a Spring Security method-security annotation; evaluates a SpEL expression before the method runs, throwing `AccessDeniedException` if it's false. Requires `@EnableMethodSecurity` (set in `SecurityConfig`).
- **`@Cacheable` / `@CachePut` / `@CacheEvict`** — Spring's caching abstraction. `@Cacheable` returns a cached value if present, otherwise runs the method and caches the result. `@CachePut` always runs the method and updates the cache. `@CacheEvict` removes an entry.
- **`@Aspect` / `@Component`** — marks a class as an AspectJ aspect that Spring will apply as a Spring AOP proxy-based interceptor.
- **`@AfterReturning(pointcut = ..., returning = ...)`** — runs after a matched method returns normally (not on exception), with access to the return value.
- **`@Around`** — wraps a matched method entirely; the aspect controls whether/when the original method runs (via `joinPoint.proceed()`), used here for timing the AI call.
- **`@Audited`** — a custom annotation (this project's own, in `aspect/Audited.java`) marking a method for automatic audit logging via `AuditLoggingAspect`.
- **`@Value("${...}")`** — injects a configuration property value from `application.properties`/environment.
- **`@RestControllerAdvice`** — a global `@ExceptionHandler` container applied across all `@RestController`s.
- **`@Valid` / `@RequestBody`** — triggers bean validation on a deserialized request body; validation failures produce `MethodArgumentNotValidException`.

---

## 18. Per-concept Q&A blocks

**Concept: Stateless JWT auth**
- Where: `security/JwtService.java`, `security/JwtAuthenticationFilter.java`, `config/SecurityConfig.java`
- How: token issued at login/register, sent as a bearer header, validated per-request, never stored server-side.
- What to say: "No session state on the server at all — horizontally scalable, and it matches a pure REST API."
- Likely question: "How do you log a user out?" → `clearSession()` in `app.js` just removes the token from `localStorage`; there's no server-side token blacklist/revocation. **This means a stolen token remains valid until it naturally expires — a real limitation, not a designed-around case.**

**Concept: Resource ownership authorization**
- Where: `security/ResourceOwnershipService.java`
- How: four small boolean methods, each a single `existsBy...` repository call, referenced from `@PreAuthorize` SpEL.
- What to say: "Deliberately not a generic permission framework — with one role and three resource shapes, a bigger abstraction would solve a problem this project doesn't have."
- Likely question: "Why does `canAccessCandidate` work differently from `isJobDescriptionOwner`?" → Because a `Candidate` has no direct owner (the same person can apply to multiple recruiters' JDs); ownership is defined transitively through their application.

**Concept: The unified upload pipeline**
- Where: `controller/BulkUploadController.java`, `service/BulkUploadService.java`, `concurrency/BulkScreeningWorkerPool.java`
- How: single endpoint, in-memory buffering, coordinator thread + bounded worker pool + latch.
- What to say: "One resume is a batch of one — I verified this by tracing the actual frontend upload handler, which always calls the bulk endpoint."
- Likely question: "Did merging them change any behavior?" → No — confirmed by keeping and passing the exact same unit tests, rewritten to call the shared building-block methods (`validateResumeFile`, `storeResumeFile`, `resolveContact`, `findOrCreateCandidate`, `saveResumeForCandidate`, `ensureApplication`) in the same sequence `processOneResume` uses.

**Concept: AI screening cost control**
- Where: `service/ScreeningService.java`, `config/CacheConfig.java`
- How: DB check before AI call, plus a cache layer on top, plus screening only ever triggered by an explicit user action (never by upload or by viewing a list).
- What to say: "There are three separate layers preventing an accidental duplicate paid API call: the explicit-trigger-only design, the cache, and the DB check underneath the cache."
- Likely question: "What if two requests race to screen the same candidate/JD pair at the same time?" → **This cannot be determined confidently from the code** — there's no visible locking around the check-then-call-then-persist sequence in `runScreeningAndPersist`, so a genuine race could plausibly produce two `ScreeningResult` rows for the same pair. Worth naming as a possible edge case if pressed, rather than claiming it's handled.

**Concept: Categorization thresholds**
- Where: `service/RankingService.java`, `config/RecruitmentProperties.java`
- How: two externalized config values drive SELECTED vs. REJECTED vs. OTHER_JOB_MATCH.
- What to say: "Nothing about the business rule is hardcoded — both numbers are configuration."

---

## 19. Cheat sheet (glance at this right before walking in)

- **One upload flow.** `BulkUploadController` → `BulkUploadService` → `BulkScreeningWorkerPool`. A single resume is a batch of one. No separate single-upload endpoint exists anymore.
- **Upload never screens.** Screening is only ever triggered by the Screen button, Screen All, or (implicitly, for an already-screened candidate) the other-job-match check.
- **202, not 200, on upload.** The batch is queued, not done; frontend polls `GET /api/screenings/{batchId}`.
- **Two thread pools, one reason each.** Worker pool = does the work, bounded/backpressured. Coordinator pool = just awaits a latch, off the HTTP thread.
- **`CountDownLatch` + `finally`.** Progress update, then countdown, always — one bad resume can't hang the batch or take others down.
- **`@PreAuthorize` = role + resource ownership**, the latter via `ResourceOwnershipService`, a few small `existsBy...` calls.
- **`AccessDeniedException` must be rethrown**, not swallowed by the generic handler — that was a real bug I found and fixed (was silently becoming a 500).
- **Cache + DB check, in that order**, is what actually prevents duplicate paid AI calls — not the cache alone.
- **`runScreeningAndPersist` has no `@Transactional`** on purpose — self-invocation bypasses Spring AOP entirely.
- **`@Audited`** for fixed-action events (via AOP, `AfterReturning`); manual `AuditService.record(...)` when the action depends on runtime data (decisions, batch lifecycle, bulk-email summaries).
- **The AI never decides anything** — `RecruiterDecision` is the only thing that's authoritative, and it's always an explicit human action.
- **Frontend = Thymeleaf shells + one shared `app.js`**, no React, no build step, JWT lives in `localStorage`, every page bootstraps itself via `api`/`apiJson` calls on load.
- **Known, honestly-stated gaps** (say these plainly if asked, don't dodge): no token revocation/refresh; no visible max-files-per-batch limit; no visible race protection on concurrent screening of the exact same candidate/JD pair; no visible prompt-injection defense beyond length truncation; no crash-recovery for an in-flight batch.

---

*This script reflects the codebase as of the single/bulk upload merge completed earlier in this session. If any file has changed since, re-verify before presenting — especially `CandidateController.java` and `CandidateService.java`, which were directly edited during that merge.*
