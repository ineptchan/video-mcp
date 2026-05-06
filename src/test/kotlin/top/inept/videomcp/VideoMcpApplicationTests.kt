package top.inept.videomcp

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import tools.jackson.databind.ObjectMapper
import tools.jackson.module.kotlin.readValue
import io.modelcontextprotocol.spec.McpSchema
import top.inept.videomcp.clients.bilibili.response.VideoViewResponse
import top.inept.videomcp.common.BilibiliResponse
import top.inept.videomcp.resources.video.VideoProcessingToolsResource
import top.inept.videomcp.service.video.TranscriptFormatter
import top.inept.videomcp.service.video.VideoAnalysisService
import top.inept.videomcp.service.video.VideoClipAnalysisService
import top.inept.videomcp.service.video.VideoCacheService
import top.inept.videomcp.service.video.analysisResourcesWithServerOverrides
import top.inept.videomcp.service.video.model.TranscriptSegment
import java.nio.file.Files
import java.util.Base64
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@SpringBootTest
class VideoMcpApplicationTests {

    @Autowired
    lateinit var objectMapper: ObjectMapper

    @Autowired
    lateinit var videoCacheService: VideoCacheService

    @Autowired
    lateinit var videoProcessingToolsResource: VideoProcessingToolsResource

    @Test
    fun contextLoads() {
    }

    @Test
    fun parsesBilibiliVideoViewResponse() {
        val response = objectMapper.readValue<BilibiliResponse<VideoViewResponse>>(
            """
			{
			  "code": 0,
			  "message": "OK",
			  "ttl": 1,
			  "data": {
			    "bvid": "BV1ex411J7GE",
			    "aid": 13502509,
			    "videos": 32,
			    "tid": 47,
			    "tid_v2": 2037,
			    "tname": "",
			    "tname_v2": "",
			    "copyright": 2,
			    "pic": "http://i0.hdslb.com/bfs/archive/9b012055ff0928e863eb9f2da9c472387c39d9c7.jpg",
			    "title": "Alan Becker 火柴人系列动画",
			    "pubdate": 1503026710,
			    "ctime": 1503026710,
			    "desc": "sample desc",
			    "desc_v2": [
			      {
			        "raw_text": "sample desc",
			        "type": 1,
			        "biz_id": 0
			      }
			    ],
			    "state": 0,
			    "duration": 14341,
			    "rights": {
			      "download": 1,
			      "no_reprint": 0,
			      "ugc_pay": 0,
			      "is_cooperation": 0,
			      "is_360": 0
			    },
			    "owner": {
			      "mid": 14598618,
			      "name": "耐久56的木镐",
			      "face": "https://i0.hdslb.com/bfs/face/2891031d672366eb4615aece749271a29eee0d74.jpg"
			    },
			    "stat": {
			      "aid": 13502509,
			      "view": 1821612,
			      "favorite": 52283,
			      "coin": 14850,
			      "now_rank": 0,
			      "his_rank": 0,
			      "like": 33821,
			      "vt": 0
			    },
			    "argue_info": {
			      "argue_msg": "",
			      "argue_type": 0,
			      "argue_link": ""
			    },
			    "cid": 66445301,
			    "dimension": {
			      "width": 1920,
			      "height": 1080,
			      "rotate": 0
			    },
			    "teenage_mode": 0,
			    "is_chargeable_season": false,
			    "is_story": false,
			    "is_upower_exclusive": false,
			    "is_upower_play": false,
			    "is_upower_preview": false,
			    "enable_vt": 0,
			    "vt_display": "",
			    "is_upower_exclusive_with_qa": false,
			    "no_cache": false,
			    "pages": [
			      {
			        "cid": 66445301,
			        "page": 1,
			        "from": "vupload",
			        "part": "00. 宣传短片",
			        "duration": 33,
			        "vid": "",
			        "weblink": "",
			        "dimension": {
			          "width": 1920,
			          "height": 1080,
			          "rotate": 0
			        },
			        "ctime": 0
			      }
			    ],
			    "subtitle": {
			      "allow_submit": false,
			      "list": []
			    },
			    "is_season_display": false,
			    "user_garb": {
			      "url_image_ani_cut": ""
			    },
			    "honor_reply": {},
			    "like_icon": "",
			    "need_jump_bv": false,
			    "disable_show_up_info": false,
			    "is_story_play": 0,
			    "is_view_self": false
			  }
			}
			""".trimIndent()
        )

        val data = assertNotNull(response.data)

        assertEquals("BV1ex411J7GE", data.bvid)
        assertEquals(2037, data.tidV2)
        assertEquals("sample desc", data.descV2?.first()?.rawText)
        assertEquals("耐久56的木镐", data.owner?.name)
        assertEquals(52283, data.stat?.favorite)
        assertEquals("00. 宣传短片", data.pages?.first()?.part)
        assertEquals(false, data.subtitle?.allowSubmit)
        assertEquals("", data.userGarb?.urlImageAniCut)
        assertTrue(data.honorReply?.honor == null)
    }

