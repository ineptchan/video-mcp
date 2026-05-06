package top.inept.videomcp.common

data class Dimension(
    /**
     * 宽度
     */
    val width: Int,

    /**
     * 高度
     */
    val height: Int,

    /**
     * 是否将宽高对换
     */
    val rotate: Int,
)