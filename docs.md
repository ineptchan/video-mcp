可以。做类似 Contendeo 的 MCP，**最佳 tool 设计不是把每个底层步骤都暴露出来**，而是暴露“Agent 真的会用的语义动作”。MCP tool 是给模型自动发现和调用的，官方也强调 tool 由 `name / description / inputSchema / outputSchema` 描述，并且模型会基于上下文自动选择调用，所以 tool 边界要清晰、少而强。([模型上下文协议][1])

我的建议是：**核心 6 个 tool + 2 个作业辅助 tool**。

---

## 总体设计原则

你的 MCP Server 应该做这件事：

```text
视频 URL / 本地文件
  ↓
下载 / 探测 / 缓存
  ↓
抽音频、ASR、抽帧、OCR、VLM 视觉理解、场景切分
  ↓
生成统一 timeline
  ↓
返回结构化 JSON + 可引用资源 URI
```

不要让 Agent 自己决定“先 ffmpeg 抽帧，再 OCR，再 VLM”。这些应该是服务端内部 pipeline。Agent 只应该调用类似：

```text
analyze_video
transcribe_video
analyze_clip
ask_video
compare_videos
get_video_asset
```

因为 MCP tool 可以返回 `structuredContent`，也可以返回 `resource_link` 指向资源；这很适合视频场景：摘要和时间线放 JSON，帧图、音频片段、转录文件、OCR 文件放资源 URI，避免把几十 MB 内容塞进一次 tool result。([模型上下文协议][1])

---

## 推荐 tool 设计

### 1. `video_probe`

用途：先探测视频，返回时长、分辨率、音轨、字幕、估算成本、是否已缓存。

**为什么需要它**：长视频直接 deep analyze 很贵。Agent 可以先 probe，再决定是否全量分析或只分析片段。

```json
{
  "name": "video_probe",
  "description": "Inspect a video source and return metadata, availability, cache status, and estimated analysis cost.",
  "inputSchema": {
    "type": "object",
    "properties": {
      "source": {
        "type": "string",
        "description": "Video URL, local file URI, or uploaded resource URI."
      }
    },
    "required": ["source"],
    "additionalProperties": false
  }
}
```

返回建议：

```json
{
  "videoId": "vid_abc123",
  "durationSec": 1842,
  "title": "...",
  "width": 1920,
  "height": 1080,
  "hasAudio": true,
  "hasCaptions": false,
  "cacheStatus": "miss",
  "recommendedModes": ["transcript", "deep", "clip"],
  "estimatedCost": {
    "transcribe": 1,
    "deep": 8
  }
}
```

---

### 2. `video_transcribe`

用途：只做音频转录。类似 Contendeo 的 `quick_transcribe`。

```json
{
  "name": "video_transcribe",
  "description": "Transcribe video audio with timestamps and optional speaker diarization.",
  "inputSchema": {
    "type": "object",
    "properties": {
      "source": { "type": "string" },
      "language": {
        "type": "string",
        "description": "Optional language code, such as zh, en, ja. Use auto when unknown.",
        "default": "auto"
      },
      "diarization": {
        "type": "boolean",
        "default": false
      },
      "format": {
        "type": "string",
        "enum": ["segments", "srt", "vtt", "plain"],
        "default": "segments"
      }
    },
    "required": ["source"],
    "additionalProperties": false
  }
}
```

返回：

```json
{
  "videoId": "vid_abc123",
  "language": "zh",
  "segments": [
    {
      "start": 12.4,
      "end": 18.9,
      "speaker": "SPEAKER_1",
      "text": "这里我们来看一下这个功能的实现。"
    }
  ],
  "resources": {
    "srt": "video://vid_abc123/transcript.srt",
    "vtt": "video://vid_abc123/transcript.vtt"
  }
}
```

---

### 3. `video_analyze`

这是核心 tool，类似 Contendeo 的 `deep_analyze`。

用途：全量多模态分析：转录、OCR、关键帧、视觉摘要、场景切分、时间线。