    @Test
    fun parsesBilibiliVideoViewPageWithoutDimension() {
        val response = objectMapper.readValue<BilibiliResponse<VideoViewResponse>>(
            """
			{
			  "code": 0,
			  "message": "OK",
			  "data": {
			    "bvid": "BV1xx411c7mD",
			    "aid": 170001,
			    "pages": [
			      {
			        "cid": 1,
			        "page": 1,
			        "from": "vupload",
			        "part": "old video",
			        "duration": 60
			      }
			    ]
			  }
			}
			""".trimIndent()
        )

        val data = assertNotNull(response.data)

        assertEquals("old video", data.pages?.first()?.part)
        assertEquals(null, data.pages?.first()?.dimension)
    }

    @Test
    fun formatsTranscriptAsSrtAndVtt() {
        val segments = listOf(
            TranscriptSegment(id = 0, start = 1.25, end = 3.5, text = "hello"),
            TranscriptSegment(id = 1, start = 65.0, end = 66.75, text = "world")
        )

        val srt = TranscriptFormatter.toSrt(segments)
        val vtt = TranscriptFormatter.toVtt(segments)

        assertTrue(srt.contains("00:00:01,250 --> 00:00:03,500"))
        assertTrue(srt.contains("00:01:05,000 --> 00:01:06,750"))
        assertTrue(vtt.startsWith("WEBVTT"))
        assertTrue(vtt.contains("00:00:01.250 --> 00:00:03.500"))
    }

    @Test
    fun videoResourceLookupRejectsUnsupportedAssetNames() {
        val exception = assertFailsWith<IllegalArgumentException> {
            videoCacheService.existingResourceFile("test-video", "audio.wav")
        }

        assertTrue(exception.message.orEmpty().contains("Unsupported video resource asset"))
    }

