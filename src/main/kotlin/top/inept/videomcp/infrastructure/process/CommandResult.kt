package top.inept.videomcp.infrastructure.process

data class CommandResult(
    val command: List<String>,
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
) {
    val success: Boolean
        get() = exitCode == 0
}
