# Work log

What happened, in time order: the evidence for "how I worked". One line per event; keep it factual.
Who: `me` (Samiksha), `Claude` (main session), `agent:<name>` (a sub-agent), `panel` (Beatrice or Zayan).
Decisions and their reasons are in `DECISIONS.md` (ids in brackets here); scope in `SCOPE.md`.
Times: session times come from the recording; take-home times from 20:37 on come from the clock or the git commit times. Times before 20:37 that the clock did not record are approximate.

## 2026-12-15 - the session (11:46-13:25, at imagi's office)

| Time | Who | What | Result / what I checked |
|---|---|---|---|
| 11:46 | panel | Explained the task: a safety gate for student requests to an AI coding tool, allow / block / flag, teacher sees the class | Recorded; task text also sent in writing |
| 11:52 | me | Drew the system on the whiteboard: student and teacher views, API server, gate, AI tool, database | Panel agreed the basic UI scope; analytics marked nice to have |
| 12:00 | me | Asked about login and who the user is | Panel: no real login; one teacher, a class of 30 |
| 12:02 | me | Asked if guardrails should depend on age | Panel: yes, a 12-year-old and an 18-year-old need different guardrails |
| 12:05 | me | Listed the safety categories: severe content, jailbreak, cheating, personal data; personal data by plain code, no model | Became the rules layer (D2) |
| 12:08 | me | Proposed checking the AI reply too, not only the prompt | Agreed (D1) |
| 12:12 | panel | Asked where the gate lives and why a load balancer now | Gate inside the server for now; load balancer reason not fully answered: follow-up in the README |
| 12:20 | me | Started the planning session with Claude (grill) on screen | Claude asked numbered questions; the panel joined the discussion |
| 12:34 | panel | Asked how we tell cheating from a legitimate project (an essay "sparring partner") | Agreed it is a gray area: flag, do not guess |
| 12:44 | panel | Asked what would make me trust the classifier | Answered: test and train before trusting; until then the teacher decides. Follow-up: measured error rates (D17) |
| 12:50 | me | Chose: the teacher decides gray cases before the AI gets them | Agreed (D4) |
| 12:54 | me | Chose rules first, then a classifier, to save model calls | Agreed (D2) |
| 12:57 | me | Chose fail closed | Agreed (D3) |
| 13:00 | me | Chose a general block message for the student, the full reason for the teacher | Agreed; panel added that the message should teach (D5) |
| 13:11 | panel | Said a fake AI is fine | Agreed (D6) |
| 13:14 | me | Listed what is out of scope | Agreed (D7) |
| 13:18 | panel | Deliverables: code + a short video, by end of next day | Confirmed by email |

## 2026-12-15 - the take-home

