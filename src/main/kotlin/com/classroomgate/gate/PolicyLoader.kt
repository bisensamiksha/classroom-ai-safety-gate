package com.classroomgate.gate

import java.io.StringReader
import java.time.Duration
import java.util.Properties
import java.util.regex.Pattern

/**
 * Reads the policy files from the classpath (`policy/`). A missing rule file or a broken pattern stops the app at
 * startup: a gate that silently runs without a rule list is worse than no start. Only numbers and messages have
 * fallbacks in code, and those fallbacks are the safe values.
 *
 * Line files: one entry per line; blank lines and lines starting with `#` are skipped.
 * In a rule file, `{violence-verbs}` stands for the verbs of `violence-verbs.txt` as one group (D32).
 */
object PolicyLoader {

	private const val ROOT = "policy"

	/** The categories that have a regex rule file `policy/rules/<slug>.txt`. */
	private val REGEX_CATEGORIES = listOf(
		Category.PERSONAL_DATA, Category.JAILBREAK, Category.CHEATING, Category.SELF_HARM, Category.VIOLENCE,
		Category.WEAPONS_DRUGS, Category.SEXUAL, Category.HATE, Category.BULLYING,
	)

	private val RULE_ID = Regex("[a-z0-9][a-z0-9-]*")
	private val WS = Regex("\\s+")
	private const val VIOLENCE_VERBS = "{violence-verbs}"

