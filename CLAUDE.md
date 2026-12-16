# imagi build task

A build-from-scratch task for imagi, done live in a 2-hour session with Beatrice (CTO) and Zayan, then finished as a take-home.
Samiksha leads and decides. Claude proposes, builds and records.
These rules add to the workbench flow (ticket, build, pr); they do not replace it.

Before you design anything, read `docs/imagi-context.md`: who imagi's users are, how the product works, and what it must never do.

## How we work

- Samiksha makes the product, scope and design decisions at the grill and spec steps: give her the options, the pros and cons, and your recommendation with the reason.
- During the build, the build skill's rulings apply. Log each ruling in `docs/DECISIONS.md` with status `ruling (Claude)`, so the report shows who decided what.
- The task is bigger than the time on purpose. Build the smallest slice that works end to end first (data model, one path through the API, one screen), then widen.
- Before anything that runs over a minute (an install, a build, a test suite), say what runs and about how long, so Samiksha can talk the panel through the next step meanwhile.
- Time: Samiksha sets the time box with `/timebox`. Without it, time appears only in the tracker entries.
- Each task brief's "Repo rules that apply" section holds the "Non-negotiables" below and the backend or frontend rules that touch the task. Builders read this file, but the brief is what they follow.
- Use fake data only. Student usernames look like `student-7f3a`. Never paste real personal data into a prompt.

## Non-negotiables

These come from imagi's own safety promises and from COPPA, FERPA and GDPR (details and sources: `docs/imagi-context.md`, section 4). A change that breaks one is wrong, however good it looks. If a request seems to need one of these broken, stop and ask Samiksha.

1. A student record holds no email, date of birth, phone, address or required real name. A student is a pseudonymous username in a class, created by the teacher.
2. Student data serves the school only: no ads, no tracking, no third-party analytics, no selling or sharing, no use to train AI.
3. Every student prompt is screened before it reaches an AI model, and every AI answer is screened before it reaches the student. A blocked item is stored with its category and reason, and the teacher can see it.
4. Access is scoped: a teacher sees only their own classes; a student sees only their own work and what their class shares; only the class owner changes class settings.
5. Prompts and student work are student data: do not log their text, and do not send them to an outside service except the AI model behind the screening step.
6. Student data can be deleted on a teacher's request. Design the delete path with the model.
7. Secrets stay out of the repo: use environment variables and a `.env.example` with placeholder values.

## Backend rules

- Spring logs a rejected request value in full (`rejected value [...]` from `@Valid`), and a request body can hold student data. Add one `@RestControllerAdvice` that answers a rejected body with 400 and the field names only, and test that a rejected value never reaches the log (`OutputCaptureExtension`). For a prompt, check it by hand after the identity check instead of `@Valid`.

- Model the privacy rules in the schema: a `student` table has no email, birth date, phone or address column.
- A test fails if the student model gets a personal-data field (email, birth, phone, address, name). Never weaken it to make a change pass.
- Every endpoint that reads class or student data checks that the caller owns the class (or belongs to it, for a student). Test the "other teacher" case: it gets 403 or 404.
- The screening step sits in the request path: prompt in, screen, model, screen, answer out. A blocked prompt never reaches the model.
- The AI model and the screening service sit behind interfaces, so a stub can stand in for tests and the demo.
- Log ids and outcomes only, never prompt text, AI answers or student work.
- Schema changes go through migrations (Flyway), never by hand. Postgres runs in Docker (`compose.yaml`, `postgres:16-alpine`); tests use Testcontainers.

## Frontend rules

- Users: teachers who may not be technical, and students from age 7 (Lovable features from age 11). Use plain, short words on every screen.
- It works at tablet width (768 px) and by touch: tap targets 44 px or more, no hover-only actions.
- No analytics, tracking pixels or third-party scripts.
- A teacher view shows only that teacher's classes.
- A blocked prompt is shown to the student in kind words, without echoing the blocked text; the teacher sees the category and the reason.

## Tracking

Log the important events, not every prompt. Important means: a decision (stack, model, API, what to fake, a trade-off, a scope cut); an item moved between session, take-home and out of scope; panel input that changed the plan; a checkpoint (problem understood, approach agreed, core works end to end, session end); an AI mistake caught; a blocker and what was done about it.

- The repo's `docs/` files are the source: decisions in `docs/DECISIONS.md`, scope in `docs/SCOPE.md`, the rest in `docs/WORKLOG.md`, each with the time from `date +%H:%M`. Each ticket's spec (`work/imagi/tickets/<ticket>/spec.md`) links to them instead of repeating them. Two tickets open at once both write these files: keep each entry to its own lines, so the merge of the second ticket is a simple one.
- Number decisions per ticket, `<ticket>-D<n>` (for example `class-join-D3`), so two tickets open at once never take the same id. Decisions made before any ticket (stack, approach) use plain `D<n>`.
- Log it when it happens, then say "Logged <id>" (or "Logged scope" / "Logged event") in one line.
- Before each commit, check the step for anything not yet logged, and commit the tracker changes with the code.
- "log that" or a message starting with "Decision:" means: log it now.
- On "session summary" or "final report": first check the whole session for anything not yet logged, then fill `docs/REPORT.md` from `docs/REPORT-template.md` (part A at the session's end, all parts at the end).
- Record Samiksha's reasons in her words. If she gave none, write "reason not stated" and ask once. Never invent a decision, a reason or a result.

## Commands

Fill these in when the project exists:

- Run (dev): `./gradlew bootRun` - Spring starts Postgres from `compose.yaml` (needs Docker). App on http://localhost:8080
- Run (Docker only): `docker compose --profile app up --build` - builds and starts the app and Postgres
- Test: `./gradlew cleanTest test` (Testcontainers starts Postgres; needs Docker)
- Health: `curl http://localhost:8080/actuator/health`
- Database: Postgres 16 in Docker; schema only through Flyway migrations in `src/main/resources/db/migration/`