```json
{
  "name": "video_analyze",
  "description": "Perform multimodal video analysis: transcript, OCR, keyframes, scene timeline, visual summaries, and notable events.",
  "inputSchema": {
    "type": "object",
    "properties": {
      "source": { "type": "string" },
      "analysisDepth": {
        "type": "string",
        "enum": ["fast", "balanced", "deep"],
        "default": "balanced"
      },
      "focus": {
        "type": "string",
        "description": "Comma-separated focus values: summary, ui, code, slides, charts, ocr, objects, actions, technical_details, qa_ready.",
        "default": "summary,ocr,qa_ready"
      },
      "frameSamplingStrategy": {
        "type": "string",
        "enum": ["scene_change", "fixed_interval", "hybrid"],
        "default": "hybrid"
      },
      "frameIntervalSec": {
        "type": "number",
        "default": 5
      },
      "maxFrames": {
        "type": "integer",
        "minimum": 1,
        "maximum": 240,
        "default": 120
      },
      "modelProfile": {
        "type": "string",
        "description": "Server-side model profile, such as local-fast, local-vlm, cloud-premium.",
        "default": "default"
      },
      "language": {
        "type": "string",
        "default": "auto"
      }
    },
    "required": ["source"],
    "additionalProperties": false
  }
}
```

返回结构建议：

```json
{
  "videoId": "vid_abc123",
  "summary": "这个视频主要演示了一个后台管理系统的权限配置流程。",
  "chapters": [
    {
      "start": 0,
      "end": 95,
      "title": "系统入口与登录",
      "summary": "展示登录页、账号输入和进入控制台。"
    }
  ],
  "timeline": [
    {
      "start": 12.4,
      "end": 20.0,
      "transcript": "我们先进入后台。",
      "ocr": ["Admin Dashboard", "User Management"],
      "visual": "画面显示后台首页，左侧有用户管理、角色管理菜单。",
      "events": ["ui_navigation"],
      "confidence": 0.91,
      "assets": {
        "keyframe": "video://vid_abc123/frames/000012.jpg"
      }
    }
  ],
  "resources": {
    "fullTranscript": "video://vid_abc123/transcript.json",
    "transcriptText": "video://vid_abc123/transcript.txt",
    "transcriptSrt": "video://vid_abc123/transcript.srt",
    "transcriptVtt": "video://vid_abc123/transcript.vtt",
    "keyframe": "video://vid_abc123/frame-0_0.jpg",
    "keyframes": "video://vid_abc123/frames/index.json",
    "analysis": "video://vid_abc123/analysis.json"
  }
}
```

这个 tool 的重点是：**返回 timeline，而不是只返回自然语言总结**。后续 `ask_video`、`analyze_clip`、`compare_videos` 都可以复用这个 timeline。

---

### 4. `video_analyze_clip`

用途：分析某个时间片段。类似 Contendeo 的 `clip_context`。

