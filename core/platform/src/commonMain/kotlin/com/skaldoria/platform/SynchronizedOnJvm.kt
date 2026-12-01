@file:OptIn(kotlin.ExperimentalMultiplatform::class)
package com.skaldoria.platform

@OptionalExpectation
@Target(AnnotationTarget.FUNCTION)
expect annotation class SynchronizedOnJvm()
