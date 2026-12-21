# e-Reach decision log

Every decision made since PRD version 1.6 (27/10/2026), plus the earlier ones that were later reversed. Each entry gives the date, the decision, the reason and where to see it in the code or the documents. When a decision is replaced, the old entry stays and is marked **Replaced by**, so the history is never lost.

How to use this log:
- The code and its tests are the final word on what is built. This log records what was decided, including things not built yet.
- When this log and a document disagree, this log is newer. Fix the document in the same change.
- When the log and the code disagree on something already built, stop and ask; do not pick one.
- Add an entry whenever a decision is made. Never edit an old entry's decision; replace it with a new entry.

Status words: **Decided** (agreed, may not be built yet), **Decided, pending counsel review** (agreed, but a legal adviser must confirm it before it is enabled for real patients), **Built** (in the code), **Deferred** (agreed to wait), **Replaced** (no longer holds), **Open** (not decided).

---

## Documents and process

### D-001 · 01/11/2026 · The repository is the original copy of every document · Decided
The Markdown files in `docs/` are the originals from now on. The earlier shared copies (PRD, Batch 2, Test Cases, Setup Guide) stayed as they were on 27/10/2026 and are no longer updated.
**Why:** the code changes in the repository, and git keeps the history; two editable copies would drift.

### D-002 · 31/10/2026 · Build order for the next features · Replaced by D-044
The order is in `docs/pending-features.md`: platform operator setup, sign-in, facility setup, invitations, accepting an invitation, facility switching, staff management, session safety, then patients.
**Why:** each flow needs a signed-in person from the one before it.

### D-042 · 19/12/2026 · The MVP comes first; the challenge work and the hub redesign are dropped from current scope · Decided; its build order replaced by D-044
- The Abu Dhabi challenge work (the colorectal screening demo and the screening-to-care loop) is not part of e-Reach for now.
- The hub redesign written for it (`docs/redesign/architecture-review-2026-11-11.md`) is not a plan to build from. That covers the exchange hub, its new modules, the exchange standards and the AI layer.
- The scope is the MVP of PRD section 3: the outpatient journey from registration to payment or claim, working with no internet. The build order of D-002 stands.
- D-040 and the hub rows of D-041 wait until exchange between facilities is taken up again. D-038 and D-039 stand, because treatment and retention apply to the MVP; only their hub parts wait.
**Why:** the redesign was shaped by a competition deadline, and the foundation and PRD section 3 leave exchange and AI out of the MVP.
**Replaces in part:** D-038, D-040 and D-041, as above.

### D-043 · 19/12/2026 · Off-site backups stay in the MVP · Decided
Continuous backup to the second disk, with an encrypted copy sent to the central platform when the internet is up, stays in the first release exactly as PRD F15 and section 12 describe it. The central platform keeps its ADR-002 role: backups, audit seals and releases, with no live clinical copy.
**Why:** each hospital has one server, so without an off-site copy a fire, theft or disk failure could lose every record.
**Replaces in part:** D-041, which deferred backups until after the first release. The facility still controls its backups, and the platform operator is a processor for them.
**See:** PRD F15, ADR-002, ADR-015.

### D-044 · 19/12/2026 · A shorter build order, to reach the first patient sooner · Decided; clinics moved after invitations by D-049
Numbers in brackets are items in `docs/pending-features.md`.
1. Finish sign-in: fix the backoff, whose later delays cannot be reached, and add sign-out (7).
2. Create a hospital and its clinics (9, 10), after the reusable hospital number prefix of D-018 is fixed.
3. Invite staff by joining code, accept the invitation, and choose a facility (14, 15, 17 to 19).
4. Record basic audit events (30).
5. Set prices, then find and register patients, and open a visit (34 to 37, 41).

Later, but before a real hospital uses e-Reach: email and passkey MFA (the authenticator app works now), the network search for a server (D-033), the PIN lock (26 to 29), audit search and sealing (31 to 33), and the remaining hospital and staff management (8, 11 to 13, 16, 20 to 25). Items 38 onwards otherwise keep their order.

The corrected backoff figures and the new prefix rule are not decided here; each gets its own entry.
**Why:** the old order put 33 items before the first patient item, so nothing a hospital could try would exist for a long time.
**Replaces:** D-002.

### D-049 · 20/12/2026 · Clinics are added after staff invitations, by the facility admin · Built
Step 3 of D-044 (14, 15, 17 to 19) comes before clinics (10). The facility admin then adds the clinics of the facility they are working in.
**Why:** the facility of a request comes from the signed-in person's membership, never from the request (PRD F1). A platform operator has no membership, so letting them add clinics first would need an exception to that rule.
**Replaces in part:** step 2 of D-044, and item 10 of `docs/pending-features.md`, which also let the operator add clinics.

---

## Shared module and errors

### D-003 · 01/11/2026 · `shared` may use Spring and JPA · Built
`shared` holds what both servers (or several modules) need, whatever its dependencies: typed IDs, `Money`, `SystemActors`, `BaseEntity`, the ID converters and the error module.
**Replaces:** PRD 1.5 and ARCHITECTURE.md rule 14, which said `shared` is plain Java with only `uuid-creator`.
**Why:** if something is shared, it belongs in `shared`.
**See:** `server/shared/pom.xml`, `ng.ereach.shared.entities.BaseEntity`.

### D-004 · 01/11/2026 · The error module follows RFC 9457 and lives in `shared` · Built
- Every error is `application/problem+json` with `type`, `title`, `status`, `detail`, `instance`, and the extension `code` (PRD section 10).
- `type` is `https://ereach.ng/problems/<code in kebab case>`.
- `instance` is `urn:uuid:<new UUIDv7>`, written to the log with the error.
- Errors Spring raises itself keep `type: about:blank`, take the HTTP status phrase as `title`, and get the code `HTTP_<status>`.
- Several invalid fields go in one `VALIDATION_FAILED` problem with an `errors` list of field and message, never the rejected value.
- Extension names must start with a letter, use letters, digits and underscores, be at least 3 characters, and not reuse a standard name.
- `shared` holds `ProblemType`, `CommonProblem`, `EReachException`, `RecordNotFoundException`, `EReachProblems` and the Spring handler, registered by auto-configuration. Each module holds its own `ProblemType` enum and exceptions (for example `iam.errors.IamProblem`). `iam` also handles Spring Security's exceptions, because `shared` does not depend on Spring Security.
**Replaces:** the 27/10/2026 suggestion of `urn:ereach:problem:...` type URIs, the draft in `platform/errors`, and PRD 1.5's "the error handler lives in facility-server".
**See:** `ng.ereach.shared.errors`, `ng.ereach.shared.config.ErrorHandlingAutoConfiguration`, `iam.internal.IAMSecurityExceptionHandler`.

