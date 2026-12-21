# e-Reach Test Cases

> This file in `docs/` is the original; the earlier shared copy stopped being updated on 27/10/2026. Statuses marked "Written" mean the test exists in the code but no run has been recorded here yet; the next `mvnw verify` decides them.

Oct 17, 2026 · @Abdulmalik Alayande

This is the acceptance book for e-Reach. Every ticket gets its test cases here before any code is written, and a ticket is finished only when every one of its cases passes as an automated test.

## How this works

The product owner writes what "done" looks like; the developer builds until it is true; nobody argues afterwards about whether the work is finished, because the test cases already said. In this project the reviewer plays product owner, and Abdulmalik plays developer and tester.

Every ticket goes through the same six steps:

1. **Cases written.** Before any code, the ticket's test cases appear in this book, each traced to the PRD rule or feature it proves.
2. **Cases challenged.** The developer reads every case and pushes back on anything unclear, wrong or missing, in a comment on that case. This is the "three amigos" conversation: business (what problem?), development (how to build it?) and testing (what could go wrong?) agree before work starts. A case that survives the challenge is fixed for the ticket.
3. **Tests first.** Each case becomes an automated test whose display name starts with its ID, for example `@DisplayName("TC-004-12 co-payment follows the PRD formula")`. Run it and watch it fail. A test that has never failed has never proved anything.
4. **Build until green.** Write the smallest code that makes each failing test pass, then tidy it while the tests stay green.
5. **Hand back.** The developer comes back only when `.\mvnw.cmd -B verify` passes with every case for the ticket, and sets each case's status to Passing. Bring the `verify` output and the commit or pull request link.
6. **Review.** The reviewer checks the code against the cases and PRD section 8. Accepted means the ticket's status in the PRD moves to Done.

Three rules keep this honest:

- **Never change a case to make it pass.** If a case is wrong, say so in a comment and agree a new version first.
- **A skipped test is a failing test.** No `@Disabled`, no commented-out assertions.
- **The Definition of Done in PRD section 14 still applies on top.** Test cases say what a ticket must do; the Definition of Done says how well every ticket must be built.

## How a test case is written

Each case is one concrete example of the behaviour, written so the product owner can read it and the developer can turn it straight into a test. The format joins two established practices.

The **content** follows the test-case anatomy of the ISO/IEC/IEEE 29119-3 testing standard: identifier, objective, preconditions, inputs, steps, expected result and traceability. The **wording** follows Given-When-Then from behaviour-driven development: Given sets up the state, When is the one action being tested, Then is the observable result. Where one rule needs checking with several values, a table of examples replaces copies of the same case, as Gherkin's Scenario Outline does.

| Column | Holds | From |
| --- | --- | --- |
| ID | `TC-<ticket number>-<nn>`, never reused | 29119-3 identifier |
| Checks | The objective, in one line | 29119-3 objective |
| Given | Preconditions and inputs | 29119-3 preconditions, inputs |
| When | The single action | 29119-3 steps |
| Then | The expected, observable result | 29119-3 expected result |
| Level | Unit, integration, API, build, or review (checked by reading code, not by a test) | Test pyramid in PRD rule 18 |
| Traces to | The PRD rule, feature or decision record it proves | 29119-3 traceability |
| Status | Not written, Failing or Passing, set by the developer |  |

We write Given-When-Then in this book but implement each case as a JUnit test, not as a Cucumber feature file. Cucumber would let the book run as code, but it adds a tool and a second language for one developer to maintain; the IDs in each test's display name give the same traceability for less.

## Ticket ER-004a: the shared module, typed IDs and Money

**Goal:** every later ticket can create an ID and handle an amount of money without thinking about it, and cannot get either wrong.

**In scope:** a new Maven module `server/shared` (artifact `shared`) that `facility-server` depends on; `Ids.newId()`; the typed IDs `PersonId`, `FacilityId` and `UserId`; the `Money` type. **Out of scope** (later, as ER-004b): the RFC 9457 error handler and the base entity with standard columns, because both need Spring and a database, and this ticket needs neither.

| ID | Checks | Given | When | Then | Level | Traces to | Status |
| --- | --- | --- | --- | --- | --- | --- | --- |
| TC-004-01 | The shared module is part of the build | `server/pom.xml` lists `shared`, and `facility-server` depends on `shared` | `.\mvnw.cmd validate` runs in `server/` | The reactor lists e-Reach, then ereach-shared, then facility-server, all SUCCESS | Build | PRD section 7 | Passing (01/11/2026) |
| TC-004-02 | The shared module stays small (version 2, 01/11/2026, under D-003; version 1 allowed only `uuid-creator` in compile scope) | The shared module's `pom.xml` | `.\mvnw.cmd -pl shared dependency:tree` runs in `server/` | Of the dependencies `shared` declares itself, `uuid-creator` is the only required compile dependency, the Spring Boot starters are compile and optional, and everything else is test scope | Build | PRD section 7, D-003 | Passing (01/11/2026) |
| TC-004-03 | New IDs are UUIDv7 | Nothing | `Ids.newId()` is called | The UUID's `version()` is 7 and its `variant()` is 2 | Unit | Rule 4, ADR-006 | Passing |
| TC-004-04 | IDs from different milliseconds sort in creation order, the way PostgreSQL sorts them | ID `a` is created, then at least 2 ms pass | ID `b` is created | `a.toString()` sorts before `b.toString()` | Unit | Rule 4 | Passing |
| TC-004-05 | IDs are unique under load | Nothing | 100,000 IDs are created in a tight loop | All 100,000 values are distinct | Unit | Rule 4 | Passing |
| TC-004-06 | Typed IDs refuse null | Nothing | `new PersonId(null)` is called (and the same for `FacilityId`, `UserId`) | An `IllegalArgumentException` is thrown | Unit | Rule 4 | Passing |
| TC-004-07 | Typed IDs compare by value and by type | Two `PersonId`s wrapping the same UUID, and a `FacilityId` wrapping that UUID too | They are compared with `equals` and `hashCode` | The two `PersonId`s are equal with equal hash codes; the `PersonId` and the `FacilityId` are not equal | Unit | Rule 4 | Passing |
| TC-004-08 | A typed ID reads and prints as a plain UUID | A valid UUID string | `PersonId.of(text).toString()` is called | It returns exactly the same text, not `PersonId[value=...]` | Unit | Rule 4, section 10 | Passing |
| TC-004-09 | Bad ID text is refused | The text `not-a-uuid` | `PersonId.of(text)` is called | An `IllegalArgumentException` is thrown | Unit | Rule 4 | Passing |
| TC-004-10 | Each typed ID can make a fresh one | Nothing | `PersonId.newId()` is called | It returns a `PersonId` whose value is version 7 | Unit | Rule 4 | Passing |
| TC-004-11 | Money adds and subtracts exactly | 10 kobo and 20 kobo | They are added, then 20 kobo is subtracted from the sum | The sum is 30 kobo; the difference is 10 kobo | Unit | Rule 8 | Passing |
| TC-004-12 | Money never wraps around | `Money.ofKobo(Long.MAX_VALUE)` | 1 kobo is added | An `ArithmeticException` is thrown, never a negative amount | Unit | Rule 8 | Passing |
| TC-004-13 | Co-payment matches the PRD's worked example | 400,000 kobo (₦4,000) | `percentBps(1000)` is called (10%) | The result is 40,000 kobo | Unit | F13 step 6 | Passing |
| TC-004-14 | Co-payment rounds half up | Each row of the table below | `percentBps` is called | The result matches the table | Unit | F13 step 6 | Passing |
| TC-004-15 | Basis points stay between 0 and 10,000 | 1,000 kobo | `percentBps(-1)` and `percentBps(10001)` are called | Both throw `IllegalArgumentException` | Unit | Rule 8 | Passing |
| TC-004-16 | A percentage of a negative amount is refused | −100 kobo | `percentBps(1000)` is called | An `IllegalArgumentException` is thrown | Unit | F13 step 6 | Passing |
| TC-004-17 | Patient and payer shares always add back to the amount | 10,000 random pairs: an amount from 0 to 10¹² kobo and basis points from 0 to 10,000 | `copay = amount.percentBps(bps)` and `payer = amount.minus(copay)` | `copay.plus(payer)` equals the amount, and neither share is negative | Unit | F13 step 7 | Passing |
| TC-004-18 | Money compares by value | Two `Money.ofKobo(100)` | They are compared with `equals` and `hashCode` | They are equal with equal hash codes | Unit | Rule 8 | Passing |
| TC-004-19 | No floating point near money | The source of `Money` | It is read in review | No `float`, `double` or `BigDecimal` appears in any constructor, factory or method signature, and the stored value is a `long` | Review | Rule 8 | Passing |
| TC-004-20 | A percentage too large for a long is refused, never wrapped | Money.ofKobo(922\_337\_203\_685\_477) and Money.ofKobo(922\_337\_203\_685\_478) | percentBps(10\_000) is called on each | The first returns the same amount; the second throws ArithmeticException | Unit | Rule 8, F13 step 6 | Passing |
| TC-004-21 | Money never changes after it is made | Money.ofKobo(100) | plus, minus and percentBps are called on it | Each returns a new Money with the right value, and the original still holds 100 kobo | Unit | Rule 8 | Passing |

**Examples for TC-004-14.** The PRD's formula is `(amount × bps + 5000) / 10000` in whole-number division.

| Amount (kobo) | Basis points | Expected (kobo) | Why this row exists |
| --- | --- | --- | --- |
| 15 | 5000 | 8 | 7.5 rounds up |
| 14 | 5000 | 7 | 7.0 stays |
| 1 | 4999 | 0 | 0.4999 rounds down |
| 1 | 5000 | 1 | exactly half rounds up |
| 999 | 10000 | 999 | 100% returns the whole amount |
| 999 | 0 | 0 | 0% returns nothing |
| 0 | 10000 | 0 | nothing stays nothing |

## Ticket ER-004b: one error shape for every response

**Goal:** prove PRD section 10 and ADR-019: every error is an RFC 9457 problem with the e-Reach code, and nothing internal leaks. The cases run the shared handler against a small test controller, with no database, except TC-004B-06.

| ID | Checks | Given | When | Then | Level | Traces to | Class | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| TC-004B-01 | An e-Reach problem has every member | A controller throws `EReachException(STALE_RECORD, …)` with the extension `currentRowVersion` | the request is made | 412; `application/problem+json`; `type` `https://ereach.ng/problems/stale-record`; the fixed title; `status` 412; the detail; `instance` starts `urn:uuid:`; `code` `STALE_RECORD`; `currentRowVersion` at the top level, and no `properties` object | API | Section 10, ADR-019 | ProblemDetailsTests | Not written |
| TC-004B-02 | Invalid fields come back together | A request body with two blank required fields | it is posted | 400 `VALIDATION_FAILED`, detail "2 fields are invalid.", an `errors` list of two field and message pairs, no rejected values | API | Section 10 | ProblemDetailsTests | Not written |
| TC-004B-03 | Unreadable JSON | A body that is not JSON | it is posted | 400 `MALFORMED_REQUEST`; the parser's message is not in the response | API | Section 10 | ProblemDetailsTests | Not written |
| TC-004B-04 | Nothing internal leaks | A controller throws an unexpected exception whose message holds an internal address | the request is made | 500 `INTERNAL_ERROR`; the detail holds the `urn:uuid:` reference and not the exception's message | API | Section 10, RFC 9457 section 5 | ProblemDetailsTests | Not written |
| TC-004B-05 | Framework errors keep about:blank | An existing path called with the wrong method | the request is made | 405; `type` `about:blank`; title "Method Not Allowed"; `code` `HTTP_405`; an `instance` | API | Section 10 | ProblemDetailsTests | Not written |
| TC-004B-06 | The handler is registered by itself | The facility server starts | the application context is loaded | It holds exactly one `EReachExceptionHandler` bean, created through `ErrorHandlingAutoConfiguration` | Integration | ADR-019 | ProblemDetailsTests or a context test | Not written |
| TC-004B-07 | Security errors share the shape | A controller throws Spring Security's `AccessDeniedException` | the request is made | 403 `ACCESS_DENIED` problem, not a 500 | API | Section 10, F3 | a test in `iam` | Not written |

## Ticket ER-006, part 2: proving the guard

**Goal:** prove, on every build, that the database itself keeps each facility's rows apart, and that the platform tables refuse bad data. These cases run against `V2__facility_and_clinic.sql` alone; the transaction hook, the entities and the API come later in ER-006.

