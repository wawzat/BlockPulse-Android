package com.example.ssh

/**
 * Validates SSH connection parameters and constructs shell-safe remote command strings
 * to prevent shell injection or unintended path traversal when invoking server scripts.
 */
object CommandSanitizer {

    private val HOST_REGEX = Regex("^[A-Za-z0-9._:\\-\\[\\]]{1,253}$")
    private val USERNAME_REGEX = Regex("^[A-Za-z0-9._@\\-]{1,64}$")
    private val FORBIDDEN_SHELL_CHARS = charArrayOf(
        ';', '|', '&', '`', '$', '(', ')', '<', '>', '\n', '\r', '\u0000', '\\', '*', '?', '"',
    )

    fun validateHost(rawHost: String): Result<String> {
        val host = rawHost.trim()
        if (host.isEmpty()) {
            return Result.failure(IllegalArgumentException("Server IP address or hostname is required."))
        }
        if (!HOST_REGEX.matches(host)) {
            return Result.failure(
                IllegalArgumentException("Server IP or host contains invalid characters."),
            )
        }
        return Result.success(host)
    }

    fun validatePort(port: Int): Result<Int> {
        if (port !in 1..65535) {
            return Result.failure(IllegalArgumentException("SSH port must be between 1 and 65535."))
        }
        return Result.success(port)
    }

    fun validateUsername(rawUsername: String): Result<String> {
        val username = rawUsername.trim()
        if (username.isEmpty()) {
            return Result.failure(IllegalArgumentException("SSH username is required."))
        }
        if (!USERNAME_REGEX.matches(username)) {
            return Result.failure(
                IllegalArgumentException("Username contains unsupported characters."),
            )
        }
        return Result.success(username)
    }

    fun validateScriptPath(rawPath: String): Result<String> {
        val path = rawPath.trim()
        if (path.isEmpty()) return Result.success("")
        if (path.indexOfAny(FORBIDDEN_SHELL_CHARS) >= 0) {
            return Result.failure(
                IllegalArgumentException("Script path contains unsupported shell characters."),
            )
        }
        val segments = path.split('/')
        if (segments.any { it == ".." }) {
            return Result.failure(
                IllegalArgumentException("Script path cannot contain '..' traversal segments."),
            )
        }
        return Result.success(path.trimEnd('/'))
    }

    fun validateScriptName(rawName: String): Result<String> {
        val name = rawName.trim()
        if (name.isEmpty()) {
            return Result.failure(IllegalArgumentException("Script name is required."))
        }
        if (name.contains('/') || name == "." || name == ".." || name.contains("..")) {
            return Result.failure(
                IllegalArgumentException("Script name must be a single filename without slashes or '..'."),
            )
        }
        if (name.indexOfAny(FORBIDDEN_SHELL_CHARS) >= 0) {
            return Result.failure(
                IllegalArgumentException("Script name contains unsupported shell characters."),
            )
        }
        return Result.success(name)
    }

    /**
     * Joins [scriptPath] and [scriptName] into a POSIX single-quoted command string.
     * Supports leading "~/" by safely expanding "$HOME" outside single quotes.
     */
    fun buildSafeExecCommand(scriptPath: String, scriptName: String): Result<String> {
        val validPath = validateScriptPath(scriptPath).getOrElse { return Result.failure(it) }
        val validName = validateScriptName(scriptName).getOrElse { return Result.failure(it) }

        val command = when {
            validPath.isEmpty() -> posixSingleQuote("./$validName")
            validPath == "~" -> "\"\$HOME\"/${posixSingleQuote(validName)}"
            validPath.startsWith("~/") -> {
                val remainder = validPath.removePrefix("~/").trimStart('/')
                val joined = if (remainder.isEmpty()) validName else "$remainder/$validName"
                "\"\$HOME\"/${posixSingleQuote(joined)}"
            }
            else -> posixSingleQuote("$validPath/$validName")
        }
        return Result.success(command)
    }

    fun previewCommand(scriptPath: String, scriptName: String): String {
        if (scriptName.isBlank()) return "Enter script path and name"
        return buildSafeExecCommand(scriptPath, scriptName).getOrElse { error ->
            "Invalid: ${error.message}"
        }
    }

    private fun posixSingleQuote(value: String): String {
        return "'" + value.replace("'", "'\"'\"'") + "'"
    }
}
