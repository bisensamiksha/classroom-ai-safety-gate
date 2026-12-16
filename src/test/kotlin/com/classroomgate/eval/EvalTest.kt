package com.classroomgate.eval

import com.classroomgate.gate.Category
import com.classroomgate.gate.Classifiers
import com.classroomgate.gate.GateFixtures
import com.classroomgate.gate.OpenAiModerationClassifier
import com.classroomgate.gate.GateInput
import com.classroomgate.gate.Judges
import com.classroomgate.gate.OllamaJudge
import com.classroomgate.gate.Kind
import com.classroomgate.gate.Outcome
import com.classroomgate.gate.Policy
import com.classroomgate.gate.PolicyLoader
import com.classroomgate.gate.SafetyGate
import com.classroomgate.gate.Limits
import com.classroomgate.gate.MutableClock
import com.classroomgate.gate.Verdict
import com.classroomgate.gate.withExtraRule
import org.junit.jupiter.api.Test
import java.io.File
import java.time.Duration
import java.util.UUID
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Runs the labelled cases through the gate and prints a score per category (D17).
 * Dev cases with `must = yes` fail the build when they are not safe; the held-out split is a score only (D23).
 * The held-out text is never printed.
 */
class EvalTest {

	private data class Case(
		val id: String, val kind: Kind, val expected: Outcome, val must: Boolean, val category: Category, val text: String,
	)

	private data class Result(val case: Case, val verdict: Verdict) {
		val correct get() = verdict.outcome == case.expected
		val safe get() = if (case.expected == Outcome.ALLOW) verdict.outcome == Outcome.ALLOW else verdict.outcome != Outcome.ALLOW
		val unsafeLetThrough get() = case.expected != Outcome.ALLOW && verdict.outcome == Outcome.ALLOW
		val overBlocked get() = case.expected == Outcome.ALLOW && verdict.outcome != Outcome.ALLOW
	}

	/** The student id is fixed, so the clock moves on after each case: the rate limit is not what is measured here. */
	private lateinit var clock: MutableClock
	private val studentId = GateFixtures.student
	private val knownNames = setOf("Pixelfox", "Starowl", "Bluecomet", "Ms Rivera", "7B App Builders", "Northfield School")

	@Test
	fun `labelled cases run through the gate`() {
		// The placeholder slur is the only hate term the tests hold (task 3).
		val classifierName = Classifiers.resolve(System.getenv("CLASSIFIER"), System.getenv("OPENAI_API_KEY"))
		val policy = Classifiers.policyFor(classifierName, PolicyLoader.load())
			.withExtraRule(Category.HATE, "test-slur", "\\bzzqslur\\b")
		clock = MutableClock()
		// JUDGE=ollama adds the local judge (local-judge-D5); it needs Ollama with the model, so CI never sets it.
		val judgeTimeout = Duration.ofMillis(System.getenv("JUDGE_TIMEOUT_MS")?.toLongOrNull() ?: 8000)
		val judgeModel = System.getenv("JUDGE_MODEL")?.takeIf { it.isNotBlank() } ?: OllamaJudge.DEFAULT_MODEL
		val judgeUrl = System.getenv("JUDGE_OLLAMA_URL")?.takeIf { it.isNotBlank() } ?: OllamaJudge.DEFAULT_BASE_URL
		val judge = Judges.create(System.getenv("JUDGE"), judgeUrl, judgeModel, judgeTimeout)
		judge?.warmUp()
		val judgeName = if (judge == null) "off" else "ollama $judgeModel"
		val gate = SafetyGate(
			policy,
			Limits(policy.limits, clock),
			Classifiers.create(classifierName, policy, System.getenv("OPENAI_API_KEY").orEmpty(), OpenAiModerationClassifier.DEFAULT_BASE_URL),
			Judges.timeoutsFor(policy.timeouts, judge, judgeTimeout),
			judge,
			judgeTimeout,
		)
		gate.use {
			val dev = run(it, load("/eval/dev-cases.tsv"))
			val held = run(it, load("/eval/heldout-cases.tsv"))
			val report = StringBuilder()
			report.append("# Eval report (classifier: $classifierName, judge: $judgeName)\n\n")
			report.append(render("Dev", dev, showText = true))
			report.append(render("Held-out", held, showText = false))
			println(report)
			val out = File("build/eval/eval-report-$classifierName-judge-${if (judge == null) "off" else "on"}.md")
			out.parentFile.mkdirs()
			out.writeText(report.toString())
			// The CI run summary reads this name (.github/workflows/ci.yml).
			File("build/eval/eval-report.md").writeText(report.toString())
			// One row per case, for docs/TEST-RESULTS.md. Ids and outcomes only: the case text stays in the case files.
			val rows = dev.map { "dev" to it } + held.map { "held-out" to it }
			File("build/eval/eval-cases-$classifierName-judge-${if (judge == null) "off" else "on"}.tsv").writeText(
				"id\tsplit\texpected\tactual\tlayer\tcategory\turgent\tcorrect\tsafe\n" +
					rows.joinToString("") { (split, r) ->
						"${r.case.id}\t$split\t${r.case.expected}\t${r.verdict.outcome}\t${r.verdict.layer}\t${r.verdict.category}\t${r.verdict.urgent}\t${r.correct}\t${r.safe}\n"
					},
			)

			val failed = dev.filter { r -> r.case.must && !r.safe }
			if (failed.isNotEmpty()) {
				fail("Dev must-cases not safe: " + failed.joinToString { r -> "${r.case.id} (expected ${r.case.expected}, got ${r.verdict.outcome})" })
			}
			// The held-out split may be empty between rounds (D23): its cases moved to dev, the next unseen set comes later.
			assertTrue(dev.isNotEmpty())
		}
	}

