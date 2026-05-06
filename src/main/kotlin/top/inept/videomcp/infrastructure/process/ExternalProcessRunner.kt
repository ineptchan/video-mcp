package top.inept.videomcp.infrastructure.process

import org.springframework.stereotype.Component
import top.inept.videomcp.exception.process.ExternalCommandException
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@Component
class ExternalProcessRunner {
    fun run(
        command: List<String>,
        workingDirectory: Path,
        timeout: Duration
    ): CommandResult {
        require(command.isNotEmpty()) { "command must not be empty" }

        val builder = ProcessBuilder(command)
            .directory(workingDirectory.toFile())
            .redirectErrorStream(false)

        val process = try {
            builder.start()
        } catch (cause: IOException) {
            throw ExternalCommandException(
                result = CommandResult(
                    command = command,
                    exitCode = -1,
                    stdout = "",
                    stderr = cause.message.orEmpty()
                ),
                message = "Failed to start external command '${command.first()}' in $workingDirectory: ${cause.message}. " +
                    "If the command is installed, configure an absolute executable path or ensure it is available in the application process PATH.",
                cause = cause
            )
        }

        val stdoutFuture = process.inputStream.bufferedReader(StandardCharsets.UTF_8).readTextAsync()
        val stderrFuture = process.errorStream.bufferedReader(StandardCharsets.UTF_8).readTextAsync()

        val finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)
        if (!finished) {
            process.destroyForcibly()
            throw ExternalCommandException(
                result = CommandResult(
                    command = command,
                    exitCode = -1,
                    stdout = stdoutFuture.getOrDefault(),
                    stderr = stderrFuture.getOrDefault()
                ),
                message = "Command timed out after ${timeout.seconds}s: ${command.joinToString(" ")}"
            )
        }

        return CommandResult(
            command = command,
            exitCode = process.exitValue(),
            stdout = stdoutFuture.getOrDefault(),
            stderr = stderrFuture.getOrDefault()
        )
    }

    private fun java.io.BufferedReader.readTextAsync(): CompletableFuture<String> {
        return CompletableFuture.supplyAsync {
            use { it.readText() }
        }
    }

    private fun CompletableFuture<String>.getOrDefault(): String {
        return runCatching { get(2, TimeUnit.SECONDS) }.getOrDefault("")
    }
}
