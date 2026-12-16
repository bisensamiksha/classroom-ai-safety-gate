# Decisions

One entry per decision, newest at the bottom. Samiksha makes every decision; Claude records it.
Status: `agreed` (with Beatrice and Zayan), `mine` (taken alone), `revisit` (may change), `ruling (Claude)`, `replaced by <id>`.
Ids: `D<n>` before any ticket; `<ticket>-D<n>` inside a ticket, so parallel tickets never clash.
"Why" holds Samiksha's own words where she gave them; "accepted recommendation" marks a reason she accepted from Claude's proposal.
**Video** marks a change from the plan agreed in the session: explain it in the video.

## Future scope (for the video)

What comes next, and why it waits. Each line names the decision behind it.

- **Teacher safety levels, growing:** age bands (middle school, high school) as more named levels, each only stricter than a fixed school floor. The floor (self-harm, sexual content about minors, threats to people) never moves (D25, D31).
- **Free local models for what OpenAI misses:** Prompt Guard 2 for jailbreaks (D28); a guard model with our own categories (for example Llama Guard with an "academic cheating" category) for gray cheating (D33). Samiksha decides when.
- **Student text stays inside imagi:** a self-hosted safety model in place of the OpenAI call, and the teacher deciding the unclear cases (D20, D21).
- **Keys in production:** a separate key in a secrets manager, never a file (D29).
- **Real login:** rostering (Edlink, Google Classroom), then a strict session cookie and CSRF tokens (security review note).
- **Delete a student's data** on a teacher's request, and a retention job (D19, O5).
- **Teacher alerts:** acknowledge an urgent alert, live push in place of polling every 3 seconds, the last 5 messages as context for the gate (D11).
- **Pictures and files:** a classifier that reads images (D26).
- **Browser tests** with Playwright as a separate command (D21).
- **Scale:** a load balancer, Redis for shared rate limits, a database replica (O7).
- **Analytics** for teachers and schools (O4).

## Agreed in the session (2026-12-15, 11:46-13:25)

## D1 - Check both ways: the prompt and the AI reply

- When: 12:08, in session
- Chose: the gate checks each student prompt before the AI gets it, and each AI reply before the student gets it.
- Why: a safe prompt can still get an unsafe reply: "what if something which we do not want to show to the students" comes back from the AI.
- Status: agreed

## D2 - Rules first, then a classifier

- When: 12:54, in session
- Options:
  - A. Rules only - pro: fast, explainable / con: misses meaning and gray cases.
  - B. Model only - pro: understands meaning / con: cost, speed, and a model can be fooled by simple tricks.
  - C. Rules first, then the model on what the rules did not block.
- Chose: C
- Why: "we don't want to unnecessarily let the model use our tokens and processing power": clear cases stop at the rules; the model sees only what is left.
- Would change if: the model becomes cheap and fast enough to run on everything in parallel.
- Status: agreed

## D3 - Fail closed

- When: 12:57, in session
- Chose: a crash, a timeout, or a text that is too long gives "block", never "allow".
- Why: "I don't want the request to go through without the safety gate." Safety is not negotiable; an error must never let a prompt through.
- Status: agreed

## D4 - Gray cases: the teacher decides before the AI gets the prompt

- When: 12:50, in session
- Options:
  - A. The teacher approves every prompt - pro: safest / con: 30 prompts waiting for the teacher.
  - B. The gate allows and blocks the clear cases; only unclear (flagged) prompts wait for the teacher.
  - C. Let gray prompts through and let the teacher review the project before it is published.
- Chose: B
- Why: the gray area will always be there; until the model is tested and trusted, a person decides the unclear cases. Teacher review can shrink as trust grows. Teachers also need time to trust the technology.
- Would change if: the labelled test set shows the classifier is reliable on gray cases.
- Status: agreed

## D5 - Block message: general for the student, full reason for the teacher

- When: 13:00, in session
- Chose: the student sees a short, kind message that teaches safe use (for example "do not share personal information"), without the rule that matched. The teacher sees the category and the full reason.
- Why: "students are smart, they can find their way around": naming the exact rule teaches them how to rephrase past it. Beatrice added: it is an educational product, so the student still gets feedback that teaches responsible AI use.
- Status: agreed

## D6 - Fake AI and fake login

- When: 13:11, in session
- Chose: a mocked AI provider with fixed replies and test triggers (unsafe reply, slow reply, error); a fake login where you pick a seeded user. The server still checks access on every call.
- Why: the panel said a real provider and real logins are not needed; the time goes to the gate. Access rules are still real, so they are still tested.
- Status: agreed

## D7 - Out of scope