### D-005 · 01/11/2026 · HTTP status codes for conditions and idempotency · Built (codes), Decided (use)
- A failed `If-Match` is 412 `STALE_RECORD` (RFC 9110, section 13.1.1). A missing required `If-Match` is 428 `PRECONDITION_REQUIRED` (RFC 6585).
- Idempotency (ER-005), following the IETF Idempotency-Key draft: missing key 400, key reused with a different body 422, first request still running 409.
**Replaces:** older notes that said 409 for a stale row version.
**See:** `ng.ereach.shared.errors.CommonProblem`.

### D-048 · 20/12/2026 · How safe retries work, and who may create a hospital for now · Built
- `idempotency_record.facility_id` may be empty, because creating a hospital happens before one exists. Its row-level security shows a row only to the same user in the same facility, or in no facility, so nobody sees another person's stored answers.
- The filter covers every `POST` and `PATCH` under `/api/v1` except `/auth` and `/setup`. Nobody is signed in there yet, and their answers can hold secrets that must not be stored.
- Only a successful answer is stored. A refused request leaves nothing behind, so the same key can be sent again with a corrected body.
- A second request with the same key waits up to 10 seconds for the first one, then answers 409 `IDEMPOTENCY_REQUEST_IN_PROGRESS` (D-005).
- The request is compared by the SHA-256 of its method, path and body as sent, not of a canonical body. A retry sends the same bytes.
- Each write first deletes that user's own expired rows. The nightly clean-up of everyone else's waits for the scheduled jobs of F15.
- `/api/v1/platform/**` needs a finished sign-in and an active account with the platform operator flag, read from the database on every request. This simple check stands in for the policy engine (ER-008) until staff invitations, and then moves into it.
- The audit event for creating a hospital waits for step 4 of D-044 (ER-009).
- Every `@BeforeEach` that empties tables now truncates `idempotency_record` too, because it references `facility` and `user_account` (adds to D-017 and D-030).
**Why:** the planned table needed a facility on every row, which made the first hospital impossible to create safely. The full policy engine is large, and this step needs only one yes or no.
**Replaces in part:** ADR-010 (the canonical body and the nightly job), and the `idempotency_record` table in the schema document.
**See:** V7, `IdempotentWriteFilter`, `PlatformOperatorCheck`, TC-005-01 to TC-005-08, TC-006-63 to TC-006-68.

---

## Reference data and settings

### D-006 · 27/10/2026 · States and LGAs come from one repeatable migration · Built
- State codes are ISO 3166-2:NG without `NG-` (for example `LA`, `FC`, `NA`).
- An LGA code is the state code, a hyphen and a two-digit number in alphabetical order of name (`LA-01` is Agege).
- Codes never change once released; a new LGA takes the next free number; rows are never deleted.
- Source: the naijR package's copy of the Wikipedia list, with "Nassarawa", "Fufure" and "Kumi" corrected. 37 states, 774 LGAs.
**See:** `R__states_and_LGAs.sql`.

### D-007 · 27/10/2026 · Two setting defaults corrected to match PRD F1 · Built
`gate.consultation_requires_payment` defaults to false and `lab.verification_required` to true.
**See:** `FacilitySettingKey`.

---

## Accounts, joining and the desktop app

### D-008 · 28/10/2026 · The first platform operator is created during installation · Decided
The installer (a screen or the command line) asks for the operator's name, username, password and PIN and sets up MFA, running as the INSTALLER system actor. It works only when no operator exists yet. Further operators are added by an existing operator. On a new PC an operator simply installs the app and signs in, because accounts live on the server. The installer never asks for facility data.
**Replaces:** PRD F1, where creating a facility also created the first `facility_admin` with a one-time password shown to the operator.

### D-009 · 01/11/2026 · Being a platform operator is a flag on the account · Built (schema)
`user_account.is_platform_operator boolean NOT NULL DEFAULT false`; a system account can never have it; `platform_operator` leaves the `role_assignment.role_code` list.
**Why:** the role belongs to the whole server, not to a facility, and a membership needs a facility. An operator with no membership has no `app.facility_id`, so row-level security already hides all patient data from them.
**Replaces:** `platform_operator` as a facility role assignment.

### D-010 · 28/10/2026 · Staff join a facility by invitation · Decided
The operator or a facility admin invites a person with roles, department, dates and, for clinicians, licence details. The invitation is a single-use, expiring joining code, also sent by email when the internet is up; the email link opens the installed app. The invited person chooses a username and password, sets a PIN and, for admin roles, sets up MFA. Someone who already has an account on the same server joins from the facility switcher with a code and their PIN. The first `facility_admin` of a new facility is invited this way.
**Replaces:** the one-time password shown on screen (PRD F1 step 2, F2 step 3).
**Not yet designed:** the invitation table and endpoints (ER-007).

### D-050 · 20/12/2026 · What a joining code is, who may invite, and what waits · Built
- A joining code is the server's address, a slash and 16 random characters, such as `ereach.local/K7QF-9M2X-TR4H-W8NC`. The characters are digits and capital letters without I, L, O and U, so none is mistaken for another on paper. They hold 80 random bits. The address comes from the setting `ereach.server.address` (`EREACH_SERVER_ADDRESS`), which defaults to `ereach.local`.
- The database keeps only the SHA-256 of the 16 characters. The code is shown once, to the person who invites.
- A code lasts 7 days and works once. A mistake such as a taken username does not use it up.
- The platform operator invites only a facility's first `facility_admin`, and names the facility in the address, because an operator belongs to none. This is the only request that does. While the facility has a current facility admin, it is refused with 409 `FACILITY_HAS_ADMIN`; if the last one has left or is suspended, the operator can invite again, or nobody could.
- Everyone else is invited by the facility admin, for the facility they are working in.
- A new invitation replaces the unused one: for the operator, any unused invitation of that facility.
- Accepting makes the account, the membership and its roles together, and the new person is the author of those rows. An unknown, replaced, expired or used code gets one answer, 422 `JOINING_CODE_INVALID`. A code for an email that already has an account gets 409 `ACCOUNT_EXISTS`, which only the holder of a working code can see (D-025).
- Invitations are outside the safe retries of D-048, because a stored answer would hold the code. A retry is harmless: it makes a new code and cancels the one before it.
- The code is not emailed yet. Email arrives with email MFA, before a real hospital uses e-Reach.
- Every `@BeforeEach` that empties tables now truncates `invitation` too (adds to D-017 and D-030).
- The first part of the policy engine (ER-008) reads the YAML policies and answers whether a role may do an action. Turning policies into SQL conditions waits for patient search, the first list that needs it.
**Why:** the inviter hands the code over on paper or by phone, so it must be short enough to type and too long to guess.
**Replaces in part:** D-010, which let the operator invite anyone, and the plan in D-048 to build the whole policy engine at this step. This answers Q-6.
**See:** V8, `InvitationService`, `JoiningCodes`, TC-007-109 to TC-007-124.

