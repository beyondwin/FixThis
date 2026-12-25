package io.github.beyondwin.fixthis.cli

private val applicationIdPattern = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

/** `adb shell` joins its arguments into one device shell command, so an unchecked id could run other commands. */
internal fun requireApplicationId(value: String): String {
    require(applicationIdPattern.matches(value)) { "Invalid Android application id: $value" }
    return value
}
