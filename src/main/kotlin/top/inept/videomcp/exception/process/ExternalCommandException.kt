package top.inept.videomcp.exception.process

import top.inept.videomcp.infrastructure.process.CommandResult

class ExternalCommandException(
    val result: CommandResult,
    message: String,
    cause: Throwable? = null
) : RuntimeException(message, cause)