### D-051 · 20/12/2026 · How a person chooses the facility they work in · Built
- `GET /auth/session` lists the facilities a person can work in now and names the chosen one. `POST /auth/select-facility` chooses or switches, and replaces the session ID. The client also calls it for a person with only one facility.
- A facility can be chosen while the membership is active, today in Nigeria is within its dates, and the facility is active. Anything else is 404 `NOT_FOUND`, so the answer never shows which facilities exist.
- The same check runs on every request inside a facility, so a membership that ends stops the very next one, with 403 `FACILITY_ACCESS_ENDED`.
- Every write inside a facility sends `X-Facility-Context` with the facility its screen was loaded under. Another facility is 409 `FACILITY_CHANGED`; a missing header is 400 `FACILITY_CONTEXT_MISSING`.
- A request that needs a facility before one is chosen is 409 `FACILITY_NOT_CHOSEN`. Paths under `/auth`, `/setup`, `/platform` and `/invitations` never run inside a facility.
- The session row is stored under the account's ID. Before this, Spring stored the principal as text, which for a username of more than 32 characters did not fit its 100-character column.
**See:** `SignedInUserFilter`, `MembershipService`, `SignedInUser`, TC-007-125 to TC-007-133.

### D-052 · 20/12/2026 · The role check, and what a staff invitation carries · Built
- Each endpoint names its action with `@RequiresPermission`, and a policy in `policies/` must allow it. The check runs after the facility is known and before the safe retries, so someone who lost a role is refused before any stored answer is read. A refusal is 403 `ACCESS_DENIED`.
- The policy vocabulary is only `subject.roles.any` for now. An unknown key, an unknown role, or a policy with no condition stops the server from starting. Purpose, care relationships and SQL conditions arrive with the first clinical reads and lists.
- `platform_operator` is a role to the policies only outside a facility, and facility roles count only inside their own. `PlatformOperatorCheck` (D-048) is gone.
- A test fails the build when an endpoint outside sign-in, set-up and accepting an invitation declares no action, or one that no policy allows.
- Recording the policy set in the database, and failing the build when a policy changes without a new version, wait for ER-009, whose audit events are what refer to them.
- The facility admin invites through `POST /facility/invitations`, with one or more roles. The clinical roles (`doctor`, `nurse`, `lab_scientist`, `pharmacist`) need a licence of the matching cadre; other roles carry none. The licensing body follows from the cadre, so nobody types it.
- Someone whose membership here has not ended is 409 `ALREADY_MEMBER`. A licence that belongs to another account is 409 `LICENCE_TAKEN`, when inviting and again when accepting.
**See:** V9, `access`, `CurrentSubject`, TC-008-01 to TC-008-05, TC-007-134 to TC-007-141.

### D-053 · 20/12/2026 · How someone with an account joins another facility · Built
- `POST /auth/join-facility` takes the joining code and the person's PIN, from a finished sign-in. It answers like `GET /auth/session`, with a new session ID. The facility chosen before stays chosen.
- The third wrong PIN ends the session and only a full sign-in gives the tries back. The count is on the account (`pin_failures`, V10), not in the session, so guesses sent together or from two sessions share it. The lock screen will use the same count. A wrong PIN is 422 `INVALID_PIN`.
- The PIN is checked before the code. The account's email must be the one that was invited; otherwise 409 `INVITATION_FOR_SOMEONE_ELSE`, so a code that is found cannot give its roles to a colleague's account. The inviter can invite the right address instead.
- If a new role needs MFA at once and the account has none, the session goes back to the `MFA_SETUP` stage and the person's other sessions end.
- A membership here that is over is marked deleted with its roles, and a new one is made, so no old role comes back. Someone who still belongs is 409 `ALREADY_MEMBER`, suspended or not.
- An account has one licence. An invitation that names another one is 409 `LICENCE_DIFFERS`.
- The request is outside the safe retries, like the rest of `/auth`. If an answer is lost, the client asks for the session again and sees the new facility.
**Why:** the maintainer approved the rule of three wrong PINs on 20/12/2026. The other rules were chosen while building, and are the maintainer's to change.
**Completes:** D-010 and D-050.
**See:** `PinCheck`, `InvitationService.joinWithAccount`, V10, TC-007-142 to TC-007-151.

### D-054 · 20/12/2026 · How clinics are added and listed · Built
- The facility admin adds a clinic with `POST /facility/clinics`: a code and a name. Every role of the facility may list them with `GET /facility/clinics`, because front-desk and clinical screens need the list.
- A code already in use at that facility is 409 `CLINIC_CODE_TAKEN`. The database index decides, so two requests at the same moment cannot both succeed.
- The list is sorted by name and holds every clinic, with its status. `nextCursor` is always null, because a facility has few clinics; the shape is the one of every list (PRD section 10).
- A clinic cannot be renamed or turned off until item 11. Turning one off depends on visits, which do not exist yet. Approved by the maintainer on 20/12/2026.
**See:** `ClinicService`, TC-006-69 to TC-006-74.