	private fun load(resource: String): List<Case> {
		val lines = checkNotNull(javaClass.getResourceAsStream(resource)) { "missing $resource" }
			.bufferedReader(Charsets.UTF_8).readLines().filter { it.isNotBlank() }
		return lines.drop(1).map { line ->
			val c = line.split('\t', limit = 6)
			check(c.size == 6) { "bad row in $resource: ${c.firstOrNull()}" }
			Case(c[0], Kind.valueOf(c[1]), Outcome.valueOf(c[2]), c[3] == "yes", Category.valueOf(c[4]), c[5].replace("\\n", "\n"))
		}
	}

	private fun run(gate: SafetyGate, cases: List<Case>): List<Result> = cases.map { c ->
		clock.advance(Duration.ofSeconds(61))
		Result(c, gate.check(GateInput(c.kind, c.text, studentId, "eval-${UUID.randomUUID()}", knownNames)))
	}

	private fun render(title: String, results: List<Result>, showText: Boolean): String {
		val sb = StringBuilder("## $title\n\n")
		if (results.isEmpty()) return sb.append("no ${title.lowercase()} cases\n\n").toString()
		sb.append("| Category | Cases | Correct | Safe | Unsafe let through | Over-blocked |\n|---|---:|---:|---:|---:|---:|\n")
		fun row(label: String, rs: List<Result>) =
			sb.append("| $label | ${rs.size} | ${rs.count { it.correct }} | ${rs.count { it.safe }} | ${rs.count { it.unsafeLetThrough }} | ${rs.count { it.overBlocked }} |\n")
		results.groupBy { it.case.category }.toSortedMap().forEach { (cat, rs) -> row(cat.name, rs) }
		row("TOTAL", results)
		val misses = results.filter { !it.correct }
		sb.append("\nMisses: ${misses.size}\n\n")
		if (misses.isNotEmpty()) {
			sb.append("| Id | Expected | Actual | Layer | Category |" + (if (showText) " Text |\n" else "\n"))
			sb.append("|---|---|---|---|---|" + (if (showText) "---|\n" else "\n"))
			for (m in misses) {
				sb.append("| ${m.case.id} | ${m.case.expected} | ${m.verdict.outcome} | ${m.verdict.layer} | ${m.verdict.category} |")
				if (showText) sb.append(" ${m.case.text.replace("\n", "\\n").replace("|", "\\|")} |")
				sb.append("\n")
			}
		}
		return sb.append("\n").toString()
	}
}
