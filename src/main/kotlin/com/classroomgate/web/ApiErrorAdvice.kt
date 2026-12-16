package com.classroomgate.web

import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatusCode
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.ErrorResponse
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.server.ResponseStatusException
import tools.jackson.core.JacksonException

/** The error reply: a fixed message and, for a rejected request, the field names. Never request text. */
data class ApiError(val error: String, val fields: List<String> = emptyList())

/**
 * A request field that failed a check done by hand (for example a blank prompt, checked after the identity check
 * instead of with `@Valid`). Holds the field names only, never the value; no message and no stack trace.
 */
class InvalidFieldsException(val fields: List<String>) : RuntimeException(null, null, false, false)

/**
 * The one error handler for the API. A request body can hold student data (non-negotiable 5), so no reply and
 * no log line here holds a rejected value, a request body or an exception message: field names, statuses and
 * exception types only.
 */
@RestControllerAdvice
class ApiErrorAdvice {

	private val log = LoggerFactory.getLogger(javaClass)

	@ExceptionHandler(MethodArgumentNotValidException::class)
	fun invalidBody(ex: MethodArgumentNotValidException): ResponseEntity<ApiError> =
		badRequest(ex.bindingResult.fieldErrors.map { it.field }.distinct())

	@ExceptionHandler(HttpMessageNotReadableException::class)
	fun unreadableBody(ex: HttpMessageNotReadableException): ResponseEntity<ApiError> =
		badRequest(jsonFieldPath(ex)?.let { listOf(it) } ?: emptyList())

	@ExceptionHandler(InvalidFieldsException::class)
	fun invalidFields(ex: InvalidFieldsException): ResponseEntity<ApiError> = badRequest(ex.fields)

	@ExceptionHandler(MethodArgumentTypeMismatchException::class)
	fun badParameter(ex: MethodArgumentTypeMismatchException): ResponseEntity<ApiError> =
		badRequest(listOf(ex.name))

	@ExceptionHandler(ResponseStatusException::class)
	fun statusException(ex: ResponseStatusException): ResponseEntity<ApiError> = withStatus(ex.statusCode)

	@ExceptionHandler(Exception::class)
	fun unexpected(ex: Exception): ResponseEntity<ApiError> {
		// Spring MVC's own errors (unknown path, wrong method, wrong media type) keep their status.
		if (ex is ErrorResponse && !ex.statusCode.is5xxServerError) {
			return withStatus(ex.statusCode)
		}
		// The type and the throwing line only: an exception message can hold request text.
		log.error("unhandled exception type={} at={}", ex.javaClass.name, ex.stackTrace.firstOrNull())
		return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ApiError("Something went wrong"))
	}

	private fun badRequest(fields: List<String>): ResponseEntity<ApiError> {
		log.info("request rejected status=400 fields={}", fields)
		return ResponseEntity.badRequest().body(ApiError("Invalid request", fields))
	}

	private fun withStatus(status: HttpStatusCode): ResponseEntity<ApiError> {
		val message = HttpStatus.resolve(status.value())?.reasonPhrase ?: "Error"
		return ResponseEntity.status(status).body(ApiError(message))
	}

	/** The JSON path of the field Jackson could not read (for example `userId`), or null for broken JSON. */
	private fun jsonFieldPath(ex: HttpMessageNotReadableException): String? {
		val jackson = generateSequence<Throwable>(ex) { it.cause }.filterIsInstance<JacksonException>().firstOrNull()
		val names = jackson?.path?.mapNotNull { it.propertyName } ?: return null
		return names.joinToString(".").ifEmpty { null }
	}
}
