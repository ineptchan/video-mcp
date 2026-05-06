package top.inept.videomcp.infrastructure.process

import org.springframework.stereotype.Component
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.TimeUnit

@Component
class ExecutableResolver {
    fun resolveCommand(command: List<String>, workingDirectory: Path): List<String> {
        if (command.isEmpty()) {
            return command
        }
        val resolvedExecutable = resolve(command.first(), workingDirectory)
        return if (resolvedExecutable == command.first()) {
            command
        } else {
            listOf(resolvedExecutable) + command.drop(1)
        }
    }

    fun resolve(executable: String, workingDirectory: Path? = null): String {
        val cleanExecutable = executable.trim().removeSurrounding("\"")
        if (cleanExecutable.isBlank() || !isWindows() || cleanExecutable.looksLikePath()) {
            return if (cleanExecutable.isBlank()) executable else cleanExecutable
        }

        val resolved = resolveInSearchPaths(
            executable = cleanExecutable,
            searchPaths = searchPaths(workingDirectory)
        )
        return resolved?.toString() ?: cleanExecutable
    }

    internal fun resolveInSearchPaths(executable: String, searchPaths: List<Path>): Path? {
        val candidateNames = executable.candidateNames()
        return searchPaths.asSequence()
            .flatMap { directory ->
                candidateNames.asSequence().map { name -> directory.resolve(name) }
            }
            .map { it.toAbsolutePath().normalize() }
            .firstOrNull { Files.isRegularFile(it) }
    }

    private fun searchPaths(workingDirectory: Path?): List<Path> {
        val directories = linkedSetOf<Path>()
        workingDirectory?.let { directories.add(it.toAbsolutePath().normalize()) }
        pathValues()
            .flatMap { it.split(';') }
            .map { expandWindowsEnvironmentVariables(it.trim().trim('"')) }
            .filter { it.isNotBlank() }
            .mapNotNull { path -> runCatching { Path.of(path).toAbsolutePath().normalize() }.getOrNull() }
            .forEach { directories.add(it) }
        return directories.toList()
    }

    private fun pathValues(): List<String> {
        return buildList {
            listOf("PATH", "Path").mapNotNull { System.getenv(it) }.forEach(::add)
            windowsRegistryPathValues().forEach(::add)
        }.distinct()
    }

    private fun windowsRegistryPathValues(): List<String> {
        if (!isWindows()) {
            return emptyList()
        }
        return listOf(
            """HKCU\Environment""",
            """HKLM\SYSTEM\CurrentControlSet\Control\Session Manager\Environment"""
        ).mapNotNull(::readRegistryPathValue)
    }

    private fun readRegistryPathValue(key: String): String? {
        val reg = systemRoot()?.resolve("System32")?.resolve("reg.exe")?.toString() ?: "reg.exe"
        val process = try {
            ProcessBuilder(reg, "query", key, "/v", "Path")
                .redirectErrorStream(true)
                .start()
        } catch (_: IOException) {
            return null
        }

        val finished = process.waitFor(REG_QUERY_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)
        if (!finished) {
            process.destroyForcibly()
            return null
        }
        if (process.exitValue() != 0) {
            return null
        }

        return process.inputStream.bufferedReader().useLines { lines ->
            lines.mapNotNull { line ->
                val parts = line.trim().split(Regex("\\s+"), limit = 3)
                parts.takeIf { it.size == 3 && it[0].equals("Path", ignoreCase = true) }?.get(2)
            }.firstOrNull()
        }?.let(::expandWindowsEnvironmentVariables)
    }

    private fun systemRoot(): Path? {
        return listOfNotNull(System.getenv("SystemRoot"), System.getenv("WINDIR"))
            .firstNotNullOfOrNull { value -> runCatching { Path.of(value) }.getOrNull() }
    }

    private fun expandWindowsEnvironmentVariables(value: String): String {
        return windowsEnvironmentVariable.replace(value) { match ->
            System.getenv(match.groupValues[1]) ?: match.value
        }
    }

    private fun String.looksLikePath(): Boolean {
        return contains('\\') || contains('/') || contains(':') || startsWith(".")
    }

    private fun String.candidateNames(): List<String> {
        val hasExtension = Path.of(this).fileName.toString().substringAfterLast('.', "").isNotBlank()
        if (hasExtension) {
            return listOf(this)
        }
        val extensions = System.getenv("PATHEXT")
            ?.split(';')
            ?.mapNotNull { it.trim().lowercase().takeIf(String::isNotBlank) }
            ?.takeIf { it.isNotEmpty() }
            ?: listOf(".com", ".exe", ".bat", ".cmd")
        return listOf(this) + extensions.map { extension -> this + extension }
    }

    private fun isWindows(): Boolean {
        return System.getProperty("os.name").startsWith("Windows", ignoreCase = true)
    }

    private companion object {
        val REG_QUERY_TIMEOUT: Duration = Duration.ofSeconds(2)
        val windowsEnvironmentVariable = Regex("%([^%]+)%")
    }
}
