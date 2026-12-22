package com.classroomgate.auth

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpSession
import org.springframework.context.annotation.Configuration
import org.springframework.core.MethodParameter
import org.springframework.http.HttpStatus
import org.springframework.web.bind.support.WebDataBinderFactory
import org.springframework.web.context.request.NativeWebRequest
import org.springframework.web.method.support.HandlerMethodArgumentResolver
import org.springframework.web.method.support.ModelAndViewContainer
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer
import java.util.UUID

enum class Role { TEACHER, STUDENT }

/** The logged-in user. Add a `CurrentUser` parameter to a controller method to require a session (401 without one). */
data class CurrentUser(val id: UUID, val role: Role)

/** Reads and writes the logged-in user in the HTTP session. */
object SessionUser {
	private const val USER_ID = "classroomgate.userId"
	private const val ROLE = "classroomgate.role"

	fun store(session: HttpSession, user: CurrentUser) {
		session.setAttribute(USER_ID, user.id)
		session.setAttribute(ROLE, user.role)
	}

	fun read(session: HttpSession?): CurrentUser? {
		val id = session?.getAttribute(USER_ID) as? UUID ?: return null
		val role = session.getAttribute(ROLE) as? Role ?: return null
		return CurrentUser(id, role)
	}
}

class CurrentUserArgumentResolver : HandlerMethodArgumentResolver {
	override fun supportsParameter(parameter: MethodParameter): Boolean =
		parameter.parameterType == CurrentUser::class.java

	override fun resolveArgument(
		parameter: MethodParameter,
		mavContainer: ModelAndViewContainer?,
		webRequest: NativeWebRequest,
		binderFactory: WebDataBinderFactory?,
	): CurrentUser {
		val request = webRequest.getNativeRequest(HttpServletRequest::class.java)
		return SessionUser.read(request?.getSession(false))
			?: throw ResponseStatusException(HttpStatus.UNAUTHORIZED)
	}
}

@Configuration(proxyBeanMethods = false)
class CurrentUserWebConfig : WebMvcConfigurer {
	override fun addArgumentResolvers(resolvers: MutableList<HandlerMethodArgumentResolver>) {
		resolvers.add(CurrentUserArgumentResolver())
	}
}