```json
{
  "name": "video_analyze_clip",
  "description": "Analyze a specific time range of a video with transcript, OCR, keyframes, and visual reasoning.",
  "inputSchema": {
    "type": "object",
    "properties": {
      "source": { "type": "string" },
      "startSec": { "type": "number" },
      "endSec": { "type": "number" },
      "question": {
        "type": "string",
        "description": "Optional focused question for this clip."
      },
      "analysisDepth": {
        "type": "string",
        "enum": ["fast", "balanced", "deep"],
        "default": "balanced"
      },
      "focus": {
        "type": "string",
        "description": "Comma-separated focus values: summary, ui, code, slides, ocr, visual_details, actions, errors.",
        "default": "summary,ocr,visual_details,actions"
      },
      "maxFrames": {
        "type": "integer",
        "minimum": 1,
        "maximum": 24,
        "default": 8,
        "description": "Maximum keyframes to send to the vision model for this clip."
      },
      "useCachedAnalysis": {
        "type": "boolean",
        "default": true,
        "description": "Reserved for future cache reuse. Current implementation still prepares clip material for each call."
      }
    },
    "required": ["source", "startSec", "endSec"],
    "additionalProperties": false
  },
  "outputSchema": {
    "type": "object",
    "properties": {
      "videoId": { "type": "string" },
      "clip": {
        "type": "object",
        "properties": {
          "startSec": { "type": "number" },
          "endSec": { "type": "number" },
          "durationSec": { "type": "number" }
        },
        "required": ["startSec", "endSec", "durationSec"],
        "additionalProperties": false
      },
      "answer": {
        "type": "string",
        "description": "Direct answer when question is provided; otherwise a concise clip-level conclusion."
      },
      "summary": { "type": "string" },
      "timeline": {
        "type": "array",
        "items": {
          "type": "object",
          "properties": {
            "start": { "type": "number" },
            "end": { "type": "number" },
            "transcript": { "type": "string" },
            "ocr": {
              "type": "array",
              "items": { "type": "string" }
            },
            "visual": { "type": "string" },
            "events": {
              "type": "array",
              "items": { "type": "string" }
            },
            "confidence": { "type": "number" },
            "assets": {
              "type": "object",
              "additionalProperties": { "type": "string" }
            }
          },
          "required": ["start", "end", "visual", "events", "confidence"],
          "additionalProperties": false
        }
      },
      "evidence": {
        "type": "array",
        "items": {
          "type": "object",
          "properties": {
            "start": { "type": "number" },
            "end": { "type": "number" },
            "kind": {
              "type": "string",
              "enum": ["transcript", "ocr", "frame", "visual_reasoning"]
            },
            "text": { "type": "string" },
            "asset": { "type": "string" }
          },
          "required": ["start", "end", "kind", "text"],
          "additionalProperties": false
        }
      },
      "resources": {
        "type": "object",
        "additionalProperties": { "type": "string" }
      },
      "warnings": {
        "type": "array",
        "items": { "type": "string" }
      },
      "modelInfo": {
        "type": "object",
        "properties": {
          "api": { "type": "string" },
          "model": { "type": "string" },
          "frameCount": { "type": "integer" }
        },
        "required": ["api", "model", "frameCount"],
        "additionalProperties": true
      }
    },
    "required": ["videoId", "clip", "summary", "timeline", "evidence", "resources", "warnings", "modelInfo"],
    "additionalProperties": false
  }
}
```

实现说明：当前 `scene_change` / `hybrid` / `fixed_interval` 都先按固定间隔抽样；`frameSamplingStrategy` 作为请求契约和后续扩展点保留。模型调用走官方 OpenAI Java SDK 的 Responses API，结果会额外写入 `video://{videoId}/analysis.json`。

这个 tool 很重要，因为 Agent 经常会说：

> “看看 12:30 到 14:00 这段 UI 是怎么操作的。”

不要让它重新全量分析整支视频。

服务端执行策略：

1. 先把 `source` 解析成 `videoId`，命中已有 `video_probe` / `video_analyze` 缓存时只截取 `[startSec, endSec]` 范围内的 transcript、OCR、keyframes 和 timeline。
2. 没有缓存时，只对这个 clip 做最小处理：`ffmpeg` 裁剪音频、抽关键帧、OCR，再把这些材料交给 VLM/LLM。不要回退成整支视频 deep analyze。
3. `fast` 最多用少量关键帧 + transcript；`balanced` 用关键帧 + OCR + transcript；`deep` 可以增加场景边界帧、相邻上下文和更严格的结构化校验。
4. 返回必须仍然是结构化 timeline/evidence，不要只返回一段 Markdown。所有 `timeline.start/end` 必须落在 clip 范围内。

OpenAI 适配建议：

OpenAI 官方 Responses API 的创建端点是 `POST /v1/responses`，可以接收 text/image 输入并产出 text/JSON 输出；这个 tool 的云端 VLM/LLM 步骤适合走 Responses API，而不是自己手写 `RestClient` 拼 HTTP 协议。([OpenAI Responses API][2])

你加的：

```kotlin
implementation("org.springframework.ai:spring-ai-starter-model-openai")
```

能用上，但边界要分清：