    @Test
    fun videoResourceLookupReadsTextAndBinaryClipAssets() {
        val cacheKey = uniqueCacheKey("resource-read-test")
        val directory = videoCacheService.cacheDirectory(cacheKey)
        val transcript = directory.resolve("clip-8_0-10_0-transcript.txt")
        val analysis = directory.resolve("analysis.json")
        val frame = directory.resolve("frame-9_0.jpg")

        try {
            Files.writeString(transcript, "hello clip")
            Files.writeString(analysis, """{"summary":"ok"}""")
            Files.write(frame, byteArrayOf(1, 2, 3))

            val transcriptContent =
                videoProcessingToolsResource.videoCacheAsset(cacheKey, transcript.fileName.toString())
                    .contents()
                    .single() as McpSchema.TextResourceContents
            val analysisContent = videoProcessingToolsResource.videoCacheAsset(cacheKey, analysis.fileName.toString())
                .contents()
                .single() as McpSchema.TextResourceContents
            val frameContent = videoProcessingToolsResource.videoCacheAsset(cacheKey, frame.fileName.toString())
                .contents()
                .single() as McpSchema.BlobResourceContents

            assertEquals("text/plain", transcriptContent.mimeType())
            assertEquals("hello clip", transcriptContent.text())
            assertEquals("application/json", analysisContent.mimeType())
            assertTrue(analysisContent.text().contains("summary"))
            assertEquals("image/jpeg", frameContent.mimeType())
            assertEquals(Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3)), frameContent.blob())
        } finally {
            deleteIfExists(transcript)
            deleteIfExists(analysis)
            deleteIfExists(frame)
            deleteIfExists(directory)
        }
    }

    @Test
    fun downloadedVideoLookupPrefersOriginalVideoOverGeneratedClips() {
        val cacheKey = uniqueCacheKey("downloaded-video-selection-test")
        val directory = videoCacheService.cacheDirectory(cacheKey)
        val clip = directory.resolve("clip-8_0-10_0.mp4")
        val original = directory.resolve("video.mp4")

        try {
            Files.write(clip, byteArrayOf(1))
            Files.write(original, byteArrayOf(1, 2))

            val downloaded = assertNotNull(videoCacheService.findDownloadedVideo(cacheKey))

            assertEquals("video.mp4", downloaded.fileName)
            assertEquals(original.toAbsolutePath().normalize(), downloaded.path)
        } finally {
            deleteIfExists(clip)
            deleteIfExists(original)
            deleteIfExists(directory)
        }
    }

    @Test
    fun downloadedVideoLookupIgnoresGeneratedClipWhenOriginalIsMissing() {
        val cacheKey = uniqueCacheKey("downloaded-video-selection-clip-only-test")
        val directory = videoCacheService.cacheDirectory(cacheKey)
        val clip = directory.resolve("clip-8_0-10_0.mp4")

        try {
            Files.write(clip, byteArrayOf(1))

            assertEquals(null, videoCacheService.findDownloadedVideo(cacheKey))
        } finally {
            deleteIfExists(clip)
            deleteIfExists(directory)
        }
    }

    @Test
    fun responsesJsonSchemasRequireEveryDeclaredProperty() {
        assertStrictSchemaRequiredFields(
            VideoAnalysisService::class.java,
            "videoAnalyzeJsonSchema"
        )
        assertStrictSchemaRequiredFields(
            VideoClipAnalysisService::class.java,
            "videoAnalyzeClipJsonSchema"
        )
    }

    @Test
    fun analysisResourceMergeKeepsServerGeneratedUrisAuthoritative() {
        val merged = analysisResourcesWithServerOverrides(
            modelResources = mapOf(
                "analysis" to "video://model/analysis.json",
                "keyframe" to "video://model/frame.jpg",
                "extra" to "video://model/extra.json"
            ),
            serverResources = mapOf(
                "analysis" to "video://server/analysis.json",
                "keyframe" to "video://server/frame.jpg"
            )
        )

        assertEquals("video://server/analysis.json", merged["analysis"])
        assertEquals("video://server/frame.jpg", merged["keyframe"])
        assertEquals("video://model/extra.json", merged["extra"])
    }

    @Suppress("UNCHECKED_CAST")
    private fun assertStrictSchemaRequiredFields(owner: Class<*>, methodName: String) {
        val companion = owner.declaredClasses.first { it.simpleName == "Companion" }
        val instance = owner.getDeclaredField("Companion").apply { isAccessible = true }.get(null)
        val method = companion.methods.firstOrNull { it.name == methodName && it.parameterCount == 0 }
            ?: companion.declaredMethods.first { it.name == methodName && it.parameterCount == 0 }
        method.isAccessible = true
        val schema = method.invoke(instance) as Map<String, Any?>

        assertSchemaRequiredFields(schema)
    }

    @Suppress("UNCHECKED_CAST")
    private fun assertSchemaRequiredFields(schema: Map<String, Any?>) {
        val properties = (schema["properties"] as? Map<String, Any?>) ?: return
        val required = schema["required"] as? List<String>
        assertEquals(properties.keys.toSet(), required.orEmpty().toSet())

        properties.values.forEach { value ->
            if (value is Map<*, *>) {
                assertSchemaRequiredFields(value as Map<String, Any?>)
                val items = value["items"]
                if (items is Map<*, *>) {
                    assertSchemaRequiredFields(items as Map<String, Any?>)
                }
            }
        }
    }

    private fun uniqueCacheKey(prefix: String): String {
        return "$prefix-${System.nanoTime()}"
    }

    private fun deleteIfExists(path: java.nio.file.Path) {
        runCatching { Files.deleteIfExists(path) }
    }
}
