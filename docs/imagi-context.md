# imagi: product context for the build

Read this before you design or write code for an imagi task.
It says who imagi is, who uses the product, and what the product must never do.
Sources: imagi's public pages (imagilabs.com home, FAQ, safety, Hour of AI, career, blog, jobs page), lovable.dev/imagi, Edlink, Brighteye, TechCrunch, the FTC COPPA FAQ, studentprivacy.ed.gov and GDPR Art. 8; quotes checked at source on 2026-12-14.
Lines marked **(inference)** are our reading, not imagi's words: confirm them with the panel.

## 1. What imagi is

- imagi (imagiLabs AB, Stockholm, founded 2018 by Dora Palfi, CEO, and Beatrice Ionascu, CTO).
- One line: "Real-World AI Tools, Made Safe for K-12 Schools."
- Today the core product is **imagi Edu**: a web platform where students build real apps with AI tools (first **Lovable**) inside a managed, school-safe space, with lessons, and teacher controls.
- Older products still live: Python coding lessons, the **AI Debugging Buddy**, and the **imagiCharm** (a programmable LED charm with a mobile app).
- Scale (company claims): 140+ countries, 100+ US school districts in 30+ states, 30k+ teachers, 0.7M+ learners.
- Main market: US K-12 schools and districts (COPPA, FERPA, state privacy laws, W-9 on the site).
- Seed round of $4.5M in July 2026 to build "the safe education layer between AI tools and schools". Partners today: **Lovable and OpenAI**. Plan: "integrate additional frontier AI tools", plus teacher training and "investment in compliance and research".
- Their pitch to districts: a student-safe, compliant AI environment + a curriculum where students build real apps + teacher training (PD), in one place. Rostering through **Edlink** (one API to "dozens of LMS, SIS, and identity management platforms", for example Google Classroom, Canvas, Clever, ClassLink: named as wanted, details not public).
- Why districts buy: AI tools "don't meet COPPA or FERPA requirements, and every district leader knows they're one news story away from a problem they can't explain to their school board" (imagi jobs page).
- Team: small and international, offices in Stockholm and NYC.

## 2. Who uses it

| Role | Who | What they do |
|---|---|---|
| Student | Grades 3-12 (ages 7-18). Lovable only Grades 6-12 (ages 11-18). | Joins with a **classroom access code and password** from the teacher: no email. Plans, prompts, tests and explains, then builds an app, game or site. |
| Teacher (class owner) | K-12 teachers, often **not** technical (art, math, reading teachers use it). | Creates the classroom, adds students, turns Lovable on or off, sets **credit limits** per class or per student with an optional end date, sees students' prompts (safe and blocked), follows every project, approves lesson-linked projects before they are published or shared, can request deletion of student data. Teacher access is always free. |
| Co-teacher | Another teacher on the class. | Sees how much each student has used. Cannot change limits or end date (only the class owner can). |
| District admin | District staff. | Registers, allocates credits, manages teachers. |
| IT admin | School IT. | Allows `*.imagilabs.com`, `*.lovable.dev`, `*.lovable.app` (WebSockets on 443). |

Devices: any desktop, laptop, Chromebook or tablet with a current browser, no install; "works best on desktops".

## 3. How the product works (the student loop)

1. Create a safe space: protected student access "without personal accounts, unnecessary data sharing or open-ended exposure".
2. Make AI use visible: structured lessons where students "plan, prompt, test and explain their thinking" (the home page shows a student **build log**: prompt, test, found a bug, asked for a fix).
3. Let students build: apps and projects tied to real classroom goals; projects can be shared to the class or published to the web after approval.

The AI path: every student prompt is **screened before it reaches the AI**, and every AI response is **screened before it reaches the student**.
**Prompts in a blocked category are stopped**, and teachers see them in the **Safety Monitor**, which tracks students' AI use and **flags inappropriate prompts, with reasons why**.
**Escalation:** if a prompt is blocked for self-harm, sexual content involving minors, or violence and threats, "the teacher, co-teachers and any school or district admins also get an email alert".
"Built for creating, not chatting": students build projects; open-ended AI chat is not the product.
The older **AI Debugging Buddy** gives hints, not answers ("there to guide, not to give direct answers"), and limits tips per hour.
Usage is metered in **credits** (for example 2,500 free credits per teacher for Hour of AI 2026, expiring 2026-12-31).

## 4. Non-negotiables (imagi's public promises and the law)

These come from imagi's own safety page and FAQ and from the regulators. A build that breaks one of them is wrong, however good it looks.