- 它会启用 Spring AI OpenAI ChatModel，适合普通 `ChatClient` 总结、问答、JSON schema 输出。
- Spring AI 这个 OpenAI ChatModel 的默认路径是 `/v1/chat/completions`，不是 `/v1/responses`。([Spring AI OpenAI Chat][3])
- 当前依赖树里它也传递带来了 `com.openai:openai-java`，所以你可以直接用官方 OpenAI Java SDK 的 `OpenAIClient.responses().create(...)` 来调用 Responses API。
- 如果后续代码直接 import `com.openai.*`，建议显式加 `implementation("com.openai:openai-java:<当前版本>")`，或者改用 Spring AI 的 `spring-ai-starter-model-openai-sdk` 走官方 SDK 体系；不要把它隐式绑死在 starter 的传递依赖上。Spring AI 官方 SDK starter 使用 OpenAI Java SDK，并自动识别 `OPENAI_BASE_URL` / `OPENAI_API_KEY`。([Spring AI OpenAI SDK][4])

环境变量建议：

```yaml
video:
  analysis:
    openai:
      # OpenAI Java SDK 的 baseUrl 通常应包含 /v1；如果你的网关已经映射了 /v1，按网关要求配置。
      base-url: ${OPENAI_BASE_URL:https://api.openai.com/v1}
      api-key: ${OPENAI_API_KEY}
      model: ${OPENAI_MODEL}
```

Adapter 形态建议：

```kotlin
@Bean
fun openAIClient(properties: VideoOpenAiProperties): OpenAIClient =
    OpenAIOkHttpClient.builder()
        .baseUrl(properties.baseUrl)
        .apiKey(properties.apiKey)
        .build()

fun analyzeClip(request: VideoAnalyzeClipRequest): VideoAnalyzeClipResult {
    val materials = clipMaterialService.prepare(
        source = request.source,
        startSec = request.startSec,
        endSec = request.endSec,
        maxFrames = request.maxFrames,
        useCachedAnalysis = request.useCachedAnalysis,
    )

    val params = ResponseCreateParams.builder()
        .model(properties.model)
        .instructions(videoClipSystemPrompt)
        .input(buildClipPrompt(materials, request.question, request.focus))
        .text(VideoAnalyzeClipResult::class.java, JsonSchemaLocalValidation.YES)
        .build()

    return openAIClient.responses()
        .create(params)
        .output()
        .asSequence()
        .mapNotNull { it.message().orElse(null) }
        .flatMap { it.content().asSequence() }
        .mapNotNull { it.outputText().orElse(null) }
        .first()
}
```

这里 `buildClipPrompt(...)` 应只放 clip 内材料：

```json
{
  "clip": { "startSec": 750.0, "endSec": 840.0 },
  "question": "这段 UI 是怎么操作的？",
  "transcript": [{ "start": 752.1, "end": 760.8, "text": "..." }],
  "ocr": [{ "time": 756.0, "text": ["Create Role", "Permission"] }],
  "frames": [
    { "time": 756.0, "asset": "video://vid_abc123/frames/000756.jpg", "description": "..." }
  ],
  "previousTimelineContext": [
    { "start": 720.0, "end": 750.0, "summary": "..." }
  ]
}
```

注意：图片输入可以直接交给 Responses API，但 MCP tool 输出里仍建议只返回 `video://...` resource URI，不要把 base64 图片塞回 tool result。

#### Bilibili 便捷接口：`bilibili_video_analyze`

用途：分析完整 Bilibili 视频。它不是另一套分析管线，而是 Bilibili 专用的 source adapter：先把 `url` / `aid` / `bvid` 规范化成 Bilibili 视频 URL，再复用 `video_analyze` 的转录、抽帧和 Responses API 分析实现。

```json
{
  "name": "bilibili_video_analyze",
  "description": "Analyze a whole Bilibili video with transcript, sampled keyframes, chapters, timeline, evidence, and the OpenAI Responses API.",
  "inputSchema": {
    "type": "object",
    "properties": {
      "url": {
        "type": "string",
        "description": "Optional Bilibili video page URL, for example https://www.bilibili.com/video/BV1Sx421S7TV/."
      },
      "aid": {
        "type": "string",
        "description": "Optional Bilibili AV id. Used when url is not provided."
      },
      "bvid": {
        "type": "string",
        "description": "Optional Bilibili BV id. Used when url is not provided."
      },
      "analysisDepth": {
        "type": "string",
        "enum": ["fast", "balanced", "deep"],
        "default": "balanced"
      },
      "focus": {
        "type": "string",
        "description": "Comma-separated focus values: summary, ui, code, slides, charts, ocr, objects, actions, technical_details, qa_ready."
      },
      "frameSamplingStrategy": {
        "type": "string",
        "enum": ["scene_change", "fixed_interval", "hybrid"],
        "default": "hybrid"
      },
      "frameIntervalSec": {
        "type": "number",
        "default": 5
      },
      "maxFrames": {
        "type": "integer",
        "minimum": 1,
        "maximum": 240,
        "default": 120
      },
      "modelProfile": {
        "type": "string",
        "default": "default"
      },
      "language": {
        "type": "string",
        "default": "auto"
      }
    },
    "required": [],
    "additionalProperties": false
  },
  "outputSchema": "Same as video_analyze"
}
```

