package com.carlink

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.scheduling.annotation.EnableScheduling

@SpringBootApplication
@EnableScheduling
class CarLinkApplication

fun main(args: Array<String>) {
    runApplication<CarLinkApplication>(*args) // "*" entpackt ein Array in einzelne Argumente
}
