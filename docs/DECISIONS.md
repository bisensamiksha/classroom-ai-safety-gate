# Design decisions

The choices that shape the gate, why they were made, and what was not chosen.

## The gate

**Check both ways.** The gate checks each student prompt before the AI gets it, and each AI reply before the student gets it. A safe prompt can still get an unsafe reply.

**Rules first, then models.** Rules catch the clear cases in milliseconds and can explain themselves by rule id. Models see only what is left. Rules alone miss meaning. A model alone costs more, is slower, and can be fooled by simple tricks.

**Fail closed.** A crash, a timeout, a full pool or a text that is too long gives "block", never "allow". An error must not let a prompt through.

**One gate with ordered steps.** Limits, clean-up, rules, scrub, moderation model, judge, verdict. Each step is tested alone. Not chosen: a hidden filter around every AI call, because it cannot easily hold a prompt for the teacher or say why it stopped something.

**The strictest finding wins, and models only escalate.** A model can add a flag or a block, never remove one. A false flag waits for the teacher. A false allow could reach a child.

**Every allowed prompt goes to the judge.** A reworded cheating request gives the first stage no signal, so sending only "unclear" prompts would miss it. The cost is about 2.4 seconds per allowed prompt.

**A written policy instead of more patterns.** Each round of new patterns fixed some wordings and missed or over-matched others. The judge reads a written classroom policy, which a person can review and change.

## The gray area

**The teacher decides before the AI runs.** Only unclear prompts wait. Not chosen: the teacher approves every prompt (30 students would be waiting), or the teacher reviews the finished project (the student has already seen it).

**Direct cheating is blocked, unclear cases are flagged.** "Write my essay" gets a teaching message. The tool is for building apps, not for doing the work a student should do.

**Threats to real people always reach the teacher as urgent,** also inside a game. Only the teacher can allow or block them.

**Two named safety levels per class.** Standard lets game fighting through. Stricter sends it to the teacher. Not chosen: a slider for the model's violence score, because a raw number means nothing to most teachers.

**A repeated jailbreak is blocked but not urgent.** A student testing the limits is not in danger. Urgent stays for real harm, so teachers keep reading it.

**The teacher's allow covers one theme in one reply.** Without it, the reply check would flag the theme the teacher had just approved. It applies to that item only.

## What people see

**A general message for the student, the full reason for the teacher.** Naming the exact rule would teach students how to rephrase past it. The message still teaches safe use.

**The support message always reaches a student at risk,** also when another finding decides the outcome.

**Publishing is a separate approval.** An AI result stays a private prototype until the teacher publishes it.

**The safe button stands out.** On an urgent item, Block is the highlighted button.

## Privacy

**Pseudonyms only.** A student is a username. The table has no personal-data columns, and a test fails if one is added.

**Scrub before any model.** Names, handles, links and similar details become placeholders before the text leaves the rules layer. Known gap: a name that is not on the class list and not in a "my name is" pattern can pass.

**A local model for the judge.** It runs on the same machine, so its input stays there. The OpenAI moderation call is optional. With real student data, a self-hosted model should replace it.

**No student text in logs.** Logs hold ids, outcomes and timings.

## Technical choices

**Kotlin and Spring Boot.** Spring has mature testing support, including Testcontainers. The models are reached over HTTP, so the language does not limit them. Python would be the better choice if a model had to run inside the server process.

**Postgres.** Access rules are joins, teacher decisions are conditional updates, and deleting a student cascades. Tests run against a real Postgres.

**Plain HTML pages with polling.** The gate is the point, and polling is enough for one classroom. Live push is the next step at scale.

**A stand-in for each outside service.** The app and the tests run with no key and no model download.

**One second request when OpenAI stalls.** About 1 call in 60 gave no answer. A second request starts after 1.5 seconds, inside the same 3-second limit.

## Measuring it

**Labelled prompts run as a build test.** A must-block prompt that passes, or a must-allow prompt that is blocked, fails the build.

**Held-out prompts are scored, not enforced.** They were written before the rules. If a miss failed the build, the rules would be changed to pass it and the score would mean nothing.