校验策略：

1. `url` / `aid` / `bvid` 至少提供一个；优先使用 `url`，其次 `bvid`，最后 `aid`。
2. `url` 必须是 Bilibili `/video/` 页面；`bvid` 必须形如 `BV1Sx421S7TV`；`aid` 只允许数字。
3. 模型调用仍然必须走 `POST /v1/responses`，不走 chat/completions。

#### Bilibili 便捷接口：`bilibili_video_analyze_clip`

用途：分析 Bilibili 视频的某个时间片段。它不是另一套分析管线，而是 Bilibili 专用的 source adapter：先把 `url` / `aid` / `bvid` 规范化成 Bilibili 视频 URL，再复用 `video_analyze_clip` 的裁剪、转录、抽帧和 Responses API 分析实现。

```json
{
  "name": "bilibili_video_analyze_clip",
  "description": "Analyze a specific time range of a Bilibili video with transcript, keyframes, OCR-oriented visual reasoning, and the OpenAI Responses API.",
  "inputSchema": {
    "type": "object",
    "properties": {
      "url": {
        "type": "string",
        "description": "Optional Bilibili video page URL, for example https://www.bilibili.com/video/BV1Sx421S7TV/."
      },
      "aid": {
        "type": "string",
        "description": "Optional Bilibili AV id. Used when url is not provided."
      },
      "bvid": {
        "type": "string",
        "description": "Optional Bilibili BV id. Used when url is not provided."
      },
      "startSec": { "type": "number" },
      "endSec": { "type": "number" },
      "question": {
        "type": "string",
        "description": "Optional focused question for this clip."
      },
      "analysisDepth": {
        "type": "string",
        "enum": ["fast", "balanced", "deep"],
        "default": "balanced"
      },
      "focus": {
        "type": "string",
        "description": "Comma-separated focus values: summary, ui, code, slides, ocr, visual_details, actions, errors."
      },
      "maxFrames": {
        "type": "integer",
        "minimum": 1,
        "maximum": 24,
        "default": 8
      },
      "useCachedAnalysis": {
        "type": "boolean",
        "default": true,
        "description": "Reserved for future cache reuse. Current implementation still prepares clip material for each call."
      },
      "language": {
        "type": "string",
        "default": "auto"
      }
    },
    "required": ["startSec", "endSec"],
    "additionalProperties": false
  },
  "outputSchema": "Same as video_analyze_clip"
}
```

校验策略：

1. `url` / `aid` / `bvid` 至少提供一个；优先使用 `url`，其次 `bvid`，最后 `aid`。
2. `url` 必须是 Bilibili `/video/` 页面；`bvid` 必须形如 `BV1Sx421S7TV`；`aid` 只允许数字。
3. `endSec` 必须大于 `startSec`；服务端只处理这个片段，不回退成整支视频分析。
4. 模型调用仍然必须走 `POST /v1/responses`，不走 chat/completions。

---

### 5. `video_ask`

用途：基于已经分析过的视频问答。

这是我认为最容易被低估的 tool。用户不会每次都说“请重新分析视频”，更多时候会问：

> “这个视频里提到的配置步骤是什么？”
> “有没有出现 API key？”
> “第 3 分钟的报错是什么？”
> “讲者对方案 A 和方案 B 的比较是什么？”