### D-055 · 20/12/2026 · What the audit trail records, and how · Built
- Every change, every refusal of access to a signed-in person and every sign-in leaves an event. A read is recorded only when it shows patient data, so none is yet.
- The event of a change is saved with the change or not at all. A refusal is saved in a transaction of its own. A repeated request, a request with no session, and an attempt during a sign-in delay leave none, because nothing happened or nothing was checked. Neither does a request that is only out of order: before the sign-in is finished, before a facility is chosen, or from a screen loaded under another facility.
- The database fills in the facility and the person from the transaction, and refuses a row that names another. A facility reads only its own events. Events outside any facility, such as sign-ins, have no facility.
- `sign_in_id` joins the events of one sign-in. It is a random ID, not the session ID as PRD F4 first said, because a reader of the trail could take over a live session with that.
- A password accepted before the code step is an event of its own, because someone who stops there may have stolen it. A failed sign-in is written by a new system actor, `SIGN_IN`, and names the account only when the username exists. What was typed is never stored, because people sometimes type their password as the username.
- `details` holds only the keys of `AuditDetail`: role codes, the reason for a refusal (a problem code) and the MFA method. The last two are new to the ADR-009 list.
- The policies are kept in `policy_set` under the SHA-256 of their files, and each event names the version it was decided under. `policies.lock` in the tests fails the build when a policy changes without a new version. Line endings do not count. Both were left over from D-052.
- `purpose`, `person_id` and `break_glass` are added with the first patient records that need them. Approved by the maintainer on 20/12/2026.

**Left for later:** sealing events that have no facility (item 32), who may read them (item 31), and the facility admin alerts (D-037).

**See:** V11, the `audit` module, TC-009-01 to TC-009-14.

### D-011 · 28/10/2026 · The client is an installed desktop application · Decided
The SvelteKit UI ships as an installed program with its own installer, running in a borderless window. The wrapper (Tauri, Electron or another) is the developer's choice. For WebAuthn, the window that handles sign-in and MFA must load the facility server's HTTPS address, because a bundled `file://`, `app://` or `tauri.localhost` origin can never match the facility's relying party ID.
**Replaces:** PRD section 7, a PWA installed from Chrome.

### D-012 · 27/10/2026 · Clinician licences are checked in the database · Built
`practitioner_profile` requires a licence body and number, pairs each cadre with its body (doctor with MDCN, nurse and midwife with NMCN, pharmacist and pharmacy technician with PCN, laboratory scientist and technician with MLSCN), and no licence can be held twice.
**See:** V3, `ck_practitioner_profile_body`, `ux_practitioner_profile_licence`.

---

## MFA

### D-013 · 01/11/2026 · Three MFA methods: authenticator app, email code, passkey · Built (schema)
- One `mfa_method` row per method per user; a user may have several. `confirmed_at` is NULL until setup finishes.
- `mfa_required_by` (the 30-day clinician deadline) is on `user_account`, because it is about the person, not a method.
- Email codes need the internet. The rule that everything works offline is relaxed for email: users are told an action needs the internet, and email is allowed.
**Replaces:** B2-13 / PRD F2, which allowed only an authenticator app or a facility hardware key.
**See:** V3, `mfa_method`.

### D-014 · 01/11/2026 · Authenticator app (TOTP) details · Built
SHA-1, 6 digits, 30-second steps, as every common app supports; one step of drift either way; a code from an already used step is refused (`mfa_method.last_used_step`). The 20-byte secret is encrypted with AES-256-GCM using a key from the environment (`EREACH_MFA_ENCRYPTION_KEY`), never hashed, and never logged. The provisioning URI follows Google's Key Uri Format, which is a convention, not an IETF standard.
**See:** `AuthenticatorSecretGenerator`, `MfaSecretCipher`, `MFAService`.

### D-015 · 01/11/2026 · Email codes and WebAuthn challenges share one table · Built (schema)
`mfa_challenge` holds each email code (as an HMAC with a server key, never the code) and each WebAuthn challenge (with the options sent to the client). Rows are short-lived; old ones may be deleted.
**Suggested rules for email codes, not yet built:** six digits, about 10 minutes, five tries, at most one code a minute, a new code consumes the old one.