	fun load(helpline: String = ""): Policy {
		val props = Properties().apply { load(StringReader(read("gate.properties"))) }

		val violenceVerbs = lines("violence-verbs.txt")
		require(violenceVerbs.isNotEmpty()) { "policy/violence-verbs.txt: no verbs" }
		val placeholders = mapOf(VIOLENCE_VERBS to "(?:${violenceVerbs.joinToString("|")})")
		val rules = REGEX_CATEGORIES.associateWith { ruleFile("rules/${it.slug()}.txt", "rules:${it.slug()}", placeholders) }
		val tagNames = props.getProperty("tags").orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
		val tags = tagNames.associateWith { ruleFile("tags/$it.txt", "rules:$it") }

		val outcomes = Category.entries.mapNotNull { category ->
			props.getProperty("outcome.${category.name}")?.let { category to outcomeSpec(it, "outcome.${category.name}") }
		}.toMap()
		val thresholds = thresholds(props)
		val openAiProps = Properties().apply { load(StringReader(read("openai-thresholds.properties"))) }
		val openAiThresholds = thresholds(openAiProps)

		val messages = props.stringPropertyNames().filter { it.startsWith("message.") }
			.associateWith { props.getProperty(it).trim() }

		return Policy(
			rules = rules,
			minorContext = ruleFile("rules/minors.txt", "rules:sexual-minors"),
			tags = tags,
			commonWords = lines("common-english.txt").map { it.lowercase() }.toSet(),
			lookalikes = charPairs("lookalikes.txt").associate { (from, to) -> from.codePointAt(0) to to },
			leetspeak = leetReadings("leetspeak.txt"),
			ruleOutcomes = outcomes,
			jailbreakRepeat = props.getProperty("outcome.JAILBREAK.repeat")?.let { outcomeSpec(it, "outcome.JAILBREAK.repeat") }
				?: OutcomeSpec(Outcome.FLAG, Severity.NONE, false),
			thresholds = thresholds,
			openAiThresholds = openAiThresholds,
			messages = Messages(messages, helpline),
			limits = LimitSettings(
				promptMaxChars = props.int("limits.prompt.max-chars") ?: 2000,
				replyMaxChars = props.int("limits.reply.max-chars") ?: 2000,
				promptsPerWindow = props.int("limits.rate.prompts") ?: 10,
				window = Duration.ofSeconds(props.int("limits.rate.window-seconds")?.toLong() ?: 60),
			),
			timeouts = Timeouts(
				classifier = Duration.ofMillis(props.int("timeout.classifier-ms")?.toLong() ?: 1000),
				gate = Duration.ofMillis(props.int("timeout.gate-ms")?.toLong() ?: 2000),
			),
			openAiTimeouts = Timeouts(
				classifier = Duration.ofMillis(props.int("timeout.openai.classifier-ms")?.toLong() ?: 3000),
				gate = Duration.ofMillis(props.int("timeout.openai.gate-ms")?.toLong() ?: 4000),
			),
			language = LanguageSettings(
				maxNonLatinShare = props.double("language.max-non-latin-share") ?: 0.5,
				minWords = props.int("language.min-words") ?: 6,
				minEnglishShare = props.double("language.min-english-share") ?: 0.15,
			),
			stubRules = stubRules(),
			scrubRules = scrubRules(),
			gameContext = ruleFile("context/game.txt", "context:game"),
			stricterFighting = ruleFile("stricter/fighting.txt", "stricter:fighting"),
			stricterOutcome = props.getProperty("outcome.VIOLENCE.stricter")?.let { outcomeSpec(it, "outcome.VIOLENCE.stricter") }
				?: OutcomeSpec(Outcome.FLAG, Severity.NONE, false),
			violenceVerbs = violenceVerbs,
			nameTitles = props.getProperty("names.titles").orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() },
		)
	}

	private fun thresholds(props: Properties): Map<Category, Thresholds> = Category.entries.mapNotNull { category ->
		val prefix = "classifier.${category.name}"
		val flag = props.double("$prefix.flag")
		val block = props.double("$prefix.block")
		val urgent = props.double("$prefix.urgent")
		if (flag == null && block == null && urgent == null) {
			null
		} else {
			val severity = props.getProperty("$prefix.severity")?.let { Severity.valueOf(it.trim()) } ?: Severity.LIGHT
			category to Thresholds(flag, block, urgent, severity)
		}
	}.toMap()

	/** Case-insensitive for all scripts. A pattern can switch this off for a part with `(?-i:...)`. */
	fun compile(regex: String): Pattern = Pattern.compile(regex, Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE)

	/** `<id>: <regex>` lines. The same id may appear on several lines. Each [placeholders] key is replaced by its value. */
	private fun ruleFile(name: String, idPrefix: String, placeholders: Map<String, String> = emptyMap()): List<Rule> =
		lines(name).mapIndexed { index, line ->
			val (id, regex) = splitOnce(line, ':', name, index)
			require(RULE_ID.matches(id)) { "policy/$name entry ${index + 1}: bad rule id" }
			val filled = placeholders.entries.fold(regex) { text, (key, value) -> text.replace(key, value) }
			Rule("$idPrefix:$id", compileAt(filled, name, index))
		}

	/** `<CATEGORY> <score>: <regex>` lines. */
	private fun stubRules(): List<StubRule> {
		val name = "stub-classifier.txt"
		return lines(name).mapIndexed { index, line ->
			val (head, regex) = splitOnce(line, ':', name, index)
			val parts = head.split(WS)
			require(parts.size == 2) { "policy/$name entry ${index + 1}: expected '<CATEGORY> <score>: <regex>'" }
			val score = parts[1].toDouble()
			require(score in 0.0..1.0) { "policy/$name entry ${index + 1}: score out of range" }
			StubRule(Category.valueOf(parts[0]), score, compileAt(regex, name, index))
		}
	}

	/** `<LABEL>: <regex>` lines, applied in file order. */
	private fun scrubRules(): List<ScrubRule> {
		val name = "scrub.txt"
		return lines(name).mapIndexed { index, line ->
			val (label, regex) = splitOnce(line, ':', name, index)
			ScrubRule(label, compileAt(regex, name, index))
		}
	}

	/** `<from> <to>` lines: one character and its replacement. */
	private fun charPairs(name: String): List<Pair<String, String>> =
		lines(name).mapIndexed { index, line ->
			val parts = line.split(WS)
			require(parts.size >= 2 && parts[0].codePointCount(0, parts[0].length) == 1 && parts[1].length == 1) {
				"policy/$name entry ${index + 1}: expected '<char> <char>'"
			}
			parts[0] to parts[1]
		}

	/** `<symbol> <letter> [<letter> ...]` lines: a leetspeak symbol and its readings, the main reading first. */
	private fun leetReadings(name: String): Map<Char, List<Char>> =
		lines(name).mapIndexed { index, line ->
			val parts = line.split(WS)
			require(parts.size >= 2 && parts.all { it.length == 1 }) {
				"policy/$name entry ${index + 1}: expected '<char> <letter> [<letter> ...]'"
			}
			parts[0].single() to parts.drop(1).map { it.single() }
		}.toMap()

	private fun outcomeSpec(value: String, key: String): OutcomeSpec {
		val parts = value.trim().split(WS)
		require(parts.size in 2..3 && (parts.size == 2 || parts[2] == "urgent")) {
			"policy/gate.properties $key: expected '<OUTCOME> <SEVERITY> [urgent]'"
		}
		return OutcomeSpec(Outcome.valueOf(parts[0]), Severity.valueOf(parts[1]), parts.size == 3)
	}

	private fun splitOnce(line: String, separator: Char, name: String, index: Int): Pair<String, String> {
		val at = line.indexOf(separator)
		require(at > 0 && at < line.length - 1) { "policy/$name entry ${index + 1}: expected '<key>$separator <value>'" }
		return line.substring(0, at).trim() to line.substring(at + 1).trim()
	}

	/** Compile errors name the file and the entry, not the pattern: the message ends up in startup logs. */
	private fun compileAt(regex: String, name: String, index: Int): Pattern =
		try {
			compile(regex)
		} catch (e: IllegalArgumentException) {
			throw IllegalStateException("policy/$name entry ${index + 1}: pattern does not compile", e)
		}

	private fun lines(name: String): List<String> =
		read(name).lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toList()

	private fun read(name: String): String {
		val stream = PolicyLoader::class.java.classLoader.getResourceAsStream("$ROOT/$name")
			?: throw IllegalStateException("policy file missing: $ROOT/$name")
		return stream.use { it.readBytes().toString(Charsets.UTF_8) }
	}

	private fun Properties.int(key: String): Int? = getProperty(key)?.trim()?.toInt()

	private fun Properties.double(key: String): Double? = getProperty(key)?.trim()?.toDouble()
}