```json
{
  "name": "video_ask",
  "description": "Answer a question using cached video analysis, transcript, OCR, keyframes, and timeline evidence.",
  "inputSchema": {
    "type": "object",
    "properties": {
      "videoId": {
        "type": "string",
        "description": "Video ID returned by video_probe or video_analyze."
      },
      "question": { "type": "string" },
      "evidenceMode": {
        "type": "string",
        "enum": ["concise", "with_timestamps", "with_assets"],
        "default": "with_timestamps"
      }
    },
    "required": ["videoId", "question"],
    "additionalProperties": false
  }
}
```

返回：

```json
{
  "answer": "视频中展示的配置步骤是：先进入 User Management，再创建 Role，然后绑定 Permission。",
  "evidence": [
    {
      "start": 85.2,
      "end": 124.8,
      "quote": "我们先新建一个角色。",
      "ocr": ["Create Role", "Permission"],
      "asset": "video://vid_abc123/frames/000085.jpg"
    }
  ]
}
```

这个 tool 要求服务端内部有检索能力：
可以用 transcript + OCR + frame summary 建一个向量索引，`video_ask` 实际上是 RAG over video timeline。

---

### 6. `video_compare`

用途：批量视频对比。类似 Contendeo 的 `batch_analyze`，但更结构化。

```json
{
  "name": "video_compare",
  "description": "Compare multiple videos and extract common points, differences, contradictions, and per-video evidence.",
  "inputSchema": {
    "type": "object",
    "properties": {
      "sources": {
        "type": "array",
        "items": { "type": "string" },
        "minItems": 2,
        "maxItems": 10
      },
      "comparisonGoal": {
        "type": "string",
        "description": "What to compare, such as product features, claims, UI flows, code approaches, pricing, or architecture."
      },
      "analysisDepth": {
        "type": "string",
        "enum": ["fast", "balanced", "deep"],
        "default": "balanced"
      }
    },
    "required": ["sources", "comparisonGoal"],
    "additionalProperties": false
  }
}
```

返回：

```json
{
  "summary": "三个视频都展示了角色权限管理，但第二个视频多了审批流。",
  "commonPoints": [],
  "differences": [],
  "contradictions": [],
  "perVideoEvidence": []
}
```

---

## 长任务设计：一定要支持 job

视频分析很容易超时，所以不要只做同步 tool。最新 MCP tool 定义里已经有 `execution.taskSupport` 字段，可声明某个 tool 是否支持 task-augmented execution；但不同客户端支持情况不一致，所以建议你同时提供兼容性的 job fallback。([模型上下文协议][1])

### 7. `video_job_status`

```json
{
  "name": "video_job_status",
  "description": "Check the status of a long-running video analysis job.",
  "inputSchema": {
    "type": "object",
    "properties": {
      "jobId": { "type": "string" }
    },
    "required": ["jobId"],
    "additionalProperties": false
  }
}
```

返回：

```json
{
  "jobId": "job_123",
  "status": "running",
  "progress": 0.65,
  "stage": "analyzing_keyframes",
  "partialVideoId": "vid_abc123"
}
```

### 8. `video_job_result`

```json
{
  "name": "video_job_result",
  "description": "Fetch the final result of a completed video analysis job.",
  "inputSchema": {
    "type": "object",
    "properties": {
      "jobId": { "type": "string" }
    },
    "required": ["jobId"],
    "additionalProperties": false
  }
}
```

---

## 我推荐的最终 tool 清单

| Tool                           | 必要性 | 作用                         |
| ------------------------------ | --: | -------------------------- |
| `video_probe`                  |  必须 | 探测视频、估算成本、判断缓存             |
| `video_transcribe`             |  必须 | 快速转录                       |
| `video_analyze`                |  必须 | 全量多模态分析                    |
| `video_analyze_clip`           |  必须 | 分析片段                       |
| `bilibili_video_analyze`       |  推荐 | Bilibili URL/BV/AV 全量分析便捷入口 |
| `bilibili_video_analyze_clip`  |  推荐 | Bilibili URL/BV/AV 片段分析便捷入口 |
| `video_ask`                    |  必须 | 对已分析视频问答                   |
| `video_compare`                |  推荐 | 多视频对比                      |
| `video_job_status`             |  必须 | 长任务轮询                      |
| `video_job_result`             |  必须 | 获取长任务结果                    |
| `video_get_asset`              |  可选 | 获取某一帧、字幕、OCR 文件、音频片段       |

