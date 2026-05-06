package top.inept.videomcp.infrastructure.process

import jakarta.annotation.PreDestroy
import org.springframework.stereotype.Component
import top.inept.videomcp.exception.process.ExternalCommandException
import java.io.BufferedReader
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@Component
class ExternalProcessRunner(
    private val executableResolver: ExecutableResolver,
) {
    private val streamExecutor: ExecutorService = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "external-process-stream-${threadCounter.incrementAndGet()}").apply {
            isDaemon = true
        }
    }

    fun run(
        command: List<String>,
        workingDirectory: Path,
        timeout: Duration
    ): CommandResult {
        require(command.isNotEmpty()) { "command must not be empty" }

        val resolvedCommand = executableResolver.resolveCommand(command, workingDirectory)
        val builder = ProcessBuilder(resolvedCommand)
            .directory(workingDirectory.toFile())
            .redirectErrorStream(false)

        val process = try {
            builder.start()
        } catch (cause: IOException) {
            throw ExternalCommandException(
                result = CommandResult(
                    command = resolvedCommand,
                    exitCode = -1,
                    stdout = "",
                    stderr = cause.message.orEmpty()
                ),
                message = "Failed to start external command '${command.first()}' as '${resolvedCommand.first()}' in $workingDirectory: ${cause.message}. " +
                    "If the command is installed, configure an absolute executable path or ensure it is available in the application process PATH.",
                cause = cause
            )
        }

        val stdoutFuture = process.inputStream.bufferedReader(StandardCharsets.UTF_8).readTextAsync()
        val stderrFuture = process.errorStream.bufferedReader(StandardCharsets.UTF_8).readTextAsync()

        val finished = try {
            process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)
        } catch (cause: InterruptedException) {
            process.destroyForcibly()
            runCatching { process.waitFor(KILL_WAIT_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS) }
            Thread.currentThread().interrupt()
            throw ExternalCommandException(
                result = CommandResult(
                    command = resolvedCommand,
                    exitCode = -1,
                    stdout = stdoutFuture.getOrDefault(),
                    stderr = stderrFuture.getOrDefault()
                ),
                message = "Command interrupted: ${resolvedCommand.joinToString(" ")}",
                cause = cause
            )
        }
        if (!finished) {
            process.destroyForcibly()
            process.waitFor(KILL_WAIT_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)
            throw ExternalCommandException(
                result = CommandResult(
                    command = resolvedCommand,
                    exitCode = -1,
                    stdout = stdoutFuture.getOrDefault(),
                    stderr = stderrFuture.getOrDefault()
                ),
                message = "Command timed out after ${timeout.seconds}s: ${resolvedCommand.joinToString(" ")}"
            )
        }

        return CommandResult(
            command = resolvedCommand,
            exitCode = process.exitValue(),
            stdout = stdoutFuture.getOrDefault(),
            stderr = stderrFuture.getOrDefault()
        )
    }

    private fun BufferedReader.readTextAsync(): CompletableFuture<String> {
        return CompletableFuture.supplyAsync({
            use { it.readTextBounded(MAX_CAPTURED_OUTPUT_CHARS) }
        }, streamExecutor)
    }

    private fun CompletableFuture<String>.getOrDefault(): String {
        return runCatching { get(2, TimeUnit.SECONDS) }.getOrDefault("")
    }

    private fun BufferedReader.readTextBounded(maxChars: Int): String {
        val output = StringBuilder()
        val buffer = CharArray(DEFAULT_BUFFER_SIZE)
        var truncated = false
        while (true) {
            val read = read(buffer)
            if (read == -1) {
                break
            }
            val remaining = maxChars - output.length
            if (remaining > 0) {
                val charsToAppend = minOf(read, remaining)
                output.append(buffer, 0, charsToAppend)
                if (read > charsToAppend) {
                    truncated = true
                }
            } else if (read > 0) {
                truncated = true
            }
        }
        if (truncated) {
            output.append(System.lineSeparator())
            output.append("[output truncated after ")
            output.append(maxChars)
            output.append(" chars]")
        }
        return output.toString()
    }

    @PreDestroy
    fun shutdown() {
        streamExecutor.shutdownNow()
    }

    private companion object {
        val KILL_WAIT_TIMEOUT: Duration = Duration.ofSeconds(5)
        const val MAX_CAPTURED_OUTPUT_CHARS = 256 * 1024
        val threadCounter = AtomicInteger()
    }
}
