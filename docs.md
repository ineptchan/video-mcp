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
        "type": "array",
        "items": {
          "type": "string",
          "enum": [
            "summary",
            "ui",
            "code",
            "slides",
            "charts",
            "ocr",
            "objects",
            "actions",
            "technical_details",
            "qa_ready"
          ]
        },
        "default": ["summary", "ocr", "qa_ready"]
      },
      "frameSampling": {
        "type": "object",
        "properties": {
          "strategy": {
            "type": "string",
            "enum": ["scene_change", "fixed_interval", "hybrid"],
            "default": "hybrid"
          },
          "intervalSec": {
            "type": "number",
            "default": 5
          },
          "maxFrames": {
            "type": "integer",
            "default": 120
          }
        }
      },
      "modelProfile": {
        "type": "string",
        "description": "Server-side model profile, such as local-fast, local-vlm, cloud-premium.",
        "default": "default"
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
    "keyframes": "video://vid_abc123/frames/index.json",
    "ocr": "video://vid_abc123/ocr.json"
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
      }
    },
    "required": ["source", "startSec", "endSec"],
    "additionalProperties": false
  }
}
```

这个 tool 很重要，因为 Agent 经常会说：

> “看看 12:30 到 14:00 这段 UI 是怎么操作的。”

不要让它重新全量分析整支视频。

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

| Tool                 | 必要性 | 作用                   |
| -------------------- | --: | -------------------- |
| `video_probe`        |  必须 | 探测视频、估算成本、判断缓存       |
| `video_transcribe`   |  必须 | 快速转录                 |
| `video_analyze`      |  必须 | 全量多模态分析              |
| `video_analyze_clip` |  必须 | 分析片段                 |
| `video_ask`          |  必须 | 对已分析视频问答             |
| `video_compare`      |  推荐 | 多视频对比                |
| `video_job_status`   |  必须 | 长任务轮询                |
| `video_job_result`   |  必须 | 获取长任务结果              |
| `video_get_asset`    |  可选 | 获取某一帧、字幕、OCR 文件、音频片段 |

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