如果只能做 MVP，我会先做这 4 个：

```text
video_probe
video_transcribe
video_analyze
video_ask
```

第二阶段再加：

```text
video_analyze_clip
video_compare
video_job_status
video_job_result
```

---

## 最关键的 output schema 思路

不要返回一大坨 Markdown。建议所有核心 tool 都返回这种统一结构：

```json
{
  "videoId": "string",
  "summary": "string",
  "chapters": [],
  "timeline": [],
  "evidence": [],
  "resources": {},
  "warnings": [],
  "modelInfo": {
    "asr": "faster-whisper-large-v3",
    "vlm": "qwen2.5-vl-72b",
    "ocr": "paddleocr"
  }
}
```

官方 MCP 支持 `outputSchema`，客户端可以据此验证结构化结果；这对你这种视频 timeline 特别重要，因为后续 Agent 要能稳定解析 timestamps、OCR、assets、evidence。([模型上下文协议][1])

---

## 服务端内部模块划分

你可以按这个架构实现：

```text
MCP Layer
  - tool definitions
  - schema validation
  - auth / rate limit

Video Ingestion
  - yt-dlp
  - direct file
  - upload resource
  - metadata probe

Processing Pipeline
  - ffmpeg extract audio
  - ffmpeg extract frames
  - scene detection
  - OCR
  - ASR
  - VLM frame analysis

Index Layer
  - transcript segments
  - OCR blocks
  - visual summaries
  - embedding index

Storage
  - video cache
  - frame assets
  - transcript JSON/SRT/VTT
  - timeline JSON

Model Adapter
  - ASR adapter
  - OCR adapter
  - VLM adapter
  - LLM summarizer adapter
```

模型适配器建议统一成 OpenAI-compatible 风格，这样可以接：

```text
Ollama
vLLM
LM Studio
Qwen-VL
InternVL
LLaVA
自建 FastAPI 模型服务
```

---

## 安全和可靠性必须提前设计

视频 URL 是高风险输入。你至少要做：

1. URL allowlist / denylist，防 SSRF。
2. 禁止访问内网 IP、metadata endpoint、localhost。
3. 限制文件大小、视频时长、下载超时。
4. 限制最大抽帧数。
5. 所有外部命令参数不要字符串拼接。
6. 输出清洗，避免 OCR / 字幕里的 prompt injection 直接污染系统提示。
7. 每次分析记录 job、用户、source、模型、token、耗时。

MCP 官方也明确要求 server 侧验证输入、做访问控制、限流和清理输出；client 侧则应做确认、结果验证、超时和审计日志。([模型上下文协议][1])

---

## 我的最终建议

做 Contendeo-like MCP 时，tool 设计应该走这个方向：

```text
少量高语义 tool
+
统一 timeline 输出
+
resource URI 存大文件
+
job 模式处理长视频
+
video_ask 做二次问答
+
模型完全通过 adapter 可替换
```

不要暴露这些底层 tool 给 Agent：

```text
extract_frames
run_ocr
run_whisper
run_vlm
merge_segments
detect_scenes
```

这些可以作为内部 service，但不应该成为 MCP tool。否则 Agent 会频繁选错顺序、浪费 token、重复处理视频。

最理想的产品形态是：**`video_analyze` 生成结构化视频知识库，`video_ask` 负责后续所有交互**。这样既像 Contendeo，又比 Contendeo 更适合接你自己的模型和私有部署。

[1]: https://modelcontextprotocol.io/specification/2025-11-25/server/tools "Tools - Model Context Protocol"
[2]: https://platform.openai.com/docs/api-reference/responses "Responses - OpenAI API Reference"
[3]: https://docs.spring.io/spring-ai/reference/api/chat/openai-chat.html "OpenAI Chat - Spring AI Reference"
[4]: https://docs.spring.io/spring-ai/reference/api/chat/openai-sdk-chat.html "OpenAI SDK Chat (Official) - Spring AI Reference"
