package com.classroomgate

import org.springframework.boot.fromApplication
import org.springframework.boot.with


fun main(args: Array<String>) {
	fromApplication<ClassroomGateApplication>().with(TestcontainersConfiguration::class).run(*args)
}