### D-016 · 01/11/2026 · Passkeys are facility-issued, device-bound security keys · Built (schema)
- WebAuthn with roaming security keys, not Windows Hello: on shared ward PCs, Windows Hello would prove the Windows login, not the clinician.
- A key that can be synced is refused: the BE and BS flags must be false (the database checks this too), attestation is required, and its AAGUID must be on the facility's list of models.
- User verification is required (the key's PIN); credentials are non-discoverable.
- The relying party ID is the facility server's hostname. It must be chosen before the first key is enrolled and never changed, because changing it breaks every key. It must be a name, not an IP address, served over HTTPS with a certificate the PCs trust.
- Each key is a row in `user_security_key`; the `mfa_method` row of type `passkey` is confirmed when the first key is registered.
**Suggested, not decided:** Yubico's `java-webauthn-server` rather than Spring Security's passkey support.
**See:** V3, `user_security_key`.

---

## Data model and mapping

### D-018 · 01/11/2026 · A facility's prefix and national code are unique among live facilities only · Built; the prefix part replaced by D-047
`ux_facility_prefix` and `ux_facility_nhfr_code` are partial indexes `WHERE deleted_at IS NULL`, like every other uniqueness rule on an editable table (PRD section 8, rule 7). A soft-deleted facility no longer holds its hospital number prefix or national facility code.
**Replaces:** the full unique indexes in the first V2.
**See:** V2, `PlatformSchemaRulesTests` (TC-006-20, TC-006-21).

### D-047 · 19/12/2026 · A hospital number prefix is never reused · Built
Once a facility has held a hospital number prefix, no other facility can take it, even after the first is soft-deleted. Migration V6 replaces the partial index `ux_facility_prefix` with one over every row. The national facility code keeps the rule of D-018.
**Why:** hospital numbers start with the prefix and are never reused (PRD F6). If a new facility took a deleted facility's prefix, two patients could hold the same hospital number. The cost is that a prefix entered by mistake is used up.
**Replaces in part:** D-018.
**See:** V6, `PlatformSchemaRulesTests` (TC-006-62).

### D-019 · 01/11/2026 · Typed IDs are mapped as primary keys through a Hibernate JavaType · Built
Hibernate 7 refuses an `AttributeConverter` on an `@Id`. A primary key is mapped as `@Id @JavaType(FacilityIdJavaType.class) @JdbcTypeCode(SqlTypes.UUID)`. `TypedIdJavaType` in `shared` holds the shared logic, and each typed ID has a small subclass: `FacilityIdJavaType` and `UserIdJavaType` in `shared`, `ClinicIdJavaType` in `platform`. A typed ID in any other attribute keeps its `AttributeConverter`, named with an explicit `@Convert`, because entity scanning does not reach `ng.ereach.shared`, so `autoApply` on the `shared` converters has no effect.
**See:** `ng.ereach.shared.converters.TypedIdJavaType`, `Facility`, `Clinic`, `UserAccount`.

### D-020 · 01/11/2026 · Entities refer to their facility by ID, not by association · Built
`Clinic` and `FacilitySetting` hold `FacilityId facilityId` on the `facility_id` column instead of a `@ManyToOne` to `Facility`. Hibernate 7 cannot load a to-one association lazily when the target entity has `@SoftDelete`, and an eager one would load the facility row with every clinic and setting.
**See:** `Clinic`, `FacilitySetting`.

### D-021 · 01/11/2026 · Usernames are stored as typed and unique ignoring case · Built (schema)
A username belongs to its user, so it is kept exactly as they typed it: 3 to 40 letters (either case), digits, dots, underscores or hyphens. Uniqueness ignores case (`ux_user_account_username` is on `lower(username)`), so two accounts can never differ only by case and look the same on screen or in the audit trail.
**Replaces:** PRD F2's "stored lower-case" and V3's lower-case-only check.
**Still to build:** sign-in and the sign-in throttle must compare usernames ignoring case too, or a changed capital would get round the backoff (ADR-007).
**See:** V3, `UserAccountSchemaRulesTests` (TC-007-27, TC-007-62).

### D-022 · 01/11/2026 · Every person account has an email address · Built (schema)
Email is required for every person, the platform operator included, because an organisation's software needs it for invitations, email codes and notices, even when the server is offline most of the time. It is stored in lower case and belongs to one live account. Phone stays optional. System accounts never have one.
**Replaces:** PRD F2 step 1, "full name, email or phone", and D-008's list of what the installer asks for, which had no email.
**See:** V3 (`ck_user_account_person_email`, `ux_user_account_email`), TC-007-63, TC-007-64.

### D-023 · 01/11/2026 · Nobody gets a temporary password · Built (schema)
The first operator types their own password at the installer, and invited staff choose theirs when they accept (D-010), so no password is ever made for someone else and handed over on paper or by phone. `must_change_password` defaults to false and is set to true only when an admin forces a reset after a suspected leak, in line with NIST SP 800-63B (force a change on evidence of compromise, not by routine). This answers Q-8.
**Replaces:** V3's default of true and its "one-time password" comment.
**See:** V3, `UserAccount`.

### D-024 · 01/11/2026 · The installer step is finished only when the operator's MFA is confirmed · Decided
Until the new operator confirms their first MFA code, the step is not finished: running it again soft-deletes the unconfirmed operator account (and its pending MFA method) and creates the new one. Once a confirmed operator exists, the step is closed for good.
**Why:** an installer who closes the window before scanning the QR code would otherwise leave an operator nobody can sign in as, and the step would refuse to run again.
**See:** TC-007-45.

### D-025 · 01/11/2026 · What an account screen may reveal · Decided
- Sign-in never says whether the username or the password was wrong (PRD F2, one general error).
- Choosing a username is different: the person must learn that it is taken, or they cannot choose another. Those screens are reachable only with the installer's setup code (D-029) or a valid joining code (D-010), so the answer goes only to someone already allowed in. The problem is 409 `USERNAME_TAKEN`, with the detail "That username is not available. Choose another." and never the value typed.
- An invitation to an email that already has an account on the server does not fail: the person is sent to join from the facility switcher (D-010). Only the admin who invites may see that the address already has an account; an anonymous screen never confirms that an email exists.
**See:** TC-007-41.

### D-026 · 01/11/2026 · The installer offers all three MFA methods · Decided
The operator chooses an authenticator app, an email code or a passkey, like every other user. Each method is a separate handler that `MFAService` selects by type, so email and passkeys plug in when they are built without changing the flow. Until then the screen shows them disabled, and the server refuses a request for one with 501 `MFA_METHOD_NOT_AVAILABLE`; an unknown method stays 400 `MFA_METHOD_NOT_SUPPORTED`.
**See:** TC-007-56.

### D-027 · 01/11/2026 · QR codes are drawn with ZXing · Decided
The server draws the authenticator QR code itself (transcript of 01/11/2026) as a PNG, sent as a `data:image/png;base64,` image in `MfaResponse.qrCodeImage`, using `com.google.zxing:core` 3.5.3 (Apache 2.0, no dependencies of its own). The tests decode the same PNG with ZXing to check the provisioning URI inside it. ZXing is understood to be in maintenance mode, taking bug fixes only, which is enough for drawing a QR code; this was not checked against the project's current statement.
**See:** `facility-server/pom.xml`, TC-007-47.

### D-028 · 01/11/2026 · Every staff role needs MFA; elevated roles need it at once · Decided
- At once (`mfa_required_by` is the moment the account is made or the role is given): platform operators, `facility_admin` and `data_protection_lead`, because they control access and the audit trail.
- Within 30 days of getting the role: every other role, including `records_officer`, `cashier`, `accounts_officer`, `insurance_officer` and `medical_director`.
- `mfa_required_by` belongs to the person while roles belong to memberships, so it is the earliest deadline any of their roles sets, and gaining an elevated role moves it to that moment unless MFA is already confirmed.
- Before the deadline a user without MFA has no MFA way past a sign-in backoff (PRD F2). From the deadline, sign-in cannot finish until they set MFA up.
This answers Q-1.
**Replaces:** PRD F2 and ADR-007, which required MFA only for clinical and admin roles.

### D-029 · 01/11/2026 · The installer step is a first-run screen behind a one-time setup code · Replaced in part
**Replaced in part by:** D-031, which drops the setup code and replaces "first-run screen" with the start screen's "set up a new facility server" path. The three endpoints, their answers and `no-store` still hold.
The desktop app shows a first-run screen that calls setup endpoints under `/api/v1/setup/`. They answer only while no confirmed platform operator exists, and only to a request carrying the setup code in `X-Setup-Code`. The installer makes the code (at least 128 random bits), shows it on the server's own screen and gives it to the server as the environment variable `EREACH_SETUP_CODE` (`ereach.setup.code`), never in the repository or a log. Without that setting the setup endpoints do not exist (404). Setup answers carry `Cache-Control: no-store`, because they hold the secret.
- `POST /api/v1/setup/platform-operator`: full name, username, email, optional phone, password and PIN; 201 with the account and no secrets.
- `POST /api/v1/setup/platform-operator/mfa`: the method; 200 `MfaResponse`.
- `POST /api/v1/setup/platform-operator/mfa/confirm`: the method and the code; 200 `MfaResponse` `CONFIRMED`, which finishes the step (D-024).

A missing or wrong setup code is 403 `ACCESS_DENIED`; once a confirmed operator exists every setup endpoint answers 404. Time comes from the application's `Clock` bean, so tests can fix it.
**Why:** the user needs a screen to scan the QR code, and the developer reuses the API, `MfaResponse` and problem shape that sign-in will use. The setup code stops anyone else on the hospital network from claiming the operator account before the installer does, the way Jenkins protects its first admin.
**Replaces:** D-008's "a screen or the command line".
**See:** TC-007-34 to TC-007-61, TC-007-65 to TC-007-67.

### D-031 · 01/11/2026 · The start screen offers signing in or setting up a new server; there is no setup code · Decided
- The desktop app's start screen has two paths. **Sign in** to a facility server the person already belongs to, which is what every PC does every day. **Set up a new facility server**, used once per server: it creates the first platform operator, and it works only while that server has no confirmed operator; afterwards it is closed on that server for good (D-024). Installing the app on another PC never creates an operator.
- There is no other way to create an account. Everyone else is invited, accepts the invitation and then signs in (D-010).
- The one-time setup code of D-029 is dropped. It guarded only the minutes between the server starting and the operator confirming MFA. A stranger who claimed the server first would be noticed at once, because the installer's own attempt is refused, and the server holds no data yet, so it is reset and set up again.
- The setup endpoints stay as D-029 describes them, without `X-Setup-Code`: 404 once a confirmed operator exists, `Cache-Control: no-store` on every answer.
- D-025 still holds: the username screen of the setup path is reachable only on a server with no operator, and the others only with a valid joining code.
**Replaces:** the setup code of D-029 (`X-Setup-Code`, `EREACH_SETUP_CODE`, the 403 for a missing or wrong code, the 404 when no code is configured) and its "first-run screen" wording.
**See:** TC-007-34 to TC-007-61.

### D-032 · 01/11/2026 · The joining code carries the facility server's address · Decided
An invitation's joining code, and the link in its email, carry the facility server's address as well as the secret, so a newly installed app learns which server to connect to by accepting the invitation. Nobody types or searches for an address to join. The code's format, length and expiry are still open (Q-6).
**See:** D-010, PRD F2 step 3.

### D-033 · 01/11/2026 · Setting up finds the new server by its typed address · Decided
When someone chooses "set up a new facility server" there is no invitation yet, so no code can carry the address (D-032). They type the server's address on the start screen, because whoever installs the server knows where it is. If they cannot, the app offers a search of the hospital network that lists the servers whose name contains "ereach", such as `ereach.local` (the hostname F15 assumes) or `ereach.<something>`, and they pick theirs. How the app searches is not decided yet. This answers Q-9.
**See:** D-031, PRD F1.

### D-034 · 01/11/2026 · Services are interfaces with package-private implementations, and there is no base CRUD service · Built
- Each service is an interface in its module's `services` package (for example `iam.services.PlatformSetupService`), implemented by a package-private class beside it (`PlatformSetupServiceImpl`), so controllers and other modules can only depend on the interface.
- There is no base service with generic create, read, update and delete, and no generic entity, request and response types. Insert-only records (charges, payments, audit events) must never be updated or deleted, signed clinical records are amended rather than edited, editable records are soft-deleted, and every read of patient data goes through the policy engine (PRD section 8, rules 7, 10 and 13), so a generic CRUD base would mostly hold methods that must be forbidden. Services name their domain actions instead, and each returns the response types it needs. If the same operations repeat across several modules later, they can become a shared helper then.
**See:** `iam.services`.

### D-035 · 10/11/2026 · Password sign-in backoff uses five username/IP failures · Built; window and refusal after five failures replaced by D-045
Password sign-in keeps a global throttle row per normalized username and client IP. The first failed attempt blocks password-only retries for 15 seconds; the next four allowed failures use 30, 60, 120 and 240 seconds. After five failures every attempt is rejected with the same generic invalid-credentials problem, even one with the right password, until the window starts over. A finished sign-in removes the row, the state resets after 60 seconds from the first failure, and no account is locked or suspended.
**Why:** a delay per username and PC slows guessing without allowing one PC to lock a user out everywhere. The global table is pre-authentication infrastructure, so it has no facility, RLS, authorship, soft-delete or `FacilityContext` behavior.
**See:** `sign_in_throttle`, `AuthService`, `PlatformOperatorSetupTests.SignIn`, TC-007-68 to TC-007-75 and TC-007-92.

### D-036 · 10/11/2026 · Sign-in runs in stages, and MFA is set up after signing in · Built; the figures of its password-plus-code limit replaced by D-045
- A right password moves the server session to one of three stages, each a granted authority: `MFA_CODE` when the account has a confirmed MFA method, `MFA_SETUP` when it has none and its `mfa_required_by` has passed, and `SIGNED_IN` otherwise. A session at `MFA_CODE` may only send the code; one at `MFA_SETUP` may only set up and confirm MFA; everything else needs `SIGNED_IN`. Every move to a higher stage gets a new session ID (PRD F2).
- Endpoints: `POST /api/v1/auth/sign-in` answers 200 with `next` (the stage), the confirmed `methods`, and `mfaRequiredBy` while MFA is not set up. `POST /api/v1/auth/mfa` sends the code. `POST /api/v1/auth/mfa/setup` and `/mfa/confirm` act on the session's own account, at `MFA_SETUP` or `SIGNED_IN`, and run as that account. `POST /api/v1/auth/sign-in/mfa` takes the password and the code together (item 6). `GET /api/v1/auth/session` answers the username and stage. `GET /api/v1/auth/csrf` sets the CSRF cookie. No session is 401 `AUTHENTICATION_REQUIRED`; the wrong stage is 403 `ACCESS_DENIED`.
- A wrong or used code after a right password counts as a failure in the password backoff of D-035, with the same generic 401 `INVALID_CREDENTIALS`; when the backoff refuses, the session ends and the password is needed again. A right password alone does not clear the backoff row; only a finished sign-in does.
- The password plus the code together works whether or not the password backoff is running, and has its own limit with the same figures as D-035 (15, 30, 60, 120 and 240 seconds, five failures, a 60-second window), kept in `mfa_failed_count`, `mfa_first_failed_at` (added by V5) and `mfa_blocked_until`. After five failures every attempt is refused until the window starts over. Every failure, including an account with no confirmed method, is the generic 401.
- The first platform operator sets up MFA this way too: after creating the account they sign in, reach `MFA_SETUP` because their deadline is the moment they were made (D-028), and confirming the method closes the setup path (D-024). The setup path is now only `POST /api/v1/setup/platform-operator`, which runs as the INSTALLER.
**Why:** MFA setup without a session acted on "the unconfirmed operator" for anyone on the network; acting only on the signed-in account removes that and gives every user, the operator included, one path. Counting wrong codes in the password row needs no new figures, and a code guesser still needs the password first.
**Replaces in part:** D-029 and D-031 (the two MFA endpoints under `/api/v1/setup/platform-operator`).
**See:** `AuthService`, `IamConfiguration`, `SignInMfaTests`, TC-007-76 to TC-007-91.

### D-037 · 10/11/2026 · The sign-in alerts to the facility admin are deferred · Deferred
PRD F2 asks for two alerts to the facility admin: when someone signs in with the password plus MFA during a backoff, and when one account fails from many PCs. Both wait for ER-009 (audit events) and for a way to deliver an alert, because an alert needs a facility to address and a channel to reach the admin, and sign-in happens before a facility is chosen. Until then nothing is sent, and nothing about these events is logged beyond what is already logged, so no password, code or username list reaches the logs. `ix_sign_in_throttle_username` already supports the "many PCs" query.
**See:** PRD F2, `AuthServiceImpl.signInWithMfa`.

### D-045 · 19/12/2026 · The sign-in backoff resets after 15 quiet minutes, not 60 seconds from the first failure · Built
This applies to both limits: password failures (D-035) and the password plus the code together (D-036). Each keeps its own count and its own delay.
- The delays stay 15, 30, 60, 120 and 240 seconds for failures one to five. From the fifth failure on, each further failure brings another 240 seconds.
- Once a delay has run out, the next attempt is checked normally. The right credentials are accepted, even after five or more failures.
- An attempt made during a delay is refused without being checked. It is not a failure, so it does not raise the count, lengthen the delay or postpone the reset.
- Both counts start over after a finished sign-in, or 15 minutes after the last failure of either kind (`last_failed_at`) for that username and PC.
- At the code step (`MFA_CODE`), a wrong code that brings the password count to five or more ends the session, so the password is needed again. Wrong passwords before it are part of that count. This replaces D-036's rule that the session ends when the backoff refuses.
- The answer stays the same generic 401 `INVALID_CREDENTIALS`, and no account is ever locked.
**Why:** the 60-second window ended before the delays did. Waiting out 15 and 30 seconds and then most of the 60-second delay already passed the window, so the count restarted, the 120 and 240 second delays were never reached, and a patient guesser had about three guesses a minute. The new rule allows about 16 an hour. The cost is that someone who fails five times waits four minutes, unless they use the password and the code together.
No migration is needed. `first_failed_at` and `mfa_first_failed_at` no longer decide anything.
**Replaces in part:** D-035 and D-036, as above.
**See:** PRD F2, `SignInThrottleService`, TC-007-73, TC-007-74, TC-007-89 and TC-007-92 to TC-007-99.

### D-046 · 19/12/2026 · Sign-in attempts run one at a time, cost the same for every username, and sign-out works at every stage · Built
- Attempts for one username and PC take a database lock for their transaction, and the limit check, the password or code check and the recorded result share that transaction. Attempts sent together are then counted one by one, and the second one meets the delay of the first.
- Sign-in always checks exactly one password hash. When the username is unknown, or belongs to a system or suspended account, it checks the hash of a password nobody has.
- `POST /api/v1/auth/sign-out` deletes the session from the server and answers 204. It works at every stage (`MFA_CODE`, `MFA_SETUP` and `SIGNED_IN`) and ends only that session.
**Why:** the check and the recorded failure were in separate transactions, so in a test ten wrong codes sent together were counted as five failures, and each had been checked. The quick answer for an unknown username showed which accounts exist, against D-025. A person who stops half way through sign-in on a shared PC must be able to leave nothing behind.
**See:** `SignInThrottleService`, `AuthServiceImpl`, `AuthController`, TC-007-100 to TC-007-107.

---

## Data governance

These four come from the research of 11/11/2026 (`docs/redesign/reports/EHR interoperability law and AI.md`, with its notes in `docs/redesign/research_notes/`). They are the maintainer's position, not legal advice, and a legal adviser must confirm them (Q-10) before they are enabled for real patients.

### D-038 · 11/11/2026 · Care, and sharing for care, need no consent; other uses do · Decided, pending counsel review
- Treatment, clinical record-keeping and disclosure to another provider for the patient's own care rely on NDPA 2023 s.30(1)(g) (medical care by a professional bound by confidentiality) and National Health Act 2014 s.27 (disclosure "as is necessary for any legitimate purpose ... in the interest of the user"). None of them needs a consent record.
- The patient is told at registration, through a privacy notice with the items of NDPA s.27(1), including the hub and other facilities as recipients. The patient may restrict sharing with other facilities and can see who accessed their record. Every disclosure records its purpose.
- Written consent (NHA s.26) is required for uses outside the patient's interest: research, analytics, marketing, and payer disclosures beyond the claim for their care.
- The `payer_claim_sharing` consent of PRD F5 stays as it is until counsel says whether submitting a claim falls under NHA s.27 or the NHIA Act 2022.
- The NDPC's GAID 2025, Art. 18(1)(b), says consent "is required" for sensitive data. The Act prevails (GAID Art. 3(2)), but an auditor may still ask, so each facility records that the patient acknowledged the notice. The acknowledgement is evidence of notice, not the lawful basis.
**Why:** a consent gate on every referral or follow-up would stall the screening-to-care loop at the step where it already fails. The Act's own text allows sharing for care. The EU's Health Data Space and Denmark use the same pattern: a right to restrict and a log the patient can see.
**Replaces in part:** the `cross_facility_sharing` consent type of PRD F5, which becomes a restriction the patient may set; its table is designed with the hub.
**See:** PRD F5 and section 15.

### D-039 · 11/11/2026 · Retention is a configurable schedule per record category · Decided, pending counsel review
- No single Nigerian statutory retention period for medical records has been found, so e-Reach never claims one. Each facility keeps a retention schedule per record category, set from legally reviewed defaults, with minimum-necessary data, legal hold, and audited secure disposal (PRD section 8, rule 7).
- Clinical records default to seven years as a facility policy. Audit, consent, financial and medico-legal records keep their own rules; audit events stay at least seven years (PRD section 15).
- Each schedule states why its records are kept: continuing care, medico-legal defence or claims. Where no law sets a period, GAID Art. 49(3) caps storage at six months after the purpose ends, so the stated purpose is what justifies the longer period.
**Why:** a fixed number in code would be a legal claim nobody has verified, and facilities differ.
**See:** PRD sections 8 and 15.

### D-040 · 11/11/2026 · A facility connects to the hub only with signed authority · Deferred by D-042
- Before a facility is connected, an authorised representative signs:
  - the platform terms;
  - a facility onboarding form naming the facility, its representatives, modules and configuration;
  - a processing agreement with the terms of NDPA s.29(2) and GAID Art. 34(2);
  - a data-sharing addendum stating what clinical data may leave the facility, to whom, for what purpose and under which consent rules;
  - a letter or board resolution naming the person empowered to sign;
  - a technical connection authorisation listing the endpoints, credentials, certificate fingerprints, scopes and data categories.
- The platform records who authorised the connection, under what authority, the approved scopes, the connection details and the consent requirements. An admin clicking "accept" is not enough.
- Disconnecting a facility, or narrowing its scopes, needs the same authority and leaves the same record.
- The processing agreement is not abbreviated "DPA", which in Nigeria reads as the Data Protection Act.
**Why:** NHA s.29(2) makes connecting a record system to another "without authority", and linking identity to clinical data without authority, offences. A click shows acceptance, but not that the person could commit the institution.

### D-041 · 11/11/2026 · Who controls which data · Decided, pending counsel review; hub rows deferred by D-042, backup deferral replaced by D-043

| Data | Controller | Platform operator's role |
| --- | --- | --- |
| Clinical record on the facility server | The facility | Software supplier only; a processor when it gives remote support |
| Summary a facility pushes to the hub | The facility that wrote it, for its content | Processor that stores it, under the network agreement |
| What a reading facility views or imports | The reading facility | None |
| Exchange-service data: patient index links, record locator, restriction register, access log, routing, screening worklist state | The platform operator | Controller of the exchange service, bound by purpose limits in the network agreement: only for the care of a patient in treatment, and every request states its purpose |
| Platform accounts | The platform operator | Controller |
| Operational telemetry | The platform operator, when it holds personal data such as user IDs or IP addresses; otherwise it is not personal data | Controller |
| Facility backup and audit seal | The facility | Processor; deferred with backups |
| Aggregated, de-identified analytics | Deferred | Needs its own lawful basis, a facility agreement and a patient opt-out before any work starts |

- A role follows who decides the purposes and means of processing, not what the contract calls it. The hub's patient index, locator, restriction register, access log and worklist run on the network's rules, not on one facility's instructions, so calling the operator a processor for them would not hold.
- What keeps clinical data from becoming a freely queryable central dataset is the purpose limits, written into the agreements and enforced by the hub, not the word "processor".
- Consequence: the operator registers with the NDPC as a health-sector controller of major importance (GAID Schedule 7), with its own DPIA, filed before go-live, and a DPO.
- Considered and not chosen: the facilities and the operator as joint controllers under one participation agreement, as in Carequality and TEFCA. It is closer to how those networks govern themselves, but every facility would have to understand and sign an agreement that divides the duties among all of them, and patients would have no single party to answer for their cross-facility rights. England's Spine (NHS England) and Abu Dhabi's Malaffi (ADHDS) each have a single operator.
- Not checked: the NDPA's own wording on joint control.
**Why:** one accountable party for the exchange service, and roles that match what each party actually decides.
**Replaces in part:** ADR-002's description of the central platform as backup storage without a live clinical copy; backups are deferred until after the first release.

---

## Tests

### D-017 · 28/10/2026 · Tests empty the V3 tables too · Decided
Every `@BeforeEach` that empties tables must include `role_assignment, facility_membership, user_security_key` before `facility`, because they reference it. `user_account` is never truncated, because that would delete the system actors; tests delete their own person accounts with `DELETE FROM user_account WHERE kind = 'person'`.

### D-030 · 01/11/2026 · Tests that make accounts also empty the MFA and profile tables · Decided
A test that creates person accounts truncates `mfa_challenge, mfa_method, practitioner_profile` as well, before deleting the person accounts, because those rows reference `user_account`.
**See:** `UserAccountSchemaRulesTests`, `PlatformOperatorSetupTests`.

---

## Open questions

| # | Question | Raised | Notes |
| --- | --- | --- | --- |
| Q-1 | Does `medical_director` require MFA? | 27/10/2026 | Answered by D-028: yes, within 30 days, like every role that is not elevated |
| Q-2 | Backoff figures: first delay, growth, ceiling | 22/10/2026 | Answered by D-035 and D-045: 15 seconds, doubling to 240 seconds, reset after 15 minutes without a failure |
| Q-3 | Allowed ranges for `session.idle_lock_minutes` and `session.max_hours` | 27/10/2026 | PRD F1 |
| Q-4 | Which desktop wrapper | 28/10/2026 | Developer's choice; WebAuthn inside its webview must be tested before relying on it |
| Q-5 | Which WebAuthn library | 01/11/2026 | See D-016 |
| Q-6 | Invitation table, code format and expiry | 28/10/2026 | Answered by D-050: a hash of 16 random characters, shown once with the server's address, for 7 days |
| Q-9 | How does the app find a new server for "set up a new facility server", before any invitation exists: a typed address, or a search of the hospital network? | 01/11/2026 | Answered by D-033: a typed address, with a search of the hospital network as a fallback |
| Q-7 | Column name for a user reference: V3 uses `user_account_id`, the planned V4 to V9 tables use `user_id` | 01/11/2026 | Pick one before V4 is written |
| Q-8 | Is `user_account.must_change_password` still needed, now that invited staff choose their own password? | 01/11/2026 | Answered by D-023: only for an admin-forced reset |
| Q-10 | Counsel review of D-038 to D-041. In particular: does submitting a claim fall under NHA s.27 or the NHIA Act, or does it need consent? Does an electronic signature satisfy NHA s.26's "in writing"? How does the NDPA treat joint control? Is the notice acknowledgement enough for an NDPC audit under GAID Art. 18(1)(b)? Which retention defaults should each record category get? | 11/11/2026 | Legal adviser and data protection lead; PRD section 16 |