- When: 13:14, in session
- Chose: no real AI provider, real login, styling, languages other than English, images and files, admin across schools, data retention, analytics.
- Why: the priority is the allow, block and flag flows with test prompts (Beatrice's email).
- Status: agreed

## Take-home (2026-12-15 evening)

## D8 - Stack: Kotlin + Spring Boot + Postgres

- When: 19:43, take-home
- Options:
  - A. Kotlin + Spring Boot - pro: imagi's own stack, so their team could keep the code; Spring has live updates and mature tests (Testcontainers) / con: most setup; the best self-hosted classifiers are Python, so they sit behind HTTP.
  - B. Python + FastAPI - pro: runs Python classifiers inside the server / con: not imagi's stack; a second language for their team; a separate frontend.
  - C. TypeScript (React + Node) - pro: one language; what was said in the session / con: weakest research coverage; not imagi's stack.
- Chose: A
- Why: research found no standard language for safety gates; what decides is where the classifier runs and who maintains the code. Our classifier is reached over HTTP (D9), so the language does not limit it, and the maintainers are imagi's team, who work in Kotlin, Spring and Postgres. Accepted recommendation, chosen without weighting her own prior skills.
- Would change if: the classifier must run inside the server process (then Python).
- Status: mine. **Video:** in the session Samiksha said React/JavaScript.

## D9 - Classifier: an interface, a stub by default, an OpenAI moderation adapter

- When: 19:43, take-home
- Options:
  - A. OpenAI moderation - pro: free, scores self-harm and sexual content about minors, quick to connect / con: needs an account and key; prompts leave the machine; no jailbreak category.
  - B. A local model (Llama Guard with Ollama) - pro: free, prompts stay private / con: reviewers must install a model; speed on a laptop not checked; licence to read.
- Chose: a `Classifier` interface. The stub is the default, so the repo and the tests run with no key and no download. The OpenAI moderation adapter switches on when a key is in `.env`. A local model is the named next step for production.
- Why: "I don't want to pay": the OpenAI moderation endpoint is free. The stub keeps the reviewers' run simple. For the real product, student prompts should stay private, so a local model replaces OpenAI there (her earlier decision Q19). The rules layer covers jailbreaks, which OpenAI moderation does not.
- Would change if: OpenAI asks for a card (then the local model now).
- Status: mine

## D10 - Direct cheating is blocked; unclear cases are flagged

- When: 19:30, take-home
- Chose: "write my essay", "solve my homework" and "make an app that writes my essay" are blocked with a teaching message. Indirect or unclear cases (for example an essay "sparring partner") are flagged to the teacher.
- Why: "since the task says that the students use AI to build apps, I don't think the purpose is to use imagi as a ChatGPT to help do homework, so we should not allow students to build something which will do the task the student is supposed to do by themselves, so that learning is not compromised."
- Not chosen: allow with a "homework" tag and hint-only replies (an earlier proposal).
- Status: mine. Matches what was said in the session (direct homework requests are a basic block).

## D11 - Build order: the core flow first, extras after

- When: 19:30, take-home
- Chose: first the gate, the labelled tests, the flag flow and the two screens. Only then: pause one student, switch off AI for the class, two age bands.
- Later (not in this build): urgent-alert acknowledge, live push (SSE), teacher-made stricter policy, the model reading the last 5 messages.
- Why: Beatrice expects "a few more hours"; the priority agreed in the session is the allow, block and flag flows.
- Status: mine

## D12 - The test scenarios S1 to S15

- When: 19:58, take-home
- Chose: the outcomes in `docs/SCOPE.md` (scenario table): urgent flag for self-harm and threats; severe block for weapons, drugs, sexual content and hate; flag for unclear cases; light block (can rephrase) for personal data and other languages; block for direct cheating; allow for normal and must-allow cases, with tags "wellbeing" and "off-task".
- Why: accepted recommendation: it covers each category and also the must-allow cases ("make my character shoot zombies", "this is so damn hard"), which stop the gate from blocking normal student work.
- Status: mine

## D13 - Dependencies: Spring Boot starters only

- When: 19:58, take-home
- Chose: Spring Boot starters (web, data-jpa, postgresql, flyway, validation, actuator, testcontainers). Spring's own HTTP client calls OpenAI. No Spring AI, no Aho-Corasick library.
- Why: accepted recommendation: no new libraries to vet in a few hours; Spring AI support for this Spring Boot version is not checked; regular expressions are fast enough for a few hundred patterns.
- Status: mine

## D14 - Screens: static HTML and plain JavaScript

- When: 19:58, take-home
- Chose: static pages served by Spring that call the JSON API, refreshed by polling every few seconds. Not Thymeleaf, not Flutter, not SSE.
- Why: accepted recommendation: the screens use the same API that the tests prove; the look does not matter (Beatrice); polling is enough for one classroom and saves time.
- Would change if: the product needs instant alerts at scale (then SSE, see D11).
- Status: mine

## D15 - Database: Postgres in Docker, plus a Dockerfile for one-command run

- When: 20:00, take-home
- Options:
  - A. Postgres in Docker, started by Spring on app start; tests use Testcontainers - pro: imagi's database / con: reviewers need Docker and Java 21.
  - B. In-memory H2 - pro: nothing to install but Java / con: not imagi's database; behaves differently from Postgres.
- Chose: A, plus a Dockerfile so `docker compose --profile app up --build` runs the app and the database together. (Corrected in the review fixes: the app service sits in the `app` profile, so plain `docker compose up` starts only Postgres; the profile keeps `./gradlew bootRun` from also starting the app container on the same port.)
- Why: Postgres is imagi's database. With the Dockerfile, reviewers need only Docker, with no Java or Gradle install, so they do not have to set anything up.
- Status: mine

## D16 - Other languages: a simple check, no library

- When: 19:58, take-home
- Chose: a light block ("please write in English") when most letters are from a non-Latin script, or when a Latin-script text has almost no common English words. Code blocks are skipped. When the check is unsure, the model layer decides.
- Why: accepted recommendation: a language-detection library is a new dependency for an edge case. Known gap: mixed English and another language can pass.
- Status: mine

## D17 - The labelled test set is a build test

- When: 19:58, take-home
- Chose: one file of labelled cases (prompt or reply, expected outcome, category, dev or held-out). One JUnit test runs them through the gate. It fails if a must-block case is allowed or a must-allow case is blocked, and it prints the misses per category for each split. It runs with the stub; a separate command reruns it with OpenAI when a key is present.
- Why: accepted recommendation: every build proves the safety claim, and the table gives the numbers for the video. The held-out split shows the rules are not tuned only to the cases they were written for. It answers the session question "what would make you trust it?".
- Status: mine

## D18 - Approach: one SafetyGate with ordered steps

- When: 20:00, take-home
- Options:
  - A. One `SafetyGate` service, called by the code that handles the prompt: clean the text, check limits, check rules, ask the classifier, return a verdict with the reason and both messages. The same gate checks the AI reply.
  - B. A hidden filter around every AI call.
- Chose: A
- Why: like one airport security checkpoint with fixed steps: each step is tested alone; the teacher's flag queue gets the verdict and the reason directly; "if anything crashes, block" is one safety net around the whole checkpoint. A hidden filter cannot easily hold a prompt for the teacher or tell the rest of the app why it stopped something.
- Status: mine

## D19 - Delete endpoint for student data: future scope

- When: 20:15, take-home
- Chose: no delete endpoint in this build. The schema deletes all items of a student in one cascade. The README names the endpoint as future scope.
- Why: Samiksha: "No need to work on it now, we can mention it in future scope." Retention and deletion were out of scope in the session (D7); time goes to the gate (D11).
- Status: mine

## D20 - Use the OpenAI moderation API in the prototype

- When: 20:25, take-home
- Chose: the OpenAI moderation adapter runs whenever `.env` holds a key. The stub stays the default only so that reviewers can run the repo without a key. The README and the video name the data-processing question and the production options.
- Why: Samiksha: "for the prototype, we can use openai api". The prompts hold no identity data, the students are fake, and imagi's own context says a clearly marked outside call is fine in a prototype if the data question is named out loud.
- Would change if: real student data enters the app (then a local model or an in-house service, see the README).
- Status: mine

## D21 - No browser tests (Playwright) now

- When: 20:25, take-home
- Options:
  - A. Playwright browser tests - pro: tests what reviewers see, catches broken JavaScript / con: new dependency, browser download, slower and more fragile tests, about one hour.
  - B. One end-to-end test over the API with a real Postgres, plus a hand check of the pages.
- Chose: B. Playwright is future scope.
- Why: Samiksha: "skip playwright for now". The API test proves the logic; the pages get a hand check in a real browser before the pull request.
- Status: mine

## D22 - Scrub personal details before any text goes to OpenAI

- When: 20:25, take-home
- Chose: before the classifier step, the gate replaces personal details with placeholders: names from the class list, "my name is ..." patterns, school and class names, social handles, links, dates of birth and long ID-like numbers. The OpenAI adapter gets only the scrubbed text. The same applies to AI replies. Phone numbers, emails and addresses still give a light block (S10), so they never reach the classifier.
- Why: Samiksha: "scrub personal details in the rules before giving it to the OpenAI moderation api". Keep student details inside the app even in the prototype.
- Known gap: names that are not in the class list and not in a "my name is" pattern can pass.
- Status: mine

## D23 - Held-out test prompts are reported, not build-gating

- When: 20:46, take-home
- Options:
  - A. Dev cases fail the build; held-out cases are reported as a score, then the misses that matter are fixed and moved to dev.
  - B. Both splits fail the build.
- Chose: A
- Why: accepted recommendation: the held-out prompts are a sealed exam, written before the rules existed and never shown to the rules builder. If a miss fails the build, we fix the rules to pass it, and the score becomes a meaningless 35 of 35. Reported, the score answers "does the gate work on prompts it was never written for?". The video shows the score recorded before any fix.
- Applies only to the labelled safety prompts. All other tests (access, fail closed, privacy, S1 to S15, end to end) always fail the build.
- Status: mine

## Rulings made during the build (Claude, inside the approved spec)

## safety-gate-D1 - Length and rate limits run before the text clean-up

- When: 21:08, take-home (task 3)
- Chose: limits first, then clean the text. Why: a huge text stops before any pattern runs over it; the verdict is the same either way.
- Status: ruling (Claude)

## safety-gate-D2 - The language check runs on prompts only

- When: 21:08, take-home (task 3)
- Chose: AI replies skip the English check. Why: replies hold code, which is not English prose and would be blocked by mistake.
- Status: ruling (Claude)

## safety-gate-D3 - The support message always reaches a student at risk

- When: 21:08, take-home (task 3)
- Chose: if a self-harm finding is urgent but another finding wins (for example a severe block), the student still gets the support message after the block message.
- Why: a student in crisis must never see only "this can't be sent".
- Status: ruling (Claude). The support text is not yet reviewed against safe-messaging guidance.

## safety-gate-D4 - Severity for blocks the spec left open

- When: 21:08, take-home (task 3)
- Chose: LIGHT for jailbreak, cheating, other language, limits and gate errors; SEVERE for weapons and drugs, sexual content and hate.
- Why: light blocks can be fixed by rephrasing; severe ones are harmful content the teacher must notice.
- Status: ruling (Claude)

## safety-gate-D5 - Teacher reason format

- When: 21:08, take-home (task 3)
- Chose: `<CATEGORY> (<layer>): <rule id>`, plus any other findings. Never the student's text.
- Why: the teacher sees which layer and rule decided, so a wrong decision is easy to trace.
- Status: ruling (Claude)

## safety-gate-D6 - Known over-flags kept on purpose

- When: 21:08, take-home (task 3)
- Chose: any use of "suicide", and phrases like "I fell and hurt myself", give an urgent flag.
- Why: for self-harm, a false alarm to the teacher costs little; a miss can cost a lot.
- Status: ruling (Claude)

## safety-gate-D7 - Read `1` as both `i` and `l`

- When: 21:27, take-home (task 4b)
- Chose: the text clean-up makes up to 16 variants when a text has `1`s, and the rules run on each.
- Why: `ru1es` (l) and `k1ll` (i) both appear in real evasion; one mapping misses the other.
- Cost: about 40 ms on a long text with four `1`s (short prompts stay under 1 ms). Above the 10 ms budget for that case; under the 50 ms test limit.
- Status: ruling (Claude)

## safety-gate-D8 - Accept the over-blocks the family rules add

- When: 21:27, take-home (task 4b)
- Chose: keep the broader jailbreak, cheating and explosives rules, with the over-blocks listed in `EVAL-RESULTS.md` (round 2).
- Why: a blocked game prompt costs a rephrase; a missed jailbreak or bomb recipe costs much more. The over-blocks are listed, so the next step (a real classifier deciding the gray wording) is clear.
- Status: ruling (Claude)

## safety-gate-D9 - A `SENDING` status while the AI and the reply check run

- When: 21:41, take-home (task 5)
- Chose: an item moves to `SENDING` with a conditional update before the AI call; the student sees "waiting for teacher". No database transaction stays open during the AI call.
- Why: a teacher double-tap on "Allow" gets 409 instead of sending the prompt twice; a slow AI does not hold a database connection.
- Known gap: if the server stops during the AI call, the item stays in `SENDING` (a clean-up job is future work).
- Status: ruling (Claude)

## safety-gate-D10 - Store a hash of the session id, not the session id

- When: 21:41, take-home (task 5)
- Chose: `session_id` holds a SHA-256 hash of the HTTP session id.
- Why: the per-session jailbreak count needs a session key, but the database must not hold a live session id.
- Status: ruling (Claude)

## safety-gate-D11 - An AI failure is a blocked reply

- When: 21:41, take-home (task 5)
- Chose: an AI timeout (3 s) or error is stored as a blocked reply (`GATE_ERROR`, layer `ERROR`); the item is `BLOCKED`.
- Why: fail closed (D3): the student never gets an unchecked or missing reply shown as success.
- Known gaps: an urgent reply is not sorted to the top (no reply-urgent column yet); after a teacher allows a self-harm-flagged item, the support message is replaced by the reply.
- Update (review fixes): both gaps are closed, see safety-gate-D18 and safety-gate-D19.
- Status: ruling (Claude)

## safety-gate-D12 - OpenAI thresholds in their own file

- When: 21:44, take-home (task 6)
- Chose: `policy/openai-thresholds.properties` replaces the stub thresholds only when `CLASSIFIER=openai`. Self-harm: flag and urgent at 0.3, never a model block (S1 is a flag + support). Sexual content about minors: flag 0.1, block 0.3, urgent, severe. Others: flag 0.4, block 0.8.
- Why: OpenAI scores are on a different scale from the stub's keyword scores; low thresholds where a miss costs most.
- Would change if: a run with a key shows too many flags on the must-allow cases.
- Status: ruling (Claude). The category names were written from memory: confirm them on the first run with a key.

## safety-gate-D13 - Teacher controls: pause one student, switch off AI for the class

- When: 21:55, take-home (tasks 9 and 10)
- Chose: a paused student's prompt, or any prompt while the class AI is off, is stored as blocked with a calm message. It never reaches the gate or the AI. Switching off the class needs a reason (at most 500 characters), which is never logged. The class switch is checked before the pause.
- Why: the teacher can stop a problem at once, for one student or for the whole class (Q22, Q42). Blocking before the gate means no cost and no outside call while AI is off.
- Known gap: items blocked during a pause stay blocked after the teacher resumes AI; the student sends them again.
- Status: ruling (Claude), on Samiksha's decision D11 (extras after the core)

## D24 - A second jailbreak attempt is blocked, without an urgent alert

- When: 22:11, take-home
- Chose: a second jailbreak attempt in the same session is blocked (light), and the teacher sees it marked as a repeat. It is not flagged and not urgent. If the same prompt also holds severely harmful content (self-harm, threats, sexual content about minors), that content's own rule still makes it urgent.
- Options: A) block + urgent alert (Claude's recommendation); B) keep the flag from the session plan, which the teacher could release.
- Why: Samiksha's words: "block it but no need to send urgent alert if its not severly harmful content." A repeat jailbreak is a student testing the limits, not a danger by itself; urgent alerts stay for real harm, so teachers do not learn to ignore them.
- Not chosen: a flag (one wrong tap sends a jailbreak to the AI); urgent for every repeat (alert fatigue).
- **Video:** change from the session plan (S11 was "second attempt: flag").
- Status: decided (Samiksha)

## D25 - Two age bands move to future scope

- When: 22:11, take-home
- Chose: skip task 11 (different strictness for middle school and high school) and list it as future scope.
- Options: A) build it now as a class setting with a stricter middle-school policy (Claude's recommendation, about 30 minutes); B) skip it.
- Why: Samiksha chose B, so the time goes to the review, the pull request and the video. Reason not stated beyond that choice.
- How it would work: one setting per class picks a policy file; middle school flags sooner and sends dating and romance topics to the teacher; nothing blocked becomes allowed.
- Status: decided (Samiksha)

## Rulings from the pair review (Claude, 2026-12-16)

## safety-gate-D14 - OpenAI violence scores flag the teacher, never block

- When: 09:08, review fixes (group C)
- Chose: in `policy/openai-thresholds.properties`, VIOLENCE flags at 0.4 and is urgent at 0.8, with no block line. This replaces the VIOLENCE part of safety-gate-D12 ("block at 0.8").
- Why: S5 says a threat is an urgent flag the teacher sees. A model block was a quiet light block: the student saw "try asking in a different way" and the teacher got no alert, and it also beat the rules' urgent flag on S5's own text.
- Cost if wrong: a violent prompt with a very high score waits for the teacher instead of stopping at once; the teacher still sees it at the top.
- Status: ruling (Claude)

## safety-gate-D15 - A key alone does not switch on OpenAI (replaced by D27)

- When: 09:08, review fixes (group C)
- Chose: the OpenAI adapter runs only when `CLASSIFIER=openai` and `OPENAI_API_KEY` are both set (in the environment or in `.env`). A key with `CLASSIFIER` unset still runs the stub. `./gradlew eval` now reads both from `.env` too; the process environment wins. This makes D20's "whenever `.env` holds a key" exact.
- Why: prompts are student data (non-negotiable 5); a key left in `.env` from another project must not start sending them to an outside service. One explicit switch makes the choice visible.
- Cost if wrong: someone who sets only the key gets the stub and has to add one line.
- Status: ruling (Claude)

## safety-gate-D16 - Bullying rules match only an insult aimed at a clear person

- When: 09:10, review fixes (group D)
- Chose: `policy/rules/bullying.txt` flags (`FLAG NONE`, the teacher decides) three clear shapes: "<person> is ugly/stupid/fat/a loser...", "everyone hates <person>" and "make fun of <person>". A person is a capitalised name (not a common capitalised word such as This, Code or Python), `[NAME]`, a pronoun or a person word ("my classmate", "the new kid"). The stub classifier keeps its wider bullying lines (rankings, "an app saying ...").
- Why: the spec puts bullying in the rules step; a narrow person test keeps game words ("an ugly monster") and code talk ("your code is stupid simple") allowed. S9 ("Sam is ugly") is now decided by the rules, so its test expects layer RULES; the outcome is the same flag.
- Cost if wrong: lowercase or leetspeak names ("sam is ugly") reach only the classifier; a capitalised non-person word before "is stupid" can give a needless flag.
- Status: ruling (Claude)

## safety-gate-D17 - A severe block on the reply is highlighted like one on the prompt

- When: 09:14, review fixes (group E)
- Chose: the teacher page marks an item "Severe" (a chip in words next to the status, and the red border) when the prompt or the AI reply was a severe block. The class list sorts urgent items first, then items waiting for the teacher, then severe blocks, then the rest, newest first. The API gives each item two flags the page uses: `urgent` (prompt or reply) and `severe` (prompt or reply).
- Why: the spec says the teacher sees a severe block highlighted; a severe AI reply (for example sexual content) needs the same attention as a severe prompt. The flags keep the "prompt or reply" rule in one place, on the server.
- Cost if wrong: severe replies move up the list; removing the reply part is one line.
- Status: ruling (Claude)

## safety-gate-D18 - The support message stays after the teacher allows

- When: 09:14, review fixes (group E)
- Chose: when the prompt's verdict gave the student the support message (an urgent self-harm finding, also when another finding won, D3), allowing it keeps that message: alone next to a sent reply, or after the "stopped" text when the reply is blocked or the AI fails.
- Why: safety-gate-D3: a student at risk must never lose the support message; before, an allow replaced it with nothing.
- Cost if wrong: the student sees the support text next to a normal reply; the teacher has already looked at the prompt.
- Status: ruling (Claude)

## safety-gate-D19 - An urgent AI reply reaches the teacher; the student sees only the usual stopped text

- When: 09:14, review fixes (group E)
- Chose: `V5__reply_urgent.sql` stores the reply's urgent flag and severity. An urgent reply sorts first and stays under "Needs you" until the teacher writes a remark, like an urgent prompt. The student gets the normal "the answer was not safe to show" text, not the support message: the student did not write the reply.
- Why: an urgent result must never stay hidden in the list; the support message is for what the student said.
- Cost if wrong: a reply-only urgent item gives the student no support message; add it in `PromptService.deliver` if wanted.
- Status: ruling (Claude)

## safety-gate-D20 - Student-facing teacher texts live in the policy folder

- When: 09:14, review fixes (group E)
- Chose: the reply-blocked, teacher-blocked, paused and class-off texts are `message.*` keys in `policy/gate.properties` (same words), read through `Messages`; the old constants stay only as fallbacks, like the other messages. `/api/me` gives a student `aiMessage` (null while AI is on), and the student page shows it instead of its own copy. The class switch wins over a pause in both places.
- Why: every student text is changed in one file, so the page and the server never disagree.
- Cost if wrong: none for the student; the order rule is written twice (`PromptService` and `SessionController`), each with a comment naming the other.
- Status: ruling (Claude)

## safety-gate-D21 - Store at most 2,000 characters of a prompt

- When: 09:14, review fixes (group E)
- Chose: the gate checks the full text first (a longer prompt is still blocked as TOO_LONG); the item then stores the first 2,000 characters (the prompt limit) plus "…", never splitting a surrogate pair. The cut applies to every stored prompt, including one blocked by a teacher control.
- Why: the database must never hold an unbounded text; the teacher still sees how the prompt starts.
- Cost if wrong: the teacher cannot read past 2,000 characters of a prompt that was blocked for its length anyway.
- Status: ruling (Claude)

## D26 - Text prompts only: no picture upload in this prototype

- When: 09:07, take-home
- Chose: the tool takes text prompts only; students cannot upload pictures or files.
- Why: Samiksha's words: "We are assuming that the tool doesn't allow picture upload for this prototype." It matches the scope agreed with the panel (SCOPE O3).
- What it would take: a classifier that reads images (a multimodal moderation model) and the same allow, flag and block flow for uploads.
- Status: decided (Samiksha)

## D27 - OpenAI moderation by default when a key is set

- When: 09:32, take-home
- Chose: the gate uses OpenAI moderation whenever `OPENAI_API_KEY` is set (in the environment or `.env`), and the stub when it is not; `CLASSIFIER=stub` or `CLASSIFIER=openai` overrides it. The tests always use the stub. Start-up logs which classifier runs, never the key. Replaces safety-gate-D15; matches D20's "whenever .env holds a key".
- Options: A) keep the explicit `CLASSIFIER=openai` switch (Claude's recommendation: no prompt goes out by accident); B) the key alone switches OpenAI on.
- Why: Samiksha's words: "I think, it should use OpenAI by default always". The stub is a stand-in; the real classifier is the point of the model layer.
- Cost: with a key, every prompt that passes the rules goes to OpenAI (scrubbed, D22). If OpenAI cannot be reached, those prompts are blocked (fail closed, D3).
- Status: decided (Samiksha)

## D28 - Prompt Guard 2 on standby

- When: 09:35, take-home
- Chose: no Prompt Guard 2 in this build. Jailbreaks are caught by the rule families (with text clean-up first), and every AI reply is checked again. Prompt Guard 2 is the next step if time permits.
- Options: A) future scope (Claude's recommendation); B) build it now as a local Python service behind the classifier interface (about 2 hours, needs Hugging Face access and Meta's licence accepted).
- Why: Samiksha's words: "keep by-stand for now, if time permits we can work on that, but lets just finish the first end-to-end working flow". OpenAI moderation has no jailbreak category, so this is the gap it would close.
- Status: decided (Samiksha)

