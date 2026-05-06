package top.inept.videomcp.resources.bilibili

import org.springframework.ai.mcp.annotation.McpResource
import org.springframework.stereotype.Service

@Service
class BilibiliVideoResource {

    @McpResource(
        uri = "bilibili://video/tools",
        name = "Bilibili Video Tools",
        description = "Describe available Bilibili video MCP tools and their input requirements.",
        mimeType = "application/json"
    )
    fun videoTools(): String {
        return """
            {
              "name": "Bilibili Video Tools",
              "description": "Read-only MCP resources and tools for querying Bilibili video information.",
              "tools": [
                {
                  "name": "bilibili_video_online_total",
                  "description": "Get the current online viewer count for a specific Bilibili video page when cid is already known.",
                  "requiredParams": ["cid"],
                  "optionalParams": ["aid", "bvid"],
                  "validation": [
                    "Either aid or bvid must be provided.",
                    "cid must be a positive integer."
                  ],
                  "returns": {
                    "total": "Total online viewer count across all clients, displayed as Bilibili text, for example \"10万+\".",
                    "count": "Current online viewer count on the web client, displayed as Bilibili text."
                  },
                  "notes": [
                    "Read-only.",
                    "Use this tool when the concrete page cid is known."
                  ]
                },
                {
                  "name": "bilibili_video_online_total_auto_cid",
                  "description": "Get the current online viewer count for a single-page Bilibili video by automatically resolving cid from the page list.",
                  "requiredParams": [],
                  "optionalParams": ["aid", "bvid"],
                  "validation": [
                    "Either aid or bvid must be provided.",
                    "The target video must have exactly one page.",
                    "For multi-page videos, call bilibili_video_online_total with an explicit cid."
                  ],
                  "returns": {
                    "total": "Total online viewer count across all clients, displayed as Bilibili text, for example \"10万+\".",
                    "count": "Current online viewer count on the web client, displayed as Bilibili text."
                  },
                  "notes": [
                    "Read-only.",
                    "This tool calls the Bilibili page list API first to resolve cid."
                  ]
                }
              ]
            }
        """.trimIndent()
    }
}