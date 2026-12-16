package com.classroomgate

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication
class ClassroomGateApplication

fun main(args: Array<String>) {
	runApplication<ClassroomGateApplication>(*args)
}
