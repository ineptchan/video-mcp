package top.inept.videomcp.infrastructure.process

import org.springframework.stereotype.Component
import top.inept.videomcp.exception.process.ExternalCommandException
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

        val process = ProcessBuilder(command)
            .directory(workingDirectory.toFile())
            .redirectErrorStream(false)
            .start()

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