**Classes:** `ng.ereach.facilityserver.platform.FacilityIsolationTests` holds TC-006-01 to TC-006-13, the guard itself. `ng.ereach.facilityserver.platform.PlatformSchemaRulesTests` holds TC-006-14 to TC-006-28, the table rules. Both extend `PostgresIntegrationTest`.

**Shared setup.** Each test starts from the migrated schema. As `ereach_owner`, insert states LA and OG with one LGA each, the way `R__` files will later. As `ereach_app`, insert facility A (prefix AH, national code NG-001) and facility B (prefix BH, no national code); then, with A set, clinics GOPD and ANC and the setting `lab.verification_required`; then, with B set, clinic PAED and the same setting. "A set" means the transaction began with `SELECT set_config('app.facility_id', '<A>', true)`. Every case connects as `ereach_app` unless it says otherwise.

| ID | Checks | Given | When | Then | Level | Traces to | Class | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| TC-006-01 | Nothing set, nothing read | No facility set | clinic and facility\_setting are counted | Both counts are 0 | Integration | F1, rule 1 | FacilityIsolationTests | Passing |
| TC-006-02 | An empty setting counts as none | app.facility\_id set to the empty text '' | clinic and facility\_setting are counted | Both counts are 0 | Integration | Rule 1 | FacilityIsolationTests | Passing |
| TC-006-03 | Facility A sees only its own rows | A set | clinics are listed and settings counted | Exactly GOPD A and ANC A; 1 setting | Integration | F1, rule 1, ADR-003 | FacilityIsolationTests | Passing |
| TC-006-04 | An unknown facility sees nothing | app.facility\_id set to a UUID that no facility has | clinics are counted | The count is 0 | Integration | Rule 1 | FacilityIsolationTests | Passing |
| TC-006-05 | A malformed setting fails loudly | app.facility\_id set to 'not-a-uuid' | clinics are selected | The query fails with an invalid-UUID error; no rows are returned | Integration | Rule 1 | FacilityIsolationTests | Passing (01/11/2026; the test body was empty before) |
| TC-006-06 | The setting ends with its transaction | One connection: A set, clinics counted, transaction committed | clinics are counted again on the same connection | 2 inside the transaction, 0 after it | Integration | F1, rule 1 | FacilityIsolationTests | Passing |
| TC-006-07 | No row can be written for another facility | A set | a clinic stamped with B is inserted | Refused: new row violates row-level security policy | Integration | Rule 1, ADR-003 | FacilityIsolationTests | Passing |
| TC-006-08 | No row can be written with no facility set | No facility set | a clinic stamped with A is inserted | Refused: new row violates row-level security policy | Integration | Rule 1 | FacilityIsolationTests | Passing |
| TC-006-09 | A row cannot be moved to another facility | A set | GOPD A's facility\_id is updated to B | Refused: new row violates row-level security policy | Integration | Rule 1 | FacilityIsolationTests | Passing |
| TC-006-10 | Another facility's row cannot be changed by its ID | A set | PAED B is renamed by its id | 0 rows updated; read as B, its name is unchanged | Integration | F1, rule 1 | FacilityIsolationTests | Passing |
| TC-006-11 | Nothing is hard-deleted | A set | DELETE FROM clinic runs | Refused: permission denied for table clinic | Integration | Rule 7 | FacilityIsolationTests | Passing |
| TC-006-12 | The owner is guarded too | Connected as ereach\_owner, no facility set | clinics are counted | The count is 0, because the tables are forced | Integration | Rule 1, rule 18 | FacilityIsolationTests | Passing |
| TC-006-13 | Every facility table has its guard | The migrated schema | the catalogue is read: every table in public with a facility\_id column | Each one has row-level security enabled and forced and at least one policy; the list of offenders is empty | Integration | F1, ADR-003 | FacilityIsolationTests | Passing |
| TC-006-14 | Clinic codes are unique within a facility | A set | a second GOPD is inserted at A | Refused: ux\_clinic\_code | Integration | F1 | PlatformSchemaRulesTests | Passing |
| TC-006-15 | Two facilities may use the same clinic code | A has GOPD; B set | B inserts its own GOPD | Accepted; A still sees one GOPD, B sees its own | Integration | F1 | PlatformSchemaRulesTests | Passing |
| TC-006-16 | A soft-deleted clinic frees its code | A set | ANC A gets deleted\_at, then a new ANC is inserted | Accepted; exactly 1 ANC without deleted\_at | Integration | Rule 7 | PlatformSchemaRulesTests | Passing |
| TC-006-17 | Clinic codes follow the format | A set | codes 'gopd', 'G' and one of 21 letters are inserted | All three refused: clinic\_code\_check | Integration | Batch 2 V2 | PlatformSchemaRulesTests | Passing |
| TC-006-18 | A clinic needs a real facility | app.facility\_id set to a UUID that no facility has | a clinic stamped with that UUID is inserted | Refused: clinic\_facility\_id\_fkey | Integration | Rule 1 | PlatformSchemaRulesTests | Passing |
| TC-006-19 | The facility list is readable before a facility is chosen | No facility set | facilities are counted | The count is 2 (facility has no row-level security, so sign-in can list memberships' facilities) | Integration | F1, F2, Batch 2 V2 | PlatformSchemaRulesTests | Passing |
| TC-006-20 | Hospital number prefix rules hold | Facility A has prefix AH | facilities with prefixes 'gh', 'ABCDEFG' and 'AH' are inserted | All three refused: two by the format check, one by ux\_facility\_prefix | Integration | F1 | PlatformSchemaRulesTests | Passing |
| TC-006-21 | The national facility code is optional and unique | A has code NG-001; B has none | facility C with NG-001 and facility D with no code are inserted | C refused by ux\_facility\_nhfr\_code; D accepted | Integration | F1 | PlatformSchemaRulesTests | Passing |
| TC-006-62 | A deleted facility's prefix is never reused | Facility A, with prefix AH and national code NG-001, has been soft-deleted | one facility with prefix AH and no national code, and one with a new prefix and NG-001, are inserted | The first is refused by ux\_facility\_prefix; the second is accepted | Integration | F1, F6, D-018, D-047 | PlatformSchemaRulesTests | Passing (19/12/2026) |
| TC-006-22 | Blank codes are refused | None | a facility with national facility code '   ' is inserted | Refused: facility\_nhfr\_code\_check | Integration | F1 | PlatformSchemaRulesTests | Passing |
| TC-006-23 | Registration number and agency come together | None | facilities are inserted with a number only, an agency only, and both | The first two refused by facility\_check; the third accepted | Integration | F1 | PlatformSchemaRulesTests | Passing |
| TC-006-24 | A facility's LGA lies in its state | States LA and OG, each with one LGA | a facility with state LA and an Ogun LGA is inserted | Refused: fk\_facility\_lga | Integration | F1, Batch 2 V2 | PlatformSchemaRulesTests | Passing |
| TC-006-25 | Facility type is a closed list | None | a facility of type 'hospital' is inserted | Refused: facility\_type\_check | Integration | F1 | PlatformSchemaRulesTests | Passing |
| TC-006-26 | Unknown setting keys are refused | A set | a setting with key 'foo.bar' is inserted | Refused: facility\_setting\_key\_check | Integration | F1 | PlatformSchemaRulesTests | Passing (01/11/2026; before, the test used columns that do not exist) |
| TC-006-27 | One value per setting key per facility | A set; A already has lab.verification\_required | a second lab.verification\_required is inserted | Refused: ux\_facility\_setting\_key | Integration | F1 | PlatformSchemaRulesTests | Passing |
| TC-006-28 | Reference tables are read-only for the application | None | the application inserts into state and updates lga | Both refused: permission denied | Integration | F1, Batch 2 V2 | PlatformSchemaRulesTests | Passing |

Every Then above was checked by running it on a real PostgreSQL before it was written here.

## Ticket ER-006, part 3: the transaction hook

**Goal:** prove that every transaction gets the facility and user of its context, that no context means no rows, and that nothing leaks between transactions or threads. **Class:** `ng.ereach.facilityserver.platform.TransactionContextHookTest`, extending `PostgresIntegrationTest`; Primex (A) has CARD and ORTHO, Novia (B) has DENT and PSYCH.

| ID | Checks | Given | When | Then | Level | Traces to | Class | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| TC-006-29 | Facility A's context reads only A | Context: facility A, user U | a transaction reads all clinics | Exactly CARD and ORTHO, both Primex | Integration | Rule 1, ADR-003 | TransactionContextHookTest | Passing |
| TC-006-30 | Facility B's context reads only B | Context: facility B, user U | a transaction reads all clinics | Exactly DENT and PSYCH, both Novia | Integration | Rule 1, ADR-003 | TransactionContextHookTest | Passing |
| TC-006-31 | The hook sets app.facility\_id | Context: facility A | the transaction reads current\_setting('app.facility\_id') | It equals A's ID as text | Integration | Rule 1 | TransactionContextHookTest | Passing |
| TC-006-32 | The hook sets app.user\_id | Context: user U | the transaction reads current\_setting('app.user\_id') | It equals U's ID as text | Integration | Rule 1 | TransactionContextHookTest | Passing |
| TC-006-33 | No context reads nothing | No context | a transaction reads all clinics | 0 rows, and no error | Integration | Rule 1, F1 | TransactionContextHookTest | Passing |
| TC-006-34 | No context leaves the setting empty | No context | current\_setting('app.facility\_id', true) is read | It is empty or NULL | Integration | Rule 1 | TransactionContextHookTest | Passing |
| TC-006-35 | Sign-in context: a user and no facility | Context: user U only | a transaction reads both settings and the clinics | app.user\_id is U, app.facility\_id is '', and 0 clinics | Integration | Rule 1, F2 | TransactionContextHookTest | Passing |
| TC-006-36 | No context cannot write | No context | a clinic stamped with A is inserted | Refused with 42501 | Integration | Rule 1 | TransactionContextHookTest | Passing |
| TC-006-37 | Writing in the active facility works | Context: facility A | a new clinic for A is inserted | Accepted, and readable under A | Integration | Rule 1 | TransactionContextHookTest | Passing |
| TC-006-38 | Writing into another facility is refused | Context: facility A | a clinic stamped with B is inserted | Refused with 42501 | Integration | Rule 1, ADR-003 | TransactionContextHookTest | Passing |
| TC-006-39 | A row cannot be moved to another facility | Context: facility A | ORTHO's facility\_id is updated to B | Refused with 42501 | Integration | Rule 1 | TransactionContextHookTest | Failing |
| TC-006-40 | Another facility's rows cannot be changed or deleted | Context: facility A | B's PSYCH is renamed, then deleted | The rename affects 0 rows; the delete is refused with 42501; read as B, PSYCH is unchanged | Integration | Rule 1, rule 7 | TransactionContextHookTest | Passing |
| TC-006-41 | A committed context does not leak | A transaction with A has committed | the next transaction runs with no context | Both settings are empty and clinics return 0 rows | Integration | Rule 1 | TransactionContextHookTest | Passing |
| TC-006-42 | A rolled-back context does not leak | A transaction with A rolled back after an exception | the next transaction runs with no context | app.facility\_id is empty | Integration | Rule 1 | TransactionContextHookTest | Passing |
| TC-006-43 | A then B sees only B | A transaction with A has finished | the next transaction runs with B | Only DENT and PSYCH come back | Integration | Rule 1 | TransactionContextHookTest | Failing |
| TC-006-44 | The user does not leak | A transaction with user U has finished | the next transaction runs with no user | app.user\_id is empty | Integration | Rule 1 | TransactionContextHookTest | Passing |
| TC-006-45 | The context ends with its block | The facility A block has ended | a transaction runs | Clinics return 0 rows | Integration | Rule 1 | TransactionContextHookTest | Passing |
| TC-006-46 | Switching facility on one thread | A, then B, on the same thread | the second transaction reads clinics | It sees only B | Integration | Rule 1 | TransactionContextHookTest | Passing |
| TC-006-47 | Other threads never see the context | Facility A on this thread | another thread reads the context | It sees no context | Unit | Rule 1 | TransactionContextHookTest | Passing |
| TC-006-48 | Parallel threads stay apart | Two threads at once, one as A and one as B | each reads clinics 50 times | Every read sees only its own facility's clinics | Integration | Rule 1 | TransactionContextHookTest | Passing |
| TC-006-49 | A joined transaction keeps the context | An outer transaction with A | an inner method joins it | Same transaction, app.facility\_id is A, only A's clinics | Integration | Rule 1 | TransactionContextHookTest | Passing |
| TC-006-50 | A REQUIRES\_NEW transaction gets the context too | An outer transaction with A | an inner method starts a new transaction | A different transaction, still with A and only A's clinics | Integration | Rule 1 | TransactionContextHookTest | Passing |
| TC-006-51 | A read-only transaction gets the context too | Context: facility A | a read-only transaction reads clinics | app.facility\_id is A, only A's clinics | Integration | Rule 1 | TransactionContextHookTest | Passing |
| TC-006-52 | No transaction, no context | A in the holder, no transaction | clinics are read | 0 rows: the context only arrives through the transaction manager | Integration | Rule 1 | TransactionContextHookTest | Passing |
| TC-006-53 | The facility table needs no context | No context | the facility table is read | Both facilities come back (facility has no RLS) | Integration | F1, F2 | TransactionContextHookTest | Passing |
| TC-006-54 | The hook breaks nothing else | The hook is the application's transaction manager | mvnw verify runs the whole build | Every test passes | Build | Section 7 | The whole build | Passing (01/11/2026) |
| TC-006-55 | A failed context fails the transaction cleanly | The context statement fails | a transaction starts | CannotCreateTransactionException with the real cause inside; nothing left bound to the thread; the next transaction works | Integration | Rule 1 | TransactionContextHookTest | Failing |

Statuses come from the developer's run of 26/10/2026. V2 has changed since, so the next full run confirms them.

## Ticket ER-006, part 4: author columns

**Goal:** prove PRD section 8 rule 19 and ADR-018: the database fills `created_by`, `created_at`, `updated_by` and `updated_at`, and no write goes in without an author. Each case runs inside a context with a user, except TC-006-56.

| ID | Checks | Given | When | Then | Level | Traces to | Class | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| TC-006-56 | No author, no write | No user in the context | a facility is inserted | Refused with 23502 | Integration | Rule 19, ADR-018 | AuthorColumnsTests | Passing (01/11/2026) |
| TC-006-57 | The database fills the author columns | User A in the context | a clinic is inserted | created\_by and updated\_by are A; created\_at equals updated\_at | Integration | Rule 19, ADR-018 | AuthorColumnsTests | Passing (01/11/2026) |
| TC-006-58 | Every update records its author | A clinic created by A | user B updates it | updated\_by is B and updated\_at is later; created\_by is still A | Integration | Rule 19, ADR-018 | AuthorColumnsTests | Passing (01/11/2026) |
| TC-006-59 | The creator cannot be rewritten | A clinic created by A | an update sets created\_by to B | created\_by is still A | Integration | Rule 19, ADR-018 | AuthorColumnsTests | Passing (01/11/2026) |
| TC-006-60 | System actor IDs are fixed | SystemActors in shared | its four IDs are read | Each equals its fixed value (…0001 to …0004, as inserted by V3); all four differ; all are version 7 | Unit | Rule 19, ADR-018 | SystemActorsTests (facility-server, `platform` package) | Passing (01/11/2026) |
| TC-006-61 | A setting survives a save and a load | A facility context with a user | a true/false setting and a whole-number setting are saved through JPA and read back in a new transaction | PostgreSQL holds a JSON boolean and a JSON number; the entity returns the same values and key; created\_by is the user; row\_version is 0 | Integration | F1, section 9 | FacilitySettingMappingTests | Passing (01/11/2026; settles the Hibernate and Jackson 3 JsonNode question) |

## Ticket ER-007, part 1: the first platform operator

**Goal:** prove item 1 of `docs/pending-features.md` (D-002): on a brand-new server, the person installing e-Reach chooses "set up a new facility server" on the desktop app's start screen, gives the platform operator's name, username, email, optional phone, password and PIN, sets up MFA, and becomes the first operator, and this works only while that server has no confirmed operator (D-031). Sources: PRD F1 and F2, D-008, D-009, D-013, D-014, D-021 to D-031, ADR-007, ADR-018, ADR-020 and ADR-021, and the transcript of 01/11/2026 (the server draws the QR code; the issuer is plain `e-Reach`).

**Out of scope here:** signing in afterwards (items 2 to 4 and 6, in part 2 below), adding further operators (item 8), the audit event for the new operator (ER-009), idempotency enforcement (ER-005; the requests below still send `Idempotency-Key`, as every write must), and the email and passkey methods themselves (D-026: refused with 501 until built).

**Decisions behind these cases** (01/11/2026, all agreed by the maintainer):

| # | Decision | Log |
| --- | --- | --- |
| A1 | The operator's label in the authenticator app is their username (`e-Reach:amina.bello`) | This section; email may replace it later |
| A2 | Nobody gets a temporary password; the new operator's `must_change_password` is false | D-023 |
| A3 | The step is finished only when the operator's first MFA code is confirmed; until then a new run soft-deletes the unconfirmed account and makes the new one | D-024 |
| A4 | A taken username is 409 `USERNAME_TAKEN` with the detail "That username is not available. Choose another." and never the value | D-025 |
| A5 | A username is stored exactly as typed and is unique ignoring case | D-021 |
| A6 | The installer offers all three MFA methods; email and passkey answer 501 `MFA_METHOD_NOT_AVAILABLE` until built; an unknown method is 400 `MFA_METHOD_NOT_SUPPORTED` | D-026 |
| A7 | The QR code is drawn, and read in the tests, with ZXing `core` 3.5.3 | D-027 |
| A8 | `mfa_required_by` for an operator is the moment the account is made (elevated roles need MFA at once) | D-028 |
| A9 | Every person has an email, stored in lower case and used by one live account | D-022 |
| A10 | The step is three endpoints under `/api/v1/setup/`, behind the start screen's "set up a new facility server" path; 404 once a confirmed operator exists; `Cache-Control: no-store` on every answer; no setup code | D-029, D-031 |

**Classes.** In `ng.ereach.facilityserver.iam`: `AuthenticatorSecretGeneratorTests` (part A, unit), `MfaSecretCipherTests` (part B, unit and one Spring context runner case), `UserAccountSchemaRulesTests` (part C, integration) and `PlatformOperatorSetupTests` (parts D and E, API tests through MockMvc against the real context and PostgreSQL).

**Shared setup for parts C, D and E.** As `ereach_owner`, empty `mfa_challenge, mfa_method, practitioner_profile, role_assignment, facility_membership, user_security_key, facility_setting, clinic, facility, lga, state`, then delete every `user_account` row of kind `person`, so the four system actors stay (D-017, D-030). Part C writes run as `ereach_app` inside `FacilityContext.forUserOnly(SystemActors.INSTALLER)`. Parts D and E run with a `Clock` bean fixed at 01/11/2026 09:00 UTC; every request sends a new `Idempotency-Key` and a CSRF token. "The operator" is Amina Bello, username `amina.bello`, email `amina.bello@primexhospital.ng`, phone `+2348031234567`, a 16-character password and PIN `4821`. "The current code" is the authenticator code for the clock's time step, made from the setup response's manual key.

**RFC 6238 test secret.** Part A uses the secret of RFC 6238 Appendix B: the 20 ASCII bytes `12345678901234567890` for SHA-1, the 32 bytes `12345678901234567890123456789012` for SHA-256, and the 64 bytes `1234567890` repeated six times followed by `1234` for SHA-512.

### Part A: the TOTP building blocks

| ID | Checks | Given | When | Then | Level | Traces to | Class | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| TC-007-01 | A secret is as long as the HMAC output, and random | Nothing | `generateSecret` is called twice for SHA-1, and once each for SHA-256 and SHA-512 | 20, 32 and 64 bytes; the two SHA-1 secrets differ | Unit | D-014, RFC 6238 R3 | AuthenticatorSecretGeneratorTests | Passing (01/11/2026) |
| TC-007-02 | Base32 follows RFC 4648 without padding | The RFC 4648 section 10 inputs (examples below) | each is encoded | `MY`, `MZXQ`, `MZXW6`, `MZXW6YQ`, `MZXW6YTB`, `MZXW6YTBOI`, never a `=` | Unit | D-014, RFC 4648 | AuthenticatorSecretGeneratorTests | Passing (01/11/2026) |
| TC-007-03 | Base32 decodes what users type | `mzxw6ytboi`, `MZXW 6YTB OI` and `MZXW6YTBOI======` | each is decoded | Each gives the bytes of `foobar` | Unit | D-014 | AuthenticatorSecretGeneratorTests | Passing (01/11/2026) |
| TC-007-04 | Base32 refuses foreign characters | `MZXW1` (1 is not in the alphabet) | it is decoded | IllegalArgumentException | Unit | D-014 | AuthenticatorSecretGeneratorTests | Passing (01/11/2026) |
| TC-007-05 | The manual entry key has a fixed shape | A new SHA-1 secret | it is encoded | Exactly 32 characters from A to Z and 2 to 7, with no `=` | Unit | D-014 | AuthenticatorSecretGeneratorTests | Passing (01/11/2026) |
| TC-007-06 | Codes match RFC 6238 (SHA-1, 8 digits) | The SHA-1 test secret and the times below | the code for each time step is made | The RFC values below | Unit | D-014, RFC 6238 Appendix B | AuthenticatorSecretGeneratorTests | Passing (01/11/2026) |
| TC-007-07 | A six-digit code keeps its leading zero | The SHA-1 test secret at time 1111111109 | the 6-digit code is made | `081804` (the last six digits of `07081804`) | Unit | D-014 | AuthenticatorSecretGeneratorTests | Passing (01/11/2026) |
| TC-007-08 | The other two RFC algorithms work too | The SHA-256 and SHA-512 test secrets at time 59 | 8-digit codes are made | `46119246` and `90693936` | Unit | RFC 6238 Appendix B | AuthenticatorSecretGeneratorTests | Passing (01/11/2026) |
| TC-007-09 | Time steps are 30 seconds from the epoch | Times 0, 29, 30, 59 and 60 | the step is computed | 0, 0, 1, 1 and 2 | Unit | D-014, RFC 6238 section 4 | AuthenticatorSecretGeneratorTests | Passing (01/11/2026) |
| TC-007-10 | The current code is accepted | The SHA-1 test secret at time 1111111111, no step used yet | `050471` is verified | Accepted, matching step 37037037 | Unit | D-014 | AuthenticatorSecretGeneratorTests | Passing (01/11/2026) |
| TC-007-11 | One step of drift either way is accepted | The same secret and time | the codes of steps 37037036 (`081804`) and 37037038 are verified | Both accepted, each returning its own step | Unit | D-014, RFC 6238 section 5.2 | AuthenticatorSecretGeneratorTests | Passing (01/11/2026) |
| TC-007-12 | Two steps of drift are refused | The same secret and time | the codes of steps 37037035 and 37037039 are verified | Both refused | Unit | D-014 | AuthenticatorSecretGeneratorTests | Passing (01/11/2026) |
| TC-007-13 | A used code never works twice | The current code, with the last accepted step equal to the current step | it is verified again | Refused; with the last accepted step one lower, accepted | Unit | F2, D-014 | AuthenticatorSecretGeneratorTests | Passing (01/11/2026) |
| TC-007-14 | A malformed code is refused, not thrown | `05047`, `0504711`, `05a471` and ` 50471` | each is verified | Each refused, with no exception | Unit | D-014 | AuthenticatorSecretGeneratorTests | Passing (01/11/2026) |
| TC-007-15 | The provisioning URI has the agreed shape | Issuer `e-Reach`, account `amina.bello`, secret `JBSWY3DPEHPK3PXP` | the URI is built | `otpauth://totp/e-Reach:amina.bello?secret=JBSWY3DPEHPK3PXP&issuer=e-Reach&algorithm=SHA1&digits=6&period=30` | Unit | D-014, Key Uri Format | AuthenticatorSecretGeneratorTests | Passing (01/11/2026) |
| TC-007-16 | Label and issuer are percent-encoded | Issuer `My App & Co`, account `amina bello` | the URI is built | Spaces become `%20` (never `+`) and `&` becomes `%26`, in the label and in the issuer parameter | Unit | RFC 3986 | AuthenticatorSecretGeneratorTests | Passing (01/11/2026) |
| TC-007-17 | Unusable URI inputs are refused | A colon in the issuer or the account, a blank issuer, 5 or 9 digits, a period of 0 | the URI is built | IllegalArgumentException each time | Unit | Key Uri Format, RFC 4226 R4 | AuthenticatorSecretGeneratorTests | Passing (01/11/2026) |

Examples for TC-007-02 (RFC 4648 section 10, padding removed): `f` → `MY`, `fo` → `MZXQ`, `foo` → `MZXW6`, `foob` → `MZXW6YQ`, `fooba` → `MZXW6YTB`, `foobar` → `MZXW6YTBOI`.

Examples for TC-007-06 (RFC 6238 Appendix B, SHA-1): 59 → `94287082`, 1111111109 → `07081804`, 1111111111 → `14050471`, 1234567890 → `89005924`, 2000000000 → `69279037`, 20000000000 → `65353130`.

### Part B: keeping the secret encrypted

| ID | Checks | Given | When | Then | Level | Traces to | Class | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| TC-007-18 | A secret survives encryption | A cipher with a random 32-byte key and a 20-byte secret | it is encrypted, then decrypted | The same 20 bytes | Unit | F2, D-014 | MfaSecretCipherTests | Passing (01/11/2026) |
| TC-007-19 | The stored form hides the secret | The same | it is encrypted | 48 bytes (12 IV, 20 ciphertext, 16 tag), and the secret's bytes do not appear in them | Unit | D-014 | MfaSecretCipherTests | Passing (01/11/2026) |
| TC-007-20 | Every encryption uses a fresh IV | The same secret | it is encrypted twice | The two results differ, and both decrypt to the secret | Unit | D-014, NIST SP 800-38D | MfaSecretCipherTests | Passing (01/11/2026) |
| TC-007-21 | A changed byte is detected | A stored secret with one byte flipped | it is decrypted | IllegalStateException, never wrong bytes | Unit | D-014 | MfaSecretCipherTests | Passing (01/11/2026) |
| TC-007-22 | Another key cannot read it | A secret stored under key K | a cipher with another key decrypts it | IllegalStateException | Unit | D-014 | MfaSecretCipherTests | Passing (01/11/2026) |
| TC-007-23 | Only a 32-byte key is accepted | A base64 16-byte key, and text that is not base64 | the cipher is made | IllegalStateException naming the 32 bytes, and IllegalArgumentException | Unit | D-014 | MfaSecretCipherTests | Passing (01/11/2026) |
| TC-007-24 | No key, no start | A Spring context with `MfaSecretCipher` and no `ereach.mfa.encryption-key` | it starts | It fails, naming `ereach.mfa.encryption-key`; with a key it starts and holds the cipher | Integration | D-014, PRD rule 17 | MfaSecretCipherTests | Passing (01/11/2026) |

### Part C: the database rules for the operator account

| ID | Checks | Given | When | Then | Level | Traces to | Class | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| TC-007-25 | An operator account is a person, active, flagged, and authored by the installer | The installer context | a person `amina.bello` with password and PIN hashes and `is_platform_operator` true is inserted, without author columns | Stored as kind `person`, status `active`, `is_platform_operator` true; `created_by` and `updated_by` are the INSTALLER | Integration | D-008, D-009, ADR-018 | UserAccountSchemaRulesTests | Passing (01/11/2026) |
| TC-007-26 | A person must have a password | The installer context | a person with no password hash is inserted | Refused with 23514 by `ck_user_account_password` | Integration | F2, V3 | UserAccountSchemaRulesTests | Passing (01/11/2026) |
| TC-007-27 | Usernames are 3 to 40 of `A-Z a-z 0-9 . _ -` | The installer context | persons named `ab`, 41 letters, `amina bello` and `amina!` are inserted, then `Amina.Bello` | The first four refused with 23514; `Amina.Bello` stored exactly as typed | Integration | F2, D-021, V3 | UserAccountSchemaRulesTests | Passing (01/11/2026) |
| TC-007-28 | A username is used once | The system actor `system.installer` exists | a person with that username is inserted | Refused with 23505 by `ux_user_account_username` | Integration | F2, V3 | UserAccountSchemaRulesTests | Passing (01/11/2026) |
| TC-007-29 | A phone number is in international form | The installer context | a person with phone `08031234567` is inserted, then one with `+2348031234567` | The first refused with 23514; the second stored | Integration | V3 | UserAccountSchemaRulesTests | Passing (01/11/2026) |
| TC-007-30 | A system account is never an operator | The installer context | a system account flagged as operator is inserted, and the INSTALLER row is updated to be an operator | Both refused with 23514 by `ck_user_account_system_secrets` | Integration | F2, D-009 | UserAccountSchemaRulesTests | Passing (01/11/2026) |
| TC-007-31 | No author, no account | No context at all | a person is inserted | Refused with 23502 naming `created_by` | Integration | Rule 19, ADR-018 | UserAccountSchemaRulesTests | Passing (01/11/2026) |
| TC-007-32 | An operator sees no facility's data | A facility with a clinic, and another person's membership and role there | the operator's context (user only, no facility) counts clinics, memberships and role assignments | All three counts are 0 | Integration | D-009, ADR-021, rule 1 | UserAccountSchemaRulesTests | Passing (01/11/2026) |
| TC-007-33 | `platform_operator` is no longer a facility role | A facility and a membership in it | a role assignment `platform_operator` is inserted | Refused with 23514 | Integration | D-009 | UserAccountSchemaRulesTests | Passing (01/11/2026) |
| TC-007-62 | Two usernames cannot differ only by case | A person `Amina.Bello` exists | a person `amina.bello` is inserted | Refused with 23505 by `ux_user_account_username` | Integration | D-021 | UserAccountSchemaRulesTests | Passing (01/11/2026) |
| TC-007-63 | A person must have an email | The installer context | a person with a password but no email is inserted | Refused with 23514 by `ck_user_account_person_email` | Integration | D-022 | UserAccountSchemaRulesTests | Passing (01/11/2026) |
| TC-007-64 | An email is lower case and used once | A person with `amina.bello@primexhospital.ng` | a person with `Chidi.Okafor@PrimexHospital.ng`, then one with Amina's address, is inserted | The first refused with 23514; the second with 23505 by `ux_user_account_email` | Integration | D-022, V3 | UserAccountSchemaRulesTests | Passing (01/11/2026) |

### Part D: the installer step

API tests: each case sends HTTP requests to the setup endpoints and checks the answer and the database. They fail with 404 until the endpoints exist.

| ID | Checks | Given | When | Then | Level | Traces to | Class | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| TC-007-34 | The step creates the first operator | A new server (only the system actors exist) | `POST /api/v1/setup/platform-operator` with the operator's details | 201 with the username, full name and email; one live person account with that name, username, email and phone, `is_platform_operator` true, status `active`, `must_change_password` false (A2), `mfa_required_by` equal to the clock's now (A8), authored by the INSTALLER | API | F1, D-008, D-009, D-023, D-028 | PlatformOperatorSetupTests | Passing (01/11/2026) |
| TC-007-35 | A username is stored as typed | A new server | the step runs with username `Amina.Bello` | Stored as `Amina.Bello` (A5) | API | F2, D-021 | PlatformOperatorSetupTests | Passing (01/11/2026) |
| TC-007-36 | The password is kept only as an Argon2id hash | A new server | the step runs | `password_hash` starts with `$argon2id$`, is not the password, and `Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8()` matches it to the password | API | F2, ADR-007 | PlatformOperatorSetupTests | Passing (01/11/2026) |
| TC-007-37 | The PIN is kept only as an Argon2id hash | A new server | the step runs | `pin_hash` starts with `$argon2id$`, is not the PIN, and the same encoder matches it to the PIN | API | F2, ADR-007 | PlatformOperatorSetupTests | Passing (01/11/2026) |
| TC-007-38 | A short password is refused | A new server | the step runs with a 9-character password | 400 `VALIDATION_FAILED` with `password` in `errors`, and the password nowhere in the answer; no account saved | API | F2, PRD section 10 | PlatformOperatorSetupTests | Passing (01/11/2026) |
| TC-007-39 | A PIN is 4 to 6 digits | A new server | the step runs with PINs `482`, `4821503` and `48a1` | Each 400 `VALIDATION_FAILED` with `pin` in `errors`, without the value; no account saved | API | F2 | PlatformOperatorSetupTests | Passing (01/11/2026) |
| TC-007-40 | Name, username and email are checked before saving | A new server | the step runs with a blank name, with username `amina bello`, with no email, and with email `amina` | Each 400 `VALIDATION_FAILED` naming `fullName`, `username`, `email` and `email`; no account saved, and never a 500 from a database check | API | F2, D-022, PRD section 10 | PlatformOperatorSetupTests | Passing (01/11/2026) |
| TC-007-41 | A taken username has its own answer, without the value | A new server | the step runs with username `System.Installer` | 409 `USERNAME_TAKEN` with the detail "That username is not available. Choose another.", and the username nowhere in the answer (A4, A5) | API | D-021, D-025 | PlatformOperatorSetupTests | Passing (01/11/2026) |
| TC-007-42 | No second operator once the first is confirmed | A confirmed operator | the step runs again with another username and email | 404; still exactly one operator | API | F1 acceptance criterion 1, D-008, D-029 | PlatformOperatorSetupTests | Passing (01/11/2026) |
| TC-007-43 | System accounts do not count as operators | A new server with its five system actors (four until D-055) | the step runs | 201 | API | D-008, D-009 | PlatformOperatorSetupTests | Passing (01/11/2026) |
| TC-007-44 | Two runs at once leave one operator | A new server | two threads run the step at the same moment, with different usernames and emails | Both answer 201 or one answers 409; afterwards exactly one live operator account exists (A3) | API | D-008, D-024 | PlatformOperatorSetupTests | Passing (01/11/2026) |
| TC-007-45 | An abandoned run can be done again | The step ran, but MFA was never confirmed | the step runs again, with the same username and email | 201; the first account is soft-deleted (`deleted_at` set), the second is the only live operator (A3) | API | D-024 | PlatformOperatorSetupTests | Passing (01/11/2026) |
| TC-007-46 | Authenticator setup answers with a QR code and a key, nothing else (version 2, 10/11/2026, under D-036; version 1 called `/api/v1/setup/platform-operator/mfa` without a session) | The operator has been created and has signed in with the password | `POST /api/v1/auth/mfa/setup` with method `totp` in that session | 200; method `totp`, status `PENDING_CONFIRMATION`, `qrCodeImage` starting `data:image/png;base64,`, `manualEntryKey` of 32 Base32 characters; no `codeSentTo`, `codeExpiresAt` or `passkeyOptions` | API | D-014, D-026, D-036 | PlatformOperatorSetupTests | Passing (10/11/2026) |
| TC-007-47 | The QR code holds the operator's provisioning URI | The setup answer | the PNG is decoded with ZXing (A7) | Exactly `otpauth://totp/e-Reach:amina.bello?secret=<manual key>&issuer=e-Reach&algorithm=SHA1&digits=6&period=30` (A1) | API | D-014, D-027 | PlatformOperatorSetupTests | Passing (10/11/2026, through sign-in, D-036) |
| TC-007-48 | Setup stores the secret encrypted and pending (version 2, 10/11/2026, under D-036; version 1 expected the INSTALLER as author) | The setup answer | `mfa_method` is read | One live row of type `totp` for the operator; `secret_encrypted` decrypts to the bytes behind the manual key; `confirmed_at` and `last_used_step` are null; `created_by` is the operator, whose session wrote it | API | F2, D-013, D-014, D-036 | PlatformOperatorSetupTests | Passing (10/11/2026) |
| TC-007-49 | Starting setup again replaces the pending secret | A pending authenticator | setup starts again | Still one live `mfa_method` row; a different manual key; the old key's current code is refused with 422 `INVALID_MFA_CODE` | API | D-014 | PlatformOperatorSetupTests | Passing (10/11/2026, through sign-in, D-036) |
| TC-007-50 | A confirmed authenticator cannot be set up again (version 2, 10/11/2026, under D-036; version 1 expected 404 from the closed setup path) | The operator's authenticator is confirmed, in a signed-in session | setup starts again | 409 `MFA_ALREADY_CONFIGURED`; the stored secret is unchanged | API | F2, D-024, D-036 | PlatformOperatorSetupTests | Passing (10/11/2026) |
| TC-007-51 | The first correct code finishes the step (version 2, 10/11/2026, under D-036) | A pending authenticator | `POST /api/v1/auth/mfa/confirm` with method `totp` and the current code | 200, status `CONFIRMED`; `confirmed_at` and `last_used_at` equal the clock's now; `last_used_step` is the current step | API | D-013, D-014, D-024, D-036 | PlatformOperatorSetupTests | Passing (10/11/2026) |
| TC-007-52 | A wrong code leaves setup pending | A pending authenticator | a code that is not the current one is confirmed | 422 `INVALID_MFA_CODE`; `confirmed_at` and `last_used_step` still null; the step is still open | API | D-014 | PlatformOperatorSetupTests | Passing (10/11/2026, through sign-in, D-036) |
| TC-007-53 | Confirmation allows one step of drift, not two | A pending authenticator | the code from two steps ago is confirmed, then the code from the previous step | The first 422 `INVALID_MFA_CODE`; the second 200 `CONFIRMED` | API | D-014 | PlatformOperatorSetupTests | Passing (10/11/2026, through sign-in, D-036) |
| TC-007-54 | The confirming code cannot be used again | An authenticator confirmed with code C | C is verified at the same moment | 422 `INVALID_MFA_CODE` | API | F2, D-014 | Withdrawn | Withdrawn (01/11/2026): the setup endpoints close the moment the code is confirmed (D-024, D-029), so the replay can only be tried at sign-in; TC-007-13 proves the rule and item 4 tests it at sign-in |
| TC-007-55 | Confirming with no setup is a 404 | The operator has been created, with no MFA method | a code is confirmed | 404 `NOT_FOUND` | API | PRD section 10 | PlatformOperatorSetupTests | Passing (10/11/2026, through sign-in, D-036) |
| TC-007-56 | Every method can be asked for; only the built one works | The operator has been created | setup starts with `email`, `passkey` and `sms` | `email` and `passkey` 501 `MFA_METHOD_NOT_AVAILABLE` (A6); `sms` 400 `MFA_METHOD_NOT_SUPPORTED` | API | D-026 | PlatformOperatorSetupTests | Passing (10/11/2026, through sign-in, D-036) |
| TC-007-57 | Nothing secret reaches the logs | The whole step, from account to confirmation, with log output captured | the captured output is searched | None of: the password, the PIN, the manual key, the provisioning URI, the QR image | API | F2 acceptance criterion | PlatformOperatorSetupTests | Passing (10/11/2026, through sign-in, D-036) |
| TC-007-58 | The step's answers hold no secrets | The operator has been created | the creation answer is read | No password, PIN or either hash in it | API | F2 | PlatformOperatorSetupTests | Passing (01/11/2026) |

### Part E: the way in

| ID | Checks | Given | When | Then | Level | Traces to | Class | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| TC-007-59 | Setup closes after the first operator, and MFA setup needs a session (version 2, 10/11/2026, under D-036; version 1 expected 404 from three setup endpoints) | A confirmed operator | the setup endpoint is called, then MFA setup and confirmation without a session | 404 from setup; 401 `AUTHENTICATION_REQUIRED` from MFA setup and from confirmation | API | F1 acceptance criterion 1, D-029, D-031, D-036 | PlatformOperatorSetupTests | Passing (10/11/2026) |
| TC-007-60 | Setup answers are never cached | The step runs from account to confirmation | each answer is read | `Cache-Control: no-store` on each | API | D-029 | PlatformOperatorSetupTests | Passing (10/11/2026, through sign-in, D-036) |
| TC-007-61 | Refusals keep the shared problem shape | A taken username | the step runs | `application/problem+json`; `type` `https://ereach.ng/problems/username-taken`; title; status 409; detail; `instance` starting `urn:uuid:`; `code` `USERNAME_TAKEN` | API | PRD section 10, ADR-019 | PlatformOperatorSetupTests | Passing (01/11/2026) |
| TC-007-65 | No setup code, no setup | A new server | the step runs without `X-Setup-Code` | 403 `ACCESS_DENIED`; no account saved | API | D-029 | Withdrawn | Withdrawn (01/11/2026): D-031 drops the setup code |
| TC-007-66 | A wrong setup code is refused | A new server | the step runs with a wrong code | 403 `ACCESS_DENIED`, the expected code nowhere in the answer; no account saved | API | D-029 | Withdrawn | Withdrawn (01/11/2026): D-031 drops the setup code |
| TC-007-67 | Without a configured code the step does not exist | A server started with `ereach.setup.code` blank | the step runs with any code | 404; no account saved | API | D-029 | Withdrawn | Withdrawn (01/11/2026): D-031 drops the setup code, so there is no configured code to be missing |
| TC-007-68 | Sign-in accepts the username without changing its case (version 2, 10/11/2026, under D-036; version 1 expected 204) | An active operator account with a password, whose MFA deadline is now | `POST /api/v1/auth/sign-in` with the same username in different case | 200 with `next` `MFA_SETUP`, a server session is created, and no password or account distinction is revealed | API | F2, D-021, D-036 | PlatformOperatorSetupTests.SignIn | Passing (10/11/2026) |
| TC-007-69 | Wrong credentials use one generic problem | An active person account | sign in with a wrong password, then a nonexistent username | Both responses are the same 401 `INVALID_CREDENTIALS` problem and do not identify which value was wrong | API | F2, D-025 | PlatformOperatorSetupTests.SignIn | Passing |
| TC-007-70 | The first wrong password starts the exponential backoff | An active person account and no throttle row | sign in with a wrong password from one client IP | One throttle row has one failure and `blocked_until` 15 seconds after the failure | Integration | F2, ADR-007 | PlatformOperatorSetupTests.SignIn | Passing |
| TC-007-71 | A finished sign-in resets the throttle (version 2, 10/11/2026, under D-036; version 1 counted a right password alone as finished) | An account whose MFA deadline is 30 days away, a throttle row whose delay has run out, then valid credentials | sign in successfully | 200 with `next` `SIGNED_IN`; the throttle row for that username and IP is removed | Integration | F2, ADR-007, D-036 | PlatformOperatorSetupTests.SignIn | Passing (10/11/2026) |
| TC-007-72 | The account is never locked by password failures | An active person account | submit wrong passwords repeatedly | The account remains active; only the username/IP throttle is changed | Integration | F2, ADR-007 | PlatformOperatorSetupTests.SignIn | Passing |
| TC-007-73 | Password backoff doubles when each delay is really waited out (version 2, 19/12/2026, under D-045; version 1 rewrote the stored delay) | An active person account | five wrong passwords are sent from one client IP, the clock moving to the end of each delay before the next | `blocked_until` is 15, 30, 60, 120 and 240 seconds after the corresponding failure, and `failed_count` reaches 5 | Integration | F2, D-045 | PlatformOperatorSetupTests.SignIn | Passing (19/12/2026) |
| TC-007-74 | A sixth failure waits another 240 seconds (version 2, 19/12/2026, under D-045; version 1 expected every sixth attempt to be refused unchecked) | Five failures, and the clock at the end of the fifth delay | a sixth wrong password is sent | Generic 401 `INVALID_CREDENTIALS`; `failed_count` 6 and `blocked_until` 240 seconds later; the account stays active | Integration | F2, D-045 | PlatformOperatorSetupTests.SignIn | Passing (19/12/2026) |
| TC-007-75 | Password throttle state is isolated by client IP (version 2, 10/11/2026, under D-036; version 1 expected 204) | One failed attempt for a username from client IP A | sign in with the same username and valid password from client IP B | 200: the request from IP B is not blocked by IP A's throttle row | API | F2, ADR-007 | PlatformOperatorSetupTests.SignIn | Passing (10/11/2026) |
| TC-007-92 | After five failures the right password works once the delay has run out (version 2, 19/12/2026, under D-045; version 1 expected a refusal until the window passed) | An account whose MFA deadline is 30 days away, and five failures | the right password is sent one second before the fifth delay ends, then again when it ends | The first is 401 `INVALID_CREDENTIALS`; the second is 200 with `next` `SIGNED_IN`, and the throttle row is gone | API | F2, D-045 | PlatformOperatorSetupTests.SignIn | Passing (19/12/2026) |
| TC-007-93 | The count starts over after 15 minutes without a failure | Three password failures, and the clock 15 minutes after the last | a wrong password is sent | `failed_count` is 1 and `blocked_until` is 15 seconds later | Integration | F2, D-045 | PlatformOperatorSetupTests.SignIn | Passing (19/12/2026) |
| TC-007-94 | The count is kept until the 15 minutes are complete | Three password failures, and the clock 14 minutes 59 seconds after the last | a wrong password is sent | `failed_count` is 4 and `blocked_until` is 120 seconds later | Integration | F2, D-045 | PlatformOperatorSetupTests.SignIn | Passing (19/12/2026) |
| TC-007-95 | An attempt during a delay is not a failure | One password failure, and the clock 5 seconds later | a wrong password is sent | Generic 401 `INVALID_CREDENTIALS`; `failed_count`, `last_failed_at` and `blocked_until` are unchanged | Integration | F2, D-045 | PlatformOperatorSetupTests.SignIn | Passing (19/12/2026) |
| TC-007-102 | Wrong first passwords sent together count as one attempt | An active person account and no throttle row | ten wrong passwords are sent at the same moment | All ten are 401 `INVALID_CREDENTIALS`; one throttle row with `failed_count` 1 | API | F2, D-045 | PlatformOperatorSetupTests.SignIn | Passing (19/12/2026) |

## Ticket ER-007, part 2: MFA at sign-in and the way past a backoff

**Goal:** prove items 4, 6 and 7 of `docs/pending-features.md`: after the password comes the MFA code, each code works only once, and a user past their MFA deadline must set MFA up before sign-in finishes; someone backed off on their own PC can sign in with the password and the code together, under its own limit. Sources: PRD F2, D-014, D-028, D-035, D-036, D-037 and D-045.

**Out of scope here:** the facility admin alerts and the audit events of a sign-in (D-037, ER-009), email and passkey codes (D-026) and the PIN unlock.

**Class.** `SignInMfaTests` in `ng.ereach.facilityserver.iam`: API tests through MockMvc against the real context and PostgreSQL, with a clock that starts at 01/11/2026 09:00 UTC and moves only when a case moves it. The account is the first operator, made through the setup endpoint.

| ID | Checks | Given | When | Then | Level | Traces to | Class | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| TC-007-76 | The CSRF token is issued without a session | A client that has never called the server | `GET /api/v1/auth/csrf` | 204; an `XSRF-TOKEN` cookie the client can read | API | F2, D-036 | SignInMfaTests | Passing (10/11/2026) |
| TC-007-77 | With a confirmed method, the password leads only to the code step | A confirmed authenticator and an earlier session from this client | the right password is sent in that session | 200 with `next` `MFA_CODE` and `methods` `["totp"]`; a new session ID; `/auth/session` says `MFA_CODE`; MFA setup answers 403 `ACCESS_DENIED` | API | F2, item 4, D-036 | SignInMfaTests | Passing (10/11/2026) |
| TC-007-78 | The right code finishes sign-in and clears the backoff | A session at `MFA_CODE` after one earlier wrong password | `POST /api/v1/auth/mfa` with the current code | 200 with `next` `SIGNED_IN`; a new session ID; `/auth/session` says `SIGNED_IN` and the username; no throttle row | API | F2, item 4, D-036 | SignInMfaTests | Passing (10/11/2026) |
| TC-007-79 | The confirming code cannot sign in | An authenticator confirmed with the current code, and a session at `MFA_CODE` | the same code is sent at the same moment | 401 `INVALID_CREDENTIALS` | API | F2, D-014, D-036; replaces TC-007-54 | SignInMfaTests | Passing (10/11/2026) |
| TC-007-80 | A wrong code counts in the password backoff | A session at `MFA_CODE` | a wrong code is sent | 401 `INVALID_CREDENTIALS`; the throttle row has one failure and `blocked_until` 15 seconds later | API | F2, D-035, D-036 | SignInMfaTests | Passing (10/11/2026) |
| TC-007-81 | A code without a right password first needs a sign-in | A confirmed authenticator, no session | a right code is sent | 401 `AUTHENTICATION_REQUIRED` | API | F2, D-036 | SignInMfaTests | Passing (10/11/2026) |
| TC-007-82 | Past the deadline with no method, the password leads only to MFA setup | The operator, whose deadline is now, with no method | the right password is sent | 200 with `next` `MFA_SETUP`; `/auth/session` says `MFA_SETUP`; sending a code is 403; MFA setup is 200 | API | F2, D-028, D-036 | SignInMfaTests | Passing (10/11/2026) |
| TC-007-83 | Confirming at the setup step finishes sign-in | A session at `MFA_SETUP` with a pending authenticator | the current code confirms it | 200 `CONFIRMED`; a new session ID; `/auth/session` says `SIGNED_IN` | API | F2, D-024, D-036 | SignInMfaTests | Passing (10/11/2026) |
| TC-007-84 | Before the deadline with no method, the password is enough | No method, a deadline 30 days away | the right password is sent | 200 with `next` `SIGNED_IN` and `mfaRequiredBy` the deadline; `/auth/session` says `SIGNED_IN` | API | F2, D-028, D-036 | SignInMfaTests | Passing (10/11/2026) |
| TC-007-85 | The operator's whole path | The operator has been created | they sign in, set up and confirm the authenticator, then sign in with password and code | Confirmed; the second sign-in reaches `MFA_CODE` and the next step's code signs in; creating another operator is 404 | API | F1 acceptance criterion 1, D-024, D-031, D-036 | SignInMfaTests | Passing (10/11/2026) |
| TC-007-86 | MFA setup and confirmation need a session | The operator has been created, no session | MFA setup and confirmation are called | Each 401 `AUTHENTICATION_REQUIRED`; no `mfa_method` row | API | D-036 | SignInMfaTests | Passing (10/11/2026) |
| TC-007-87 | While backed off, the password and the code together finish sign-in | A confirmed authenticator; a wrong password, so the right password alone is refused | `POST /api/v1/auth/sign-in/mfa` with the password and the current code | 200 with `next` `SIGNED_IN`; `/auth/session` says `SIGNED_IN`; no throttle row | API | F2, item 6, D-036 | SignInMfaTests | Passing (10/11/2026) |
| TC-007-88 | A wrong code with the password counts in its own limit | A confirmed authenticator and one password failure | the password is sent with a wrong code | 401 `INVALID_CREDENTIALS`; `mfa_failed_count` 1 and `mfa_blocked_until` 15 seconds later; `failed_count` still 1 | API | F2, D-036 | SignInMfaTests | Passing (10/11/2026) |
| TC-007-89 | The password-and-code limit doubles when each delay is really waited out, and then stays at 240 seconds (version 2, 19/12/2026, under D-045; version 1 expected the right code to be refused after five failures) | A confirmed authenticator | six wrong codes are sent with the password, the clock moving to the end of each delay before the next; then the right code for the new time, after the sixth delay | Delays of 15, 30, 60, 120, 240 and 240 seconds; the right code is 200 with `next` `SIGNED_IN`; the account stays active | API | F2, D-036, D-045 | SignInMfaTests | Passing (19/12/2026) |
| TC-007-90 | No confirmed method, no way past a backoff | The operator, with no method | the right password is sent with a code | 401 `INVALID_CREDENTIALS` | API | F2, D-025, D-036 | SignInMfaTests | Passing (10/11/2026) |
| TC-007-91 | A used code cannot be used again with the password | An authenticator confirmed with the current code | that code is sent with the password | 401 `INVALID_CREDENTIALS` | API | F2, D-014, D-036 | SignInMfaTests | Passing (10/11/2026) |
| TC-007-96 | The password-and-code count starts over after 15 minutes without a failure | A confirmed authenticator, three wrong codes sent with the password, and the clock 15 minutes after the last | a wrong code is sent with the password | `mfa_failed_count` is 1 and `mfa_blocked_until` is 15 seconds later | API | F2, D-045 | SignInMfaTests | Passing (19/12/2026) |
| TC-007-97 | A failure of either kind postpones the reset of both counts | A confirmed authenticator, three password failures, then one wrong code with the password 10 minutes after the last of them | a wrong password is sent 10 minutes after that wrong code | `failed_count` is 4, not 1 | API | F2, D-045 | SignInMfaTests | Passing (19/12/2026) |
| TC-007-98 | The fifth failure at the code step ends the session | A confirmed authenticator, a session at `MFA_CODE` after four wrong codes, and the clock at the end of the fourth delay | a fifth wrong code is sent | 401 `INVALID_CREDENTIALS`; `failed_count` is 5; `/auth/session` with the same session is 401 `AUTHENTICATION_REQUIRED` | API | F2, D-036, D-045 | SignInMfaTests | Passing (19/12/2026) |
| TC-007-99 | Fewer than five failures keep the session at the code step | A confirmed authenticator, a session at `MFA_CODE` after four wrong codes, and the clock at the end of the fourth delay | the right code for that time is sent | 200 with `next` `SIGNED_IN`; no throttle row | API | F2, D-036, D-045 | SignInMfaTests | Passing (19/12/2026) |
| TC-007-100 | Wrong codes sent together count as one attempt | A confirmed authenticator and a session at `MFA_CODE` | ten wrong codes are sent at the same moment | All ten are 401 `INVALID_CREDENTIALS`; `failed_count` is 1, because the other nine meet the delay | API | F2, D-045 | SignInMfaTests | Passing (19/12/2026) |
| TC-007-101 | Wrong codes with the password sent together count as one attempt | A confirmed authenticator and no failures | ten requests with the password and a wrong code are sent at the same moment | All ten are 401 `INVALID_CREDENTIALS`; `mfa_failed_count` is 1 | API | F2, D-036, D-045 | SignInMfaTests | Passing (19/12/2026) |
| TC-007-103 | Sign-out ends the session on the server | A session at `SIGNED_IN` | `POST /api/v1/auth/sign-out` | 204; that session's `spring_session` row is deleted; `/auth/session` with the old cookie is 401 `AUTHENTICATION_REQUIRED` | API | F2, item 7 | SignInMfaTests | Passing (19/12/2026) |
| TC-007-104 | Sign-out works before sign-in is finished | A session at `MFA_CODE`, then one at `MFA_SETUP` | each signs out | 204 each time, and the old cookie is 401 `AUTHENTICATION_REQUIRED` | API | F2, item 7 | SignInMfaTests | Passing (19/12/2026) |
| TC-007-105 | Sign-out needs a session | No session | `POST /api/v1/auth/sign-out` | 401 `AUTHENTICATION_REQUIRED` | API | F2, item 7 | SignInMfaTests | Passing (19/12/2026) |
| TC-007-106 | Signing out on one PC leaves another PC signed in | The same user signed in on two PCs | the first PC signs out | `/auth/session` is 401 on the first and 200 on the second | API | F2, item 7 | SignInMfaTests | Passing (19/12/2026) |
| TC-007-107 | An unusable account costs the same password check as a real one | A username nobody has, a system account and a suspended account | each signs in, with the password alone and with the password and a code | 401 `INVALID_CREDENTIALS` each time, after exactly one password hash check, so the response time does not reveal which accounts exist | API | F2, D-025 | SignInMfaTests | Passing (19/12/2026) |

## Ticket ER-005: safe retries

**Goal:** a write sent twice is applied once. Sources: PRD section 8, rule 5, ADR-010, D-005 and D-048. The requests create a hospital, the first endpoint behind the filter, as a signed-in platform operator.

| ID | Checks | Given | When | Then | Level | Traces to | Class | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| TC-005-01 | A retried write returns the first answer | A hospital created with a key | the same request is sent again with the same key | 201 with the same `id`, and `Idempotent-Replayed: true`; one facility row | API | Rule 5, ADR-010 | IdempotentWriteTests | Passing |
| TC-005-02 | A write needs a key | A signed-in operator | a hospital is created with no key, then with a key that is not a UUID | 400 `IDEMPOTENCY_KEY_MISSING` each time; no facility row | API | Rule 5, D-005 | IdempotentWriteTests | Passing |
| TC-005-03 | A key belongs to one request | A hospital created with a key | a different body is sent with the same key | 422 `IDEMPOTENCY_KEY_REUSED`; still one facility row | API | Rule 5, D-005 | IdempotentWriteTests | Passing |
| TC-005-04 | A refused request is not remembered | A request refused with 400 `VALIDATION_FAILED` | the corrected body is sent with the same key | 201 | API | ADR-010, D-048 | IdempotentWriteTests | Passing |
| TC-005-05 | Copies sent together are applied once | A signed-in operator | ten copies of one request are sent at the same moment | All ten are 201 with the same `id`; one facility row | API | Rule 5, ADR-010 | IdempotentWriteTests | Passing |
| TC-005-06 | A copy does not wait for ever | Another transaction holds the same key and has not finished | the request is sent, with the wait set to one second | 409 `IDEMPOTENCY_REQUEST_IN_PROGRESS`; no facility row | API | D-005, D-048 | IdempotentWriteTests | Passing |
| TC-005-07 | Stored answers are private to the user and the facility | A stored answer of the operator, with no facility | it is read as another user, as the same user inside a facility, and with no context | No row each time; the operator with no facility sees one | Integration | Rule 1, D-048 | IdempotentWriteTests | Passing |
| TC-005-08 | An expired key can be used again | A hospital created with a key whose row has expired | a different hospital is created with the same key | 201; two facility rows and one stored answer | API | ADR-010, D-048 | IdempotentWriteTests | Passing |

## Ticket ER-006, part 5: creating a hospital

**Goal:** prove item 9 of `docs/pending-features.md`: a platform operator creates a hospital, and nobody else can. Sources: PRD F1, D-018, D-047 and D-048. **Out of scope here:** the audit event (ER-009), clinics (item 10) and deactivation (item 13).

| ID | Checks | Given | When | Then | Level | Traces to | Class | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| TC-006-63 | A platform operator creates a hospital | A signed-in operator | `POST /api/v1/platform/facilities` with every field | 201 with the fields as sent, `status` `active` and a UUIDv7 `id`; the row's `created_by` is the operator | API | F1, rule 19 | CreateFacilityTests | Passing |
| TC-006-64 | The optional details may be left out or blank | A signed-in operator | a hospital is created without a national code, and with a blank address and phone | 201; the four columns are NULL | API | F1 | CreateFacilityTests | Passing |
| TC-006-65 | Only a platform operator creates hospitals | No session; then an operator whose flag is removed after signing in | each tries to create a hospital | 401 `AUTHENTICATION_REQUIRED`, then 403 `ACCESS_DENIED` in the same session; no facility row | API | F1, D-048 | CreateFacilityTests | Passing |
| TC-006-66 | A taken prefix or national code has its own answer | A hospital with prefix IGH and code NG-001 | another is created with IGH, then one with NG-001 | 409 `HOSPITAL_PREFIX_TAKEN`, then 409 `FACILITY_CODE_TAKEN` | API | F1, D-018, D-047 | CreateFacilityTests | Passing |
| TC-006-67 | The LGA must be in the state | LGA LA-ISL in Lagos | a hospital is created in Ogun with LA-ISL, then with an LGA that does not exist | 400 `UNKNOWN_LGA` each time; no facility row | API | F1 | CreateFacilityTests | Passing |
| TC-006-68 | Wrong fields are refused together | A signed-in operator | a blank name, type `hospital`, prefix `gh` and a registration number with no agency are sent | 400 `VALIDATION_FAILED` listing all four fields; no facility row | API | F1, section 10 | CreateFacilityTests | Passing |

## Ticket ER-006, part 6: clinics

**Goal:** prove item 10 of `docs/pending-features.md`: the facility admin adds the clinics of their hospital. Sources: PRD F1, D-049 and D-054. **Out of scope:** renaming a clinic or turning it off (item 11).

| ID | Checks | Given | When | Then | Level | Traces to | Class | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| TC-006-69 | A facility admin adds clinics, and they are listed by name | A facility admin of a hospital with no clinic | they add PAED and GOPD | 201 each, `active`, with the name trimmed; both listed by name, `nextCursor` null | API | F1, section 10, D-054 | ClinicTests | Passing |
| TC-006-70 | Wrong clinic fields are refused together | A facility admin | a lower-case code with a blank name, then a name of 256 characters, are sent | 400 `VALIDATION_FAILED` naming the fields; no clinic | API | F1, section 10 | ClinicTests | Passing |
| TC-006-71 | A clinic code is used once in a hospital, even at the same moment | A facility admin | five requests for GOPD are sent together, then one more | one 201 and four 409; then 409 `CLINIC_CODE_TAKEN`; one clinic | API | F1, D-054 | ClinicTests | Passing |
| TC-006-72 | Two hospitals each have their own GOPD | Facility admins of two hospitals | each adds GOPD | 201 each; each lists only its own | API | F1, rule 1 | ClinicTests | Passing |
| TC-006-73 | Staff list clinics, and only the facility admin adds them | A records officer at the hospital, and the operator with no hospital chosen | each lists and adds | the records officer 200 and 403 `ACCESS_DENIED`; the operator 409 `FACILITY_NOT_CHOSEN` twice | API | F3, D-049, D-054 | ClinicTests | Passing |
| TC-006-74 | A clinic sent twice with one key is made once | A clinic already added with a key | the same request is sent again | the same answer, marked as replayed; one clinic | API | Rule 5 | ClinicTests | Passing |

## Ticket ER-007, part 3: inviting a hospital's first admin

**Goal:** prove the first half of item 14 of `docs/pending-features.md`: the operator makes a joining code for a hospital's first facility admin. Sources: PRD F1 and F2, D-010, D-032 and D-050. **Out of scope here:** accepting the code (item 15), invitations by the facility admin, and the email.

| ID | Checks | Given | When | Then | Level | Traces to | Class | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| TC-007-109 | The operator invites a hospital's first facility admin | A signed-in operator and a hospital | `POST /api/v1/platform/facilities/{id}/invitations` with every field | 201 with `Cache-Control: no-store`, the hospital's name, a code of the form `ereach.local/XXXX-XXXX-XXXX-XXXX` and an expiry 7 days away; the row has the role `facility_admin`, the details as sent and the operator as `created_by` | API | F1, F2, D-050 | InviteFirstAdminTests | Passing |
| TC-007-110 | Only a platform operator uses this invitation | No session; then an operator whose flag is removed after signing in | each invites | 401 `AUTHENTICATION_REQUIRED`, then 403 `ACCESS_DENIED`; no invitation | API | F1, D-048 | InviteFirstAdminTests | Passing |
| TC-007-111 | The hospital must exist | A signed-in operator | an invitation names a hospital that does not exist | 404 `NOT_FOUND` | API | F1 | InviteFirstAdminTests | Passing |
| TC-007-112 | A new invitation replaces the unused one | An unused invitation of a hospital | the operator invites again with another email | 201 with a different code; only the new invitation is live | API | D-050 | InviteFirstAdminTests | Passing |
| TC-007-113 | The operator invites only while there is no current admin | A hospital with a current facility admin | the operator invites, then invites again after that membership has ended | 409 `FACILITY_HAS_ADMIN`, then 201 | API | D-050 | InviteFirstAdminTests | Passing |
| TC-007-114 | Wrong fields are refused together | A signed-in operator and a hospital | a blank name, an email without a domain, and an end date before the start date are sent | 400 `VALIDATION_FAILED` listing the three fields; no invitation | API | F2, section 10 | InviteFirstAdminTests | Passing |
| TC-007-115 | The joining code is kept only as a hash | A signed-in operator and a hospital | the same invitation is sent twice with one `Idempotency-Key` | two different codes; the live row holds the SHA-256 of the second; no stored answer and no log line holds either | API | D-050 | InviteFirstAdminTests | Passing |
| TC-007-116 | An invitation is seen only in its hospital or by its code | An invitation of hospital A | it is read in A, in B, with no context, and with no context but the hash of its code | found, not found, not found, found | Integration | Section 8, rule 1; D-050 | InviteFirstAdminTests | Passing |

## Ticket ER-007, part 4: accepting an invitation

**Goal:** prove item 15 of `docs/pending-features.md`: a person with a joining code makes their own account and belongs to the hospital. Sources: PRD F2, D-010, D-025, D-028 and D-050. **Out of scope here:** joining with an existing account (item 17) and choosing a facility (item 18).

| ID | Checks | Given | When | Then | Level | Traces to | Class | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| TC-007-117 | An invited person makes their own account | An invitation as facility admin | `POST /api/v1/invitations/accept` with the code, a username, a password and a PIN | 201 with `Cache-Control: no-store`, the name, email and phone of the invitation and no secret; one active membership with the invitation's department and dates, one role `facility_admin`, MFA needed at once; the person is the author of each row, and the invitation names them and the time | API | F2, D-010, D-028 | AcceptInvitationTests | Passing |
| TC-007-118 | The new person signs in and must set up MFA | A person who just accepted as facility admin | they sign in with the chosen username and password | 200 with `next` `MFA_SETUP` | API | F2, D-028 | AcceptInvitationTests | Passing |
| TC-007-119 | A code may be typed loosely | An invitation | its 16 characters are sent alone, in small letters with spaces for dashes, and O for 0 and L for 1 | 201 | API | D-050 | AcceptInvitationTests | Passing |
| TC-007-120 | A code that cannot be used has one answer | An unknown code, a malformed one, an expired one, a replaced one and a used one | each is sent | 422 `JOINING_CODE_INVALID` each time with the same detail; no new account | API | F2, D-050 | AcceptInvitationTests | Passing |
| TC-007-121 | A taken username does not use the code up | An invitation, and an account `amina.bello` | the code is sent with `Amina.Bello`, then with a free username | 409 `USERNAME_TAKEN` without repeating the name, then 201 | API | D-025, D-050 | AcceptInvitationTests | Passing |
| TC-007-122 | Someone with an account joins another way | An invitation to the email of an existing account | the code is sent with a new username | 409 `ACCOUNT_EXISTS`; no new account; the code is still unused | API | D-025 | AcceptInvitationTests | Passing |
| TC-007-123 | A code sent several times at once works once | An invitation | five requests with the same code and different usernames arrive together | one 201 and four 422 `JOINING_CODE_INVALID`; one new account and one membership | API | F2, D-050 | AcceptInvitationTests | Passing |
| TC-007-124 | Wrong fields are refused together, and nothing secret is logged | An invitation | a username with a space, a password of 9 characters and a PIN of 3 digits are sent, then a right request | 400 `VALIDATION_FAILED` listing the three fields, then 201; no code, password or PIN in the log | API | F2 | AcceptInvitationTests | Passing |
| TC-007-133 | The longest username can sign in | A person who accepted with a username of 40 characters | they sign in | 200; the session is stored under the account's ID, because the column for the principal holds 100 characters | API | F2, usernames | AcceptInvitationTests | Passing |

## Ticket ER-007, part 5: choosing a facility

**Goal:** prove items 18 and 19 of `docs/pending-features.md`: a person works in one hospital at a time, can switch, and never saves into the wrong one. Sources: PRD F1 and F2, ADR-007 and D-051. No endpoint works inside a facility yet, so the tests add a small clinic endpoint of their own. **Out of scope here:** roles (ER-008) and the audit event (ER-009).

| ID | Checks | Given | When | Then | Level | Traces to | Class | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| TC-007-125 | A person sees the hospitals they can work in | A person with current memberships at two hospitals, and one each that is suspended, has ended, has not started, or is at a deactivated hospital | `GET /api/v1/auth/session` after sign-in | the two hospitals by name, and none chosen | API | F2, D-051 | SelectFacilityTests | Passing |
| TC-007-126 | Choosing a hospital replaces the session ID | A finished sign-in and a membership at Isolo | `POST /api/v1/auth/select-facility` with Isolo | 200 with Isolo as the chosen hospital; a new session ID; the old one gets 401 | API | F2, D-051 | SelectFacilityTests | Passing |
| TC-007-127 | Work happens in the chosen hospital only | Memberships at Isolo and Ikorodu, with one clinic in each | the person chooses Isolo, reads and adds a clinic, then chooses Ikorodu and reads | Isolo's clinics only, the new one in Isolo; then Ikorodu's only | API | F2, D-051 | SelectFacilityTests | Passing |
| TC-007-128 | A hospital the person cannot work in cannot be chosen | Memberships that are suspended, ended, not started, or at a deactivated hospital; a hospital with no membership; an unknown ID | each is chosen | 404 `NOT_FOUND` each time with the same detail; none chosen | API | F2, D-051 | SelectFacilityTests | Passing |
| TC-007-129 | A save from a tab still on another hospital is refused | A screen loaded under Isolo, after the session switched to Ikorodu | it saves with `X-Facility-Context` of Isolo, then without the header | 409 `FACILITY_CHANGED`, then 400 `FACILITY_CONTEXT_MISSING`; nothing saved | API | F2, D-051 | SelectFacilityTests | Passing |
| TC-007-130 | Hospital work needs a chosen hospital; operator work does not | A finished sign-in with no hospital chosen | a clinic is read, then a hospital is created | 409 `FACILITY_NOT_CHOSEN`, then 201 | API | F2, D-051 | SelectFacilityTests | Passing |
| TC-007-131 | A membership that ends stops the very next request | A person working in Isolo, also a member of Ikorodu | the Isolo membership is suspended | the next request is 403 `FACILITY_ACCESS_ENDED`; the session shows none chosen and only Ikorodu, which can be chosen | API | F2, D-051 | SelectFacilityTests | Passing |
| TC-007-132 | Only a finished sign-in chooses a hospital | No session; then a session at `MFA_CODE` of a person with a membership | each chooses the hospital | 401 `AUTHENTICATION_REQUIRED`, then 403 `ACCESS_DENIED`; the session at `MFA_CODE` lists no hospitals | API | F2, D-051 | SelectFacilityTests | Passing |

## Ticket ER-008, part 1: the role check

**Goal:** prove that written policies decide what each role may do. Sources: PRD F3, ADR-008 and D-052. **Out of scope here:** policies as SQL conditions for lists, purpose, care relationships, and recording the policy set (ER-009).

| ID | Checks | Given | When | Then | Level | Traces to | Class | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| TC-008-01 | No matching policy means no | A policy that allows action A to role R | R, another role, and nobody at all ask for A; then R asks for B | yes, no, no; no | Unit | F3 | PolicySetTests | Passing |
| TC-008-02 | A deny beats an allow | One policy allowing A to R, and one denying A to S | someone with R asks for A, then someone with R and S | yes, then no | Unit | F3 | PolicySetTests | Passing |
| TC-008-03 | A policy that cannot be used stops the start | A policy with an unknown key, an unknown condition, an unknown effect, a role that does not exist, no condition, or no action; then two with one id | each set is read | an error that names the file, every time | Unit | F3, ADR-008 | PolicySetTests | Passing |
| TC-008-04 | The release's policies give each role exactly its actions | The policy files of this release | every known role asks for every action | only `platform_operator` may `facility.create` and `facility.invite_first_admin`; only `facility_admin` may `invitation.create` | Unit | PRD section 4, F3 | PolicySetTests | Passing |
| TC-008-05 | No endpoint is forgotten | The running server | every endpoint except sign-in, set-up and accepting an invitation is listed | each declares an action, and a policy allows that action to someone | API | F3, ARCHITECTURE rule 6 | EndpointPermissionTests | Passing |

## Ticket ER-007, part 6: invitations by the facility admin

**Goal:** prove the second half of item 14 of `docs/pending-features.md`: a facility admin invites staff to the hospital they are working in. Sources: PRD F2, D-010, D-012, D-050 and D-052.

| ID | Checks | Given | When | Then | Level | Traces to | Class | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| TC-007-134 | A facility admin invites a clinician | A facility admin working in Isolo | they invite a nurse with a licence, and the nurse accepts and signs in | 201 each time; membership and role `nurse` in Isolo; a profile with cadre `nurse`, body `NMCN`, the number and the specialty; MFA needed in 30 days, so sign-in finishes at once | API | F2, D-012, D-028, D-052 | InviteStaffTests | Passing |
| TC-007-135 | Only a facility admin invites staff | No session; the operator with no facility; a records officer working in Isolo | each invites | 401 `AUTHENTICATION_REQUIRED`; 409 `FACILITY_NOT_CHOSEN`; 403 `ACCESS_DENIED`; no invitation | API | F2, F3, D-052 | InviteStaffTests | Passing |
| TC-007-136 | A removed role stops the very next request | A facility admin who has just invited someone | their role is removed and they invite again in the same session | 403 `ACCESS_DENIED` | API | F2, F3 | InviteStaffTests | Passing |
| TC-007-137 | The licence must fit the roles | A facility admin | they invite a doctor without a licence, a nurse with a doctor's licence, a cashier with a licence, someone with no role, and someone with the role `platform_operator` | 400 `VALIDATION_FAILED` each time, naming the field | API | F2, D-009, D-052 | InviteStaffTests | Passing |
| TC-007-138 | Inviting a person again replaces only their own invitation | Unused invitations of two people | one of them is invited again | their first code is refused; their second and the other person's work | API | D-050 | InviteStaffTests | Passing |
| TC-007-139 | A member, or a licence of someone else, is refused | A nurse who works at Isolo | they are invited again; then another nurse is invited with the same licence number | 409 `ALREADY_MEMBER`, then 409 `LICENCE_TAKEN` | API | F2, D-012, D-052 | InviteStaffTests | Passing |
| TC-007-140 | Two invitations with one licence make one account | Two unused invitations that name the same licence | both are accepted | 201, then 409 `LICENCE_TAKEN`; the second has no account, and their code is unused | API | D-012, D-052 | InviteStaffTests | Passing |
| TC-007-141 | A person can hold several roles | A facility admin | they invite someone as `cashier` and `data_protection_lead`, who accepts and signs in | both roles; `MFA_SETUP` at once, because one role is elevated | API | F2, D-028 | InviteStaffTests | Passing |

## Ticket ER-007, part 7: joining with an existing account

**Goal:** prove item 17 of `docs/pending-features.md`: someone with an account joins another hospital on the same server. Sources: PRD F2, D-010 and D-053.

| ID | Checks | Given | When | Then | Level | Traces to | Class | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| TC-007-142 | A person works at a second hospital with the same account | A nurse working in Isolo, invited by Ikorodu with the same licence | they join with the code and their PIN | 200; both hospitals listed, Isolo still chosen; a new session ID, and the old one refused; one account and one profile; they can choose Ikorodu; the code does not work again | API | F2, D-010, D-053 | JoinFacilityTests | Passing |
| TC-007-143 | The third wrong PIN ends the session | A nurse with a working code | they send a wrong PIN three times | 422 `INVALID_PIN` twice, then 401 `AUTHENTICATION_REQUIRED`; the session is gone; after signing in again the code works | API | F2, D-053 | JoinFacilityTests | Passing |
| TC-007-144 | Wrong PINs sent together get no extra tries | A nurse signed in on two PCs | ten wrong PINs are sent together from the first; then the right PIN from the second | exactly two 422, and eight 401; the second is 401 too, until a full sign-in | API | F2, D-053 | JoinFacilityTests | Passing |
| TC-007-145 | An invitation is for one person | A code for another person's email, and a code that does not exist | a nurse joins with each | 409 `INVITATION_FOR_SOMEONE_ELSE`, then 422 `JOINING_CODE_INVALID`; the first code still works for its owner | API | D-025, D-053 | JoinFacilityTests | Passing |
| TC-007-146 | A role that needs MFA at once waits for it | A nurse without MFA, signed in on two PCs, invited as `facility_admin` | they join | stage `MFA_SETUP`; choosing a hospital is 403; the other session is gone; after MFA setup they can choose it | API | D-028, D-053 | JoinFacilityTests | Passing |
| TC-007-147 | Coming back brings back no old role | A cashier whose membership at Isolo has ended, invited there again as `records_officer` | they join | one live membership with only `records_officer`; the old membership and role are kept, marked deleted | API | F2, D-053 | JoinFacilityTests | Passing |
| TC-007-148 | A member cannot join twice | An unused invitation to a hospital where the person has since become a member | they join | 409 `ALREADY_MEMBER`; the code is unused | API | D-053 | JoinFacilityTests | Passing |
| TC-007-149 | An account has one licence | A nurse invited with another licence number | they join | 409 `LICENCE_DIFFERS`; no membership; the code is unused | API | D-012, D-053 | JoinFacilityTests | Passing |
| TC-007-150 | Only a finished sign-in joins | No session, and a session that still needs its MFA code | each joins | 401 `AUTHENTICATION_REQUIRED`; 403 `ACCESS_DENIED` | API | F2, D-036 | JoinFacilityTests | Passing |
| TC-007-151 | The operator can be a hospital's first admin | The operator, with MFA, who invites themselves | they join with the same account | stage `SIGNED_IN`; they choose the hospital and invite staff there, and can still create hospitals | API | D-009, D-050, D-053 | JoinFacilityTests | Passing |

## Ticket ER-009, part 1: audit events

**Goal:** prove item 30 of `docs/pending-features.md`: the system records every sign-in, change and refusal. Sources: PRD F4, ADR-009 and D-055.

| ID | Checks | Given | When | Then | Level | Traces to | Class | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| TC-009-01 | No endpoint that writes is forgotten | Every writing endpoint of the server, with the event it should leave | each is used once | every one leaves its event; a new writing endpoint with no event listed fails the test | API | F4, D-055 | AuditEventTests | Passing |
| TC-009-02 | The events of one sign-in can be joined | An admin who signed in and chose a hospital | they add a clinic | both events and the sign-in carry one ID, which is not the session ID | API | F4, D-055 | AuditEventTests | Passing |
| TC-009-03 | An event says who, where, what and why | An admin at their hospital | they add a clinic | the event holds the person, their role, the clinic, the policy and its stored version, and the PC address | API | F4, ADR-008 | AuditEventTests | Passing |
| TC-009-04 | A failed sign-in names the account only when there is one | An account, and a username nobody has | each is tried with a wrong password | two events by `SIGN_IN`; only the first names an account | API | F2, D-055 | AuditEventTests | Passing |
| TC-009-05 | A stopped sign-in is recorded | An admin with an authenticator app | somebody types the password and stops at the code | one `session.password_accepted` event and no sign-in event | API | D-055 | AuditEventTests | Passing |
| TC-009-06 | Every refusal leaves one event | A nurse at one hospital | they choose another hospital, add a clinic, and come back after their membership ended | one event for each, with the reason | API | F4, D-051, D-052 | AuditEventTests | Passing |
| TC-009-07 | A change that fails leaves no event | A clinic GOPD | GOPD is added again, and a transaction that wrote an event rolls back | one event, from the first clinic | API | F4 | AuditEventTests | Passing |
| TC-009-08 | A repeat leaves no second event | A hospital created with a key | the same request is sent again | the number of events is unchanged | API | D-048, D-055 | AuditEventTests | Passing |
| TC-009-09 | Events cannot be changed | The application's database user | it updates or deletes an event, or the stored policies | the database refuses with a permission error | Database | F4, ADR-009 | AuditEventTests | Passing |
| TC-009-10 | Hospitals are kept apart | A clinic added at Isolo | Ikorodu looks for the event, and writes one for Isolo or in another person's name | nothing found; both writes refused | Database | F4, D-055 | AuditEventTests | Passing |
| TC-009-11 | Nothing secret or typed reaches the trail | A nurse with a code for a second hospital | a wrong PIN, a wrong phone code, and a password typed as the username | each leaves an event, and no password, PIN, code, email, name or typed username is in any | API | F4, D-055 | AuditEventTests | Passing |
| TC-009-12 | A policy cannot change under the same version | The agreed list in `policies.lock` | the same list is made from the policies | they are equal | Unit | F3, D-052 | PolicyVersionTests | Passing |
| TC-009-13 | The version follows the content | One policy | its line endings change, and then its content | the same version, then a new one | Unit | ADR-008, D-055 | PolicyVersionTests | Passing |
| TC-009-14 | An upgrade signs nobody out | A signed-in person as the release before stored them | this release reads them | the same person, without a sign-in ID | Unit | D-055 | SignedInUserTests | Passing |

## Traceability

Every PRD rule or feature a ticket touches should be proved by at least one case. A rule with no case is a gap; a case with no rule is either a missing requirement or a case that should not exist.

| PRD source | What it requires | Proved by |
| --- | --- | --- |
| Section 7, repository layout | `shared` is a module of the build, holding production code only | TC-004-01, TC-004-02 |
| Rule 4 | IDs are UUIDv7, made in the application, wrapped in a typed record per entity | TC-004-03 to TC-004-10 |
| Rule 8 | Money is whole kobo in a `long`, never floating point | TC-004-11, TC-004-12, TC-004-15, TC-004-18 to TC-004-21 |
| F13, pricing step 6 | Co-payment is `(amount × bps + 5000) / 10000` | TC-004-13, TC-004-14, TC-004-16, TC-004-20 |
| F13, pricing step 7 | Patient share plus payer share equals the amount | TC-004-17 |
| Section 8, rule 1; F1 | Every facility table is guarded by row-level security, and every transaction carries its facility and user | TC-006-01 to TC-006-13, TC-006-18, TC-006-29 to TC-006-55 |
| F1, Batch 2 V2 | The facility, clinic, setting and reference tables enforce their own rules | TC-006-14 to TC-006-28 |
| Section 8, rule 19; ADR-018 | Every write has a named author, filled in by the database | TC-006-56 to TC-006-60 |
| F1, section 9 | Setting values are stored as JSON and read back unchanged | TC-006-61 |
| Section 8, rule 5; ADR-010 | A write sent twice is applied once | TC-005-01 to TC-005-08 |
| F1, creating a hospital | Only a platform operator creates one, with a unique prefix and national code | TC-006-62 to TC-006-68 |
| F1 step 3; D-054 | The facility admin adds clinics; staff list them | TC-006-69 to TC-006-74 |
| F1 step 2; D-010, D-050 | The operator invites a hospital's first facility admin with a single-use code kept only as a hash | TC-007-109 to TC-007-116 |
| F2 step 3; D-010, D-025, D-050 | An invited person makes their own account, membership and roles with a code that works once | TC-007-117 to TC-007-124 |
| F2, memberships and facility switch; D-051 | A person works in one facility at a time, only while the membership is current, and a stale tab cannot save into another | TC-007-125 to TC-007-132 |
| F3; ADR-008; D-052 | Every endpoint declares an action, and only a written policy allows it | TC-008-01 to TC-008-05, TC-007-135, TC-007-136 |
| F2 steps 1 and 2; D-052 | A facility admin invites staff, with the licence each clinical role needs | TC-007-134 to TC-007-141 |
| F2 step 3; D-053 | Someone with an account joins another facility with a code and their PIN | TC-007-142 to TC-007-151 |
| F4; ADR-009; D-055 | Every change, refusal and sign-in leaves one event that cannot be changed and holds no secret | TC-009-01 to TC-009-11, TC-009-14 |
| F3; ADR-008; D-055 | A policy cannot change without a new version | TC-009-12, TC-009-13 |
| Section 10; ADR-019 | Every error is one RFC 9457 shape with a stable code, and nothing internal leaks | TC-004B-01 to TC-004B-07 |
| F1, installer step; D-008 | The first platform operator is created only while none exists, by the INSTALLER actor | TC-007-25, TC-007-34, TC-007-42 to TC-007-45, TC-007-59 |
| F2, passwords and PINs; ADR-007 | Passwords of 10 or more characters and 4 to 6 digit PINs, kept only as Argon2id hashes, never logged | TC-007-26, TC-007-36 to TC-007-39, TC-007-57, TC-007-58 |
| F2, usernames | Unique, stored lower case, 3 to 40 allowed characters | TC-007-27, TC-007-28, TC-007-35, TC-007-40, TC-007-41 |
| D-009, ADR-021 | Being an operator is an account flag; a system account never has it; an operator sees no facility data | TC-007-25, TC-007-30, TC-007-32, TC-007-33, TC-007-43 |
| D-013, D-014; F2, MFA | TOTP with SHA-1, 6 digits, 30 seconds, one step of drift, no code twice, secret encrypted with AES-256-GCM | TC-007-01 to TC-007-24, TC-007-46 to TC-007-56, TC-007-60 |
| D-021, D-022 | Usernames stored as typed and unique ignoring case; every person has a lower-case email used once | TC-007-27, TC-007-35, TC-007-40, TC-007-41, TC-007-62 to TC-007-64 |
| D-024, D-029, D-031 | Setting up a new server is three setup endpoints, closed once the operator's MFA is confirmed | TC-007-42, TC-007-44, TC-007-45, TC-007-50, TC-007-59 to TC-007-61 |
| D-026 | All three MFA methods can be chosen; unbuilt ones answer 501 | TC-007-56 |

## Sources

- [Gherkin reference](https://cucumber.io/docs/gherkin/reference/), Cucumber: Given, When, Then, Scenario Outline and Examples tables
- [Given When Then](https://martinfowler.com/bliki/GivenWhenThen.html), Martin Fowler: origin in behaviour-driven development and Specification by Example
- [Three Amigos](https://www.agilealliance.org/glossary/three-amigos/), Agile Alliance: business, development and testing agree on the work before it starts
- [Test case anatomy reference](https://tessl.io/registry/testland/test-case-anatomy-reference): the nine test-case fields it attributes to ISO/IEC/IEEE 29119-3 (the standard itself is paywalled and was not read directly)
- [Definition of Done, User Stories and Acceptance Criteria](https://agilepainrelief.com/blog/definition-of-done-user-stories-acceptance-criteria/), Agile Pain Relief: acceptance criteria per story versus one Definition of Done for all work