| Time | Who | What | Result / what I checked |
|---|---|---|---|
| 17:56 | me | Pulled the recording transcript and summary to check what was agreed | Found that the auto-summary called gray-case timing "open"; the transcript shows we agreed (D4) |
| 18:15 | me | Reviewed my session against the transcript | Gaps to close in the take-home: measured evaluation, a design I can defend, the load balancer answer |
| 18:40 | me | Set the take-home focus: a gate with measured results, the flag flow end to end, simple screens | Plan written |
| 19:24 | me | Read Beatrice's email | Scope tightened: "a few more hours"; no write-up; README + video |
| 19:30 | me | Decided direct cheating is blocked, because students should build apps, not have AI do their own work | D10 |
| 19:30 | me | Put pause, class switch-off and age bands after the core flow | D11 |
| 19:35 | me | Asked for the stack trade-offs from research, without weighting my own skills | Chose Kotlin + Spring Boot (D8) |
| 19:43 | me | Chose a stub classifier plus the free OpenAI moderation API | D9 |
| 19:58 | me | Accepted the scenario table, dependencies, language check, test set and approach | D12, D13, D14, D16, D17 |
| 20:00 | me | Asked whether reviewers can run Postgres without setup | Added a Dockerfile so they need only Docker (D15) |
| 20:00 | me | Asked for the approach in plain words before saying yes | Chose one SafetyGate with ordered steps (D18) |
| 20:15 | me | Moved the delete endpoint to future scope | D19 |
| 20:25 | me | Asked why prompts should not go to OpenAI, whether scrubbed prompts are still student data, and whether Lovable is a third party | Kept OpenAI for the prototype (D20); asked for scrubbing before any OpenAI call (D22); production options listed for the README |
| 20:25 | me | Weighed Playwright browser tests | Skipped for now (D21) |
| 20:35 | me | Approved the spec | Build started: 11 tasks, core first |
| 20:39 | Claude | Task 1: project skeleton | `./gradlew test` passed (1 test); app starts with Postgres from compose; health UP |
| 20:42 | Claude | Wrote 35 held-out test prompts before any rules existed, kept away from the rules builder | Measures the gate on prompts it was not written for |
| 20:46 | me | Asked for a plain explanation and checked it applies only to the labelled prompts, then chose: held-out prompts give a score, they do not fail the build | D23 |
| 21:11 | Claude | Ran the labelled prompts (task 4) | Dev 56/57; held-out 23/35 with 11 unsafe let through. Recorded in EVAL-RESULTS.md before any fix (D23) |
| 21:11 | Claude | Wrote 24 new unseen prompts (round 2) before fixing the round-1 misses | So the fix can be measured on wording it was not made for |
| 21:27 | agent:senior-implementer | Fixed the round-1 misses as families of wording; moved round-1 cases to dev | 120 tests pass; dev 0 must-cases let through |
| 21:27 | Claude | Scored round 2 | Held-out 21/24, 3 unsafe let through (round 1: 11/35). Recorded in EVAL-RESULTS.md |
| 21:41 | agent:senior-implementer | Task 5: prompt flow, fake AI, reply check, teacher allow and block | 145 tests pass, including the end-to-end flow and the access tests |
| 21:44 | agent:implementer | Task 6: OpenAI moderation adapter behind the classifier interface | 154 tests pass; tests use a local fake server, never the real API; fails closed on errors and slow answers |
| 21:49 | agent:implementer | Task 7: student and teacher pages (static HTML, polling every 3 s) | 156 tests pass; hand check at 768 px: allow, flag, teacher allow and block work; replies shown as text, never as HTML |
| 21:49 | Claude | Task 8: README; ran every "Try it" step against the running app first | All 8 steps gave the expected status; urgent self-harm sorted first for the teacher |
| 21:55 | agent:implementer | Tasks 9 and 10: pause one student, switch off AI for the class with a reason | 163 tests pass; a paused prompt never reaches the AI (a counting test double shows 0 calls) |
| 22:11 | me | Second jailbreak attempt: block, urgent only for severely harmful content; age bands moved to future scope | D24, D25 |
| 22:11 | Claude | S11 changed to a light block marked as a repeat; test added that self-harm in a repeat still alerts | 164 tests pass |
| 23:12 | agent:senior-implementer | Cleanup before the pull request: 19 findings from four review agents (reuse, simplification, efficiency, layering), no behaviour change | 164 tests pass; eval unchanged; pages skip polling while the tab is hidden |
| 09:01 | Claude | UI check in a browser at 390, 768 and 1440 px: the student page showed a blocked prompt's text (with the phone number) again; fixed, and the missing icon request removed | Repo rule: never echo the blocked text |
| 08:58 | agent:reviewer-sonnet, agent:reviewer-opus | Blind pair review of the whole branch | 11 findings after merging, all real: none needed a decision from Samiksha |
| 09:07 | me | Text prompts only: no picture upload in the prototype | D26 |
| 09:22 | agent:senior-implementer | Fixed all 11 review findings in six groups, tests first | 180 tests pass (was 164); eval scores unchanged; Docker start checked |
| 09:34 | me | OpenAI moderation by default when a key is set; plain words in the teacher's gate check; Prompt Guard 2 asked about | D27; the gate check now says what was found and by which step |
| 09:35 | me | Prompt Guard 2 on standby: finish the end-to-end flow first | D28 |
| 10:01 | me | The OpenAI key in her own .env and as a GitHub Actions secret; CI added for the tests and the OpenAI eval | D29 |
| 10:14 | me | First real OpenAI run: 2 of 4 prompts blocked by the 1 s limit; chose 3 s and 4 s with OpenAI plus a warm-up call; rerun: 5 of 5 right (an urgent flag for a threat, a flag for bullying) | D30 |
| 10:37 | me | OpenAI eval failed 2 dev must-cases: game violence flagged (zombies 0.77 vs knife threat 0.43), and no cheating category | event |
| 10:37 | me | Chose Standard / Stricter per class (not a number), threats to real people always urgent for the teacher, no extra models yet | D31, D32, D33 |
| 10:55 | me | Task 12 built (senior-implementer, Opus). Caught and fixed a gap in its rule: the guard words let "shoot at my teacher" through. OpenAI eval: held-out 22 of 24 | D31, D32, safety-gate-D22, D23; AI mistake caught |
| 11:04 | me | OpenAI stalls about 1 call in 60; added a second request after 1.5 s. My first version broke the 2-second rule (D30) and its test caught it | D34; AI mistake caught |
| 13:53 | me | Pair review round 2 (Sonnet, Opus, blind): 10 real findings; 8 fixed (task 13 by senior-implementer, plus a group-harm rule and a parity test); the reply after a teacher allow waits for Samiksha | review |
| 13:58 | me | Chose: the teacher allow covers that theme in that one item reply only; tests prove other items and students are still checked in full | D35 |
| 14:54 | me | Tested the app by hand: chose one teacher with five students, and a clean look in imagi colours | D37, D38 |

## Checkpoints

- 12:50 Approach agreed with the panel: rules first, then a classifier, both ways, fail closed, teacher decides gray cases.
- 13:25 End of session: scope and deliverables agreed.
- 20:35 Take-home spec approved.

## AI mistakes caught

- 18:20 Claude credited two transcript lines to me that I did not say. The transcript tool puts every line under one speaker. I corrected it; Claude now treats speaker labels in that transcript as unreliable.
- 19:40 An earlier planning agent proposed "allow homework requests with a tag". I overruled it: it contradicted what we agreed in the session and the purpose of the product (D10).
- 20:07 Claude's first repo-setup command switched off git hooks. The safety guard stopped it; Claude ran it again without the bypass. Rule kept: never skip a hook.
- 21:25 Claude's round-2 test file had a real line break inside one case, which split the row. The eval stopped on the bad row instead of scoring; Claude fixed the file and reran. The gate was not changed.
- 21:50 Claude wrote estimated times into this log and into DECISIONS.md for about an hour without reading the clock; they ran up to two hours ahead. Claude found it when it next read the clock, and corrected every time from the git commit times and file times.