1. **Collect the minimum about students.** No student email, date of birth or contact details. Students get teacher-generated, anonymous accounts. Keep "only what the classroom needs, like project work".
2. **The school owns student data.** imagi does not sell it or share it with third parties for their own purposes (FERPA: the vendor acts for the school, under the school's control).
3. **No AI training on student or teacher data.**
4. **School consent covers school use only** (COPPA): data collected on a school's consent is "for the use and benefit of the school, and for no other commercial purpose". No ads, no profiling, no marketing to students.
5. **Screen both ways.** No unscreened prompt reaches the AI; no unscreened response reaches a student.
6. **The teacher sees and controls.** Prompts (safe and blocked) are visible to the teacher; the teacher can switch AI access off, limit credits, approve before publishing.
7. **Deletion and access on request.** Teachers can request deletion of student data at any time; anyone can ask to access, correct or delete their data (GDPR). Data unused for 7 years is deleted.
8. **Protect data in transit and inside.** Encrypted in transit, restricted staff access. Data stored primarily in the US. They are preparing for SOC 2 (not certified yet).
9. **Age.** Under-13s are covered by COPPA (US) and GDPR Article 8 (EU: 16 by default, member states may go down to 13).

## 5. What this means for any build (inference)

- No `email`, `birthDate`, `phone` or real-name-required fields on a student. A student is a pseudonymous username plus a class. A display name, if any, is optional and teacher-set.
- Every read of student data is scoped: a teacher sees only their own classes; a student sees only their own work and what the class shares.
- Moderation is a gate in the request path, not a report afterwards: prompt in -> check -> AI -> check -> student. A blocked item is stored with its reason and shown to the teacher.
- Treat prompts as student data: do not log their text to the console or to outside services; no third-party analytics on student pages.
- Seed and test data are fake. Never paste real student data into an AI tool.
- A delete path for a student's data is part of the model from day one, not an afterthought.
- Plain, short words in the UI: some students are 7, many teachers are not technical.
- Tablets and Chromebooks matter: the layout must work at tablet width and with touch.
- Use an external AI model only behind the moderation gate; in a prototype, a stub or a clearly marked call is fine. Name the data-processing question out loud.

## 6. Their stack

Kotlin, Spring Boot and Postgres on the backend; Flutter for the web and tablet apps (from the interview email).

## 7. Values and culture

- **Safety first, then usefulness**: "turns AI from a liability into a learning tool"; schools need "the guardrails and curriculum they need to say yes to AI with confidence".
- **Build, don't just consume**: "Instead of being a consumer, they're a creator"; "What if every kid could build and learn with AI, not just cheat with it?"
- **AI should guide, not do the thinking**: the Debugging Buddy gives hints; lessons ask students to plan, prompt, test and explain.
- **Teachers without a tech background must succeed**: "you don't need a technical background to lead the way".
- **Inclusion**: started as coding for girls ("connect programming with something that allows the girls to truly experience their creativity"); now for every student, "so no kid is left out".
- **Team**: "a small, international team with a big mission. We move fast, care deeply about educators and students, and love working together." Offices in Stockholm and NYC.
- Engineering: no public engineering blog; the only public repo is a fork of a Flutter code-editor widget (`code_field`), so Flutter/Dart is real in their stack.

## 8. Likely shapes of the task (inference)

All guesses from the product, ranked by how central they are to what imagi sells:

1. **The safety layer**: a gateway that takes a student prompt, screens it, forwards it to an AI tool, screens the answer, and records blocked items with a reason; a teacher Safety Monitor view; escalation alerts for the severe categories.
2. **Classroom setup with anonymous accounts**: a teacher creates a class, generates student logins (no personal data), turns AI access on or off.
3. **Credits and limits**: per-class or per-student credit limits with an end date; the class owner changes them, co-teachers only see usage; a district admin allocates credits to teachers.
4. **Projects and publishing**: students' projects, teacher approval before sharing or publishing.
5. **Multi-tool gateway**: one layer in front of several AI tools (Lovable, OpenAI, more to come).
6. **Rostering import** (Edlink, Clever, Google Classroom) under data minimisation.

For any of them, the first slice is usually: the data model (teacher, class, anonymous student, the main object) + one path end to end + the privacy rules visible in the model.

## 9. Open questions for the panel

- Who is the user of this task: teacher, student, district admin? Which age group?
- What exists already that this plugs into (auth, the moderation service, Edlink)? May we fake it?
- Which moderation do they use today, and what are the blocked categories? May a prototype use a simple rule-based check or a stub?
- May student data or prompts go to an outside AI model in the prototype? Which model and region (US / EU)?
- US only, or Sweden / EU too (GDPR, data in the EU)?
- What does "done" look like for the take-home: tests, deploy, Flutter app, README?
- Web first or tablet first?