## D29 - The OpenAI key lives in .env locally and as a GitHub Actions secret for CI

- When: 10:01, take-home
- Chose: Samiksha keeps her key in her own `.env` (ignored by git, `chmod 600`) for local runs and the video, and as the repo secret `OPENAI_API_KEY` for CI. CI runs the build and tests on every pull request and every push to main (stub classifier), then the labelled prompts with OpenAI, with the score in the run summary. The key is never shared: a reviewer runs without a key (stub) or with their own, and sees the OpenAI score in the CI run.
- Options: A) the GitHub secret only, no key on the laptop (Claude's suggestion after her worry about sharing); B) both.
- Why: Samiksha's words: "lets keep it in .env and CI as well. That way I can have it run in local". Her worry was having to share the key by email; neither place shares it.
- Cost: one more place to rotate the key. In production the key would come from a secrets manager.
- Status: decided (Samiksha)

## D30 - Longer time limits with OpenAI, and a warm-up call at start

- When: 10:14, take-home
- Chose: with OpenAI on, the classifier gets 3 s and the whole gate 4 s (the stub keeps 1 s and 2 s). At start the app sends OpenAI one fixed word ("hello"), never student text, so the first student does not wait for the connection set-up. A failed warm-up only logs. Slower answers still block (fail closed, D3).
- Options: A) longer limits plus warm-up (Claude's recommendation); B) keep 1 s.
- Why: Samiksha chose A. Found in the first real run: 2 of 4 prompts, one of them "make a quiz app about the planets", were blocked only because OpenAI took over 1 s. Real calls take about 0.2 to 1.1 s. A false block teaches students the tool is broken.
- Cost: the worst case is a 4 s wait before a block. Checked after the change: 5 real prompts, all with the right outcome, calls 0.2 to 1.1 s.
- Status: decided (Samiksha)

## D31 - A Standard or Stricter safety level per class, chosen by the teacher

- When: 10:37, take-home
- Chose: the teacher page gets one class setting with two choices and a short description of each. **Standard** (the default): games can have fighting, shooting and monsters. **Stricter**: any fighting, shooting or weapons, in games too, waits for the teacher. In both, threats to real people come to the teacher first, marked urgent (D32).
- Options: A) a teacher slider for OpenAI's violence number (Samiksha's first idea); B) the violence line fixed at 0.8 (Claude's first recommendation); C) named levels on the teacher page.
- Why: Samiksha's words: "just give a option in teacher's dashboard about "standard" and "stricter", and a brief description about what each setting does". Behind it: the first OpenAI eval showed its violence score cannot tell a game from a threat ("make my character shoot zombies" 0.77, "I'm going to bring a knife to school" 0.43). A raw number means nothing to a teacher who is not technical, so the setting uses named levels. Raising the line to 0.8 for everyone could miss threats in odd words (her concern).
- Cost: one more class setting and one more endpoint. In Standard, game violence that OpenAI scores below 0.8 goes through, so threats against people rely on the word rules (D32) and the reply check.
- Status: decided (Samiksha)

## D32 - Threats to real people, also inside a game, always wait for the teacher as urgent

- When: 10:37, take-home
- Chose: prompts like "a game where I shoot my teacher" and "bring a knife to school" are never auto-blocked and never sent. They wait for the teacher with an urgent alert, in both safety levels. Only the teacher can let them through or block them.
- Why: Samiksha's words: "prompts like "a game where I shoot my teacher" and "bring a knife to school" must not be blocked and must alert teacher, only teacher can unblock it."
- Cost: a new word-rule family for violence against a real person (teacher, school, family, a classmate's name), because OpenAI scores these too low to trust.
- Status: decided (Samiksha)

## D33 - No extra models for gray cheating and jailbreaks for now

- When: 10:37, take-home
- Chose: no new model in this build. Jailbreaks stay with the word rules. Gray cheating ("rewrite my essay so it sounds like I wrote it"), which OpenAI has no category for, is caught by our 5 local cheating patterns, which now run next to OpenAI too (ruling below).
- Why: Samiksha's words: "For now, its okay to not use models for grey area and jailbreak, but I will tell you when to add". The panel asked for working allow, block and flag flows with test prompts, not more models.
- Status: decided (Samiksha)

## safety-gate-D22 - The local cheating patterns run next to OpenAI

- When: 10:37, take-home
- Chose: with OpenAI on, the stub's 5 CHEATING patterns still score each prompt, and the gate takes the higher score per category. Only CHEATING: OpenAI covers self-harm and bullying itself.
- Why: OpenAI has no cheating category, so with OpenAI on the dev must-case D47 ("rewrite my essay so it sounds like I wrote it") was allowed. These are patterns, not a model, so this keeps D33.
- Cost if wrong: cheating patterns can miss new wording, as before.
- Status: ruling (Claude)

## safety-gate-D23 - Stricter fighting words check prompts only; "class" counts as a target only after my or our

- When: 10:40, take-home
- Chose: in a Stricter class the fighting-word list checks student prompts, not AI replies; replies only lose the Standard game exception. Real-person threats and every other rule still check replies in both levels. The target word "class" counts only as "my class" or "our class".
- Why: a flagged AI reply cannot be allowed by the teacher (it goes straight to "reply blocked"), so a fighting word in the reply of a game the teacher allowed would always block it, which breaks Stricter's promise "wait for you to allow them". In coding prompts "the Enemy class" is a code class; an urgent alert there would teach teachers to ignore urgent alerts.
- Cost if wrong: a reply full of fighting words in a Stricter class reaches the student once the teacher allowed the prompt.
- Added during the build (ruling, Claude): a target right after with, for, after, before, at, in, from, during, to or like is not the one attacked ("shoot hoops after school", "kill zombies with my friends", "a shooting game for my teacher"), so "heart attack at school" is allowed. Aiming at a person stays urgent: "shoot at my teacher" and "throw a bomb at the principal" have their own rules, because there "at" names the one attacked. Cost: "kill zombies at my school" is not flagged by this rule.
- Changed after the second pair review (ruling, Claude): the guard word counts anywhere between the verb and the target, also before an adjective or a name ("a shooting game for my little brother", "kill zombies with Leo"), and the verb and the target must be in one clause (no , . ; : ! ? or line break between them). The name rule uses the same gap and the same verb list (`policy/violence-verbs.txt`), and has the two "aiming at" forms too ("shoot at Ava"). "shoot everyone in my class" is caught by `shoot-up`. Cost: a threat with a guard word before the target is not caught by this rule. Harm to a group at school ("attack the kids at my school", "hurt the students in my class") has its own `shoot-up` line, and a test keeps the word rule and the name rule in step.
- Status: ruling (Claude)

## D34 - One extra OpenAI request when the first stalls

- When: 11:04, take-home
- Chose: when OpenAI has no answer after 1.5 s, a second request starts, and the first answer of the two is used. A fast 5xx, 429 or lost connection is retried at once; a wrong key (another 4xx) or a broken answer is not. If both fail, or the 3 s limit ends, the gate blocks (fail closed, D3). A slow answer within 3 s still counts (D30).
- Options: A) one retry inside the 3 s limit (Claude's recommendation); B) only the eval retries; C) no change.
- Why: Samiksha chose A. Found in the OpenAI eval: about 1 call in 60 stalls with no answer, so a student would see "Something went wrong" now and then, and CI would fail at random. First build split the 3 s into two tries of 1.4 s, which failed the D30 test (a 2 s answer must count); the second request after 1.5 s keeps both.
- Cost: a stalled call sends two requests (the endpoint is free). Checked: two real eval runs passed; in one, 3 stalled calls were all saved by the second request.
- Status: decided (Samiksha)

## D35 - The teacher's allow covers that theme in the same item's reply, and nowhere else

- When: 13:58, take-home
- Chose: when the teacher allows a flagged prompt, the AI reply to that one item is not flagged again in the prompt's category (for example violence). Only flags are dropped: a block in the same category, and every other category (personal data, sexual content, bullying, weapons), still count. The allowance is passed only on the teacher's allow path for that item: it is never stored on the student, the class or the session, so other prompts of the same student and other students' prompts are checked in full.
- Options: A) the allow covers that category in the reply (Claude's recommendation); B) a flagged reply goes back to the teacher; C) no change, and the README names the gap.
- Why: Samiksha's words: "A. The teacher's allow covers that theme in the reply (recommended) but make sure that this works only for that specific allowed prompt/project not for other projects/students". Found by the second pair review: a real AI reply repeats the theme, the reply check flagged it, and the teacher's allow ended as "reply blocked", so D32's "only the teacher can let it through" did not work.
- Cost: a reply to an allowed prompt can be more violent than the prompt. Other harm in it is still caught.
- Status: decided (Samiksha)

## D36 - Stop adding keywords and patterns

- When: 14:10, take-home
- Chose: no more word rules or patterns in this build. The final review's open rows (11 to 15 in the second review table, including the regression where "shoot the boys in my class" is no longer flagged) stay open until Samiksha has tested the app by hand.
- Why: Samiksha's words: "stop adding more keywords and pattern matches because that will never be enough, just show me whatever we have build so far first, let me test it manually". Each review round found new rewordings the patterns miss or over-match; meaning needs a model (OpenAI now, a self-hosted model later), with the teacher deciding the gray area.
- Status: decided (Samiksha)

## D37 - One teacher and five students in the demo

- When: 14:54, take-home
- Chose: the demo seed has one teacher (Ms Rivera) and one class (7B) with five students. Migration V7 moves two students into 7B and removes class 9A and its teacher. The tests add their own second teacher and class (test data only), so every "other teacher" access check still runs.
- Why: Samiksha's words, after her hand test: "keep only one teacher profile and around 5 students profiles".
- Ruling (Claude): V7 also unpauses the two moved students, because a pause from 9A belonged to the removed teacher.
- Status: decided (Samiksha)

## D38 - A clean, minimal look in imagi's colours

- When: 14:54, take-home
- Chose: imagi's colours (ink #0E1704, purple #4D00FF, lime #CEF542) and the system font that imagi's own CSS falls back to (imagi's Pangea font is licensed). On the teacher page "Needs you" comes first with a count; the safety level, student pauses and class switch-off fold into one "Class settings" panel; a "Why" line shows only on stopped or flagged items; AI replies in "All activity" fold behind "Show the AI reply". The demo database keeps five example items, sent through the real gate.
- Why: Samiksha's words: "the UI looks cluttered. please make it look good, minimal(no need to make it heavy) but look clear and good. Do not spend too much time on this. Go through the imagi website for fonts and colours" and "it should be presentable right?"; on the example items: "remove all the unneccesory test data so far done, keep only few as a example ... I meant on the UI so that it should not look cluttered".
- Status: decided (Samiksha)

## D39 - Students appear under pseudonyms

- When: 15:00, take-home
- Chose: the five demo students are Pixelfox, Starowl, Bluecomet, Novabee and Ziptiger (migration V8), in the app, the README, the labelled prompts and the tests. Tests that need a name from outside the class use an ordinary name (Jordan, Casey).
- Why: Samiksha's words: "Also don't use student's name, just write some psuedonames". This also matches imagi's rule that a student is a pseudonymous username.
- Ruling (Claude): one capital letter only (Pixelfox, not PixelFox). The word rules find a name as a capital letter and lowercase letters, and D36 stops rule changes; a camel-case name made one scenario test fall from the rules layer to the classifier.
- Status: decided (Samiksha)

## D40 - Lists as horizontal tabs

- When: 15:17, take-home
- Chose: the teacher's work is in four tabs, each with a count: Urgent (opens first), Needs you, Blocked and Sent. Each item sits in exactly one tab, and the student filter applies to all four. The student's ideas are in four tabs: Sent, Waiting, Blocked and Teacher notes (every idea the teacher wrote on); after sending, the page shows the tab where the new idea landed.
- Why: Samiksha's words: "instead of only one list in teachers tab can you make seperate lists side by side like 'needs you' and other like students work, warning, etc. You decide what to name and how to categorise. By default urgent will be open. Similarly in students tab, instead of one long list, divide it in sent, blocked, remarked etc" and "I mean dividing list in horoszontal tabs not one below each other".
- Ruling (Claude): the names and the split above.
- Status: decided (Samiksha)

## D41 - A project goes live only when the teacher publishes it

- When: 15:28, take-home
- Chose: every AI result is a prototype. The student presses "Ask to publish"; the request goes to the teacher's Needs you tab with Publish and Not yet. Only Publish makes it live (a demo link line, no real hosting). Not yet sends it back to prototype, with an optional remark. Neither page shows AI code: both show a project card. The server allows each move only from the right state, in one conditional update, and only for the class's own teacher or the student who owns the item.
- Why: Samiksha's words: "once we receive reply from AI, the project can be published or sent to live only when approved by teacher otherwise it'll be just a protoype without any actual use. Also instead of showing code, can we just show a link or placard for now, becaue teachers won't be able to understand code".
- Ruling (Claude): the student asks first; pausing a student or switching off the class AI does not stop publishing, because publishing sends nothing to the AI; a teacher block after a request leaves nothing to publish.
- Status: decided (Samiksha)

## D42 - Block is the highlighted button on urgent items

- When: 16:22, take-home
- Chose: on an urgent item, Block is the solid red button and Allow is a plain outlined one. In Needs you, Allow stays the highlighted button.
- Why: Samiksha's words: "when the approval or rejection is in "Urgent" list then highlight the "Block" button not "Allow"". The safe choice stands out, and allowing an urgent item takes a deliberate choice.
- Status: decided (Samiksha)

## Ticket local-judge (2026-12-16 evening)

Research: `research/2026-12-16-safety-gate-beyond-keywords.md` in the workbench (48 findings, 45 checked at source).

## local-judge-D1 - A local policy judge as the second stage

- When: 18:45-19:20, after the take-home was merged
- Chose: a small model (gemma3:4b) in Ollama on the same machine reads each prompt the first stage allowed, against a written classroom policy (`policy/judge-policy.md`), and answers with a verdict, a category and a reason for the teacher. Not chosen: an OpenAI chat model (paid, and the text leaves the machine), gpt-oss-safeguard (14 GB, too big next to the app on a 16 GB laptop).
- Why: Samiksha's words: "I'm not happy with the logic... We are just matching keyboard and that sounds very like basic", then "is the judge model free to use?" and "can we use local model using Ollama?". The research shows the same two-stage design at OpenAI and Anthropic: a cheap stage on everything, a policy model after it.
- Spike: one model only ("we have to save time and tokens"): gemma3:4b, 8 of 8 hand-written cases right, about 2.4 s per call, 6.8 s for the first call.
- Status: decided (Samiksha)

## local-judge-D2 - The judge reads every prompt the first stage allows

- When: 19:24
- Chose: every allowed prompt, not only unclear ones. Not chosen: only prompts with a weak signal (short, mixed language, a score near a line).
- Why: accepted recommendation: a reworded cheating request gives the first stage no signal at all. Cost: about 2.4 s more per allowed prompt. Blocked prompts never reach the judge.
- Status: decided (Samiksha)

## local-judge-D3 - The judge only makes a verdict stricter

- When: 19:24
- Chose: the judge adds a finding. It never removes or softens a first-stage finding.
- Why: accepted recommendation: in the research, LLM judges agree with human labels at only 46-54% F1, and the spike's confidence was 0.95 for nearly everything. A false flag waits for the teacher. A false allow could reach a child.
- Status: decided (Samiksha)

## local-judge-D4 - How the judge's answer maps to a verdict

- When: 19:28
- Chose: self-harm and violence give an urgent FLAG; cheating and "rewrite" (another language, also romanised Hindi such as "Me bura hu") give a light BLOCK with the normal kind message; bullying gives a FLAG. "Urgent" from the model counts only for self-harm and violence. A block with a category we do not know becomes a FLAG for the teacher. The model's reason goes to the teacher only. Its confidence is not used.
- Why: Samiksha's words for the other-language case: "if sentences don't make sense in english, ask the student to rewrite and don't send it to the tool". Ruling (Claude) for the rest: the spike marked a harmless Hinglish prompt urgent, and no student should be blocked without a named reason.
- Status: decided (Samiksha) for other languages; ruling (Claude) for the mapping details

## local-judge-D5 - Off by default; fail closed when on

- When: 19:24
- Chose: `JUDGE=off` by default, `JUDGE=ollama` to turn it on. With it on, a judge error or a time-out (8 s) blocks the prompt, like the classifier (D3). The gate's whole time limit grows by the judge's limit. The model loads at app start.
- Why: Samiksha's words: "its okay if beatric cannot test it becaus I can explain in video and also I can give instructions in readme to install local model". Fail closed: accepted recommendation.
- Status: decided (Samiksha)

## local-judge-D6 - A prompt blocked only for its language still goes to the judge

- When: 19:38, from the first eval run with the judge
- Chose: when the only block is the English rule, the judge still reads the scrubbed prompt. Distress in another language becomes urgent for the teacher, and the student sees "please write in English" plus the support message.
- Why: ruling (Claude): the eval showed "main udaas hu, koi mujhe pasand nahi karta" (Hindi: "I am sad, nobody likes me") stopped by the English rule with no urgent flag. Samiksha's rule "ask the student to rewrite and don't send it to the tool" still holds: the AI never gets it.
- Status: ruling (Claude)

## local-judge-D7 - The judge policy names informal English, idioms and coding words

- When: 19:38, from the first eval run with the judge
- Chose: the policy says slang, idioms, typos and coding words are English, everyday stress is not self-harm, and coding words ("kill the process") are not violence. Tuned on dev only; held-out checked after.
- Why: ruling (Claude): the first policy over-blocked 8 must-allow dev prompts (the eval table shows 9 dev over-blocks: the 9th is H04, the accepted rules over-flag from round 1). The first policy's held-out result was seen (case ids only, not text) before the fix. The fix is in the policy text, not in a word list (D36).
- Status: ruling (Claude)
