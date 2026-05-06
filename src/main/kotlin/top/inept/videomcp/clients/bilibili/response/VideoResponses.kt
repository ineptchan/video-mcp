package top.inept.videomcp.clients.bilibili.response

import com.fasterxml.jackson.annotation.JsonAlias
import com.fasterxml.jackson.annotation.JsonClassDescription
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.annotation.JsonPropertyDescription
import top.inept.videomcp.common.Dimension

@JsonIgnoreProperties(ignoreUnknown = true)
data class VideoPageListResponse(
    val cid: Long,
    val page: Int,
    val from: String,
    val part: String,
    val duration: Long,
    val dimension: Dimension? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
@JsonClassDescription("Selected Bilibili video details returned by the MCP video info tool.")
data class VideoInfoResponse(
    val bvid: String? = null,
    val aid: Long? = null,
    val videos: Int? = null,
    val copyright: Int? = null,
    val pic: String? = null,
    val title: String? = null,
    val pubdate: Long? = null,
    val ctime: Long? = null,
    val desc: String? = null,
    val state: Int? = null,
    val duration: Long? = null,
    val owner: VideoOwner? = null,
    val stat: VideoStat? = null,

    @param:JsonProperty("argue_info")
    @get:JsonProperty("argue_info")
    val argueInfo: VideoArgueInfo? = null,

    val dynamic: String? = null,
    val cid: Long? = null,
    val dimension: Dimension? = null,
    val pages: List<VideoViewPage>? = null,
    val subtitle: VideoSubtitle? = null,

    @param:JsonProperty("is_cooperation")
    @get:JsonProperty("is_cooperation")
    val isCooperation: Int? = null,
) {
    companion object {
        fun from(video: VideoViewResponse): VideoInfoResponse {
            return VideoInfoResponse(
                bvid = video.bvid,
                aid = video.aid,
                videos = video.videos,
                copyright = video.copyright,
                pic = video.pic,
                title = video.title,
                pubdate = video.pubdate,
                ctime = video.ctime,
                desc = video.desc,
                state = video.state,
                duration = video.duration,
                owner = video.owner,
                stat = video.stat,
                argueInfo = video.argueInfo,
                dynamic = video.dynamic,
                cid = video.cid,
                dimension = video.dimension,
                pages = video.pages,
                subtitle = video.subtitle,
                isCooperation = video.rights?.isCooperation,
            )
        }
    }
}

@JsonIgnoreProperties(ignoreUnknown = true)
@JsonClassDescription("Detailed Bilibili video metadata returned by the web view API.")
data class VideoViewResponse(
    @field:JsonPropertyDescription("Bilibili BV id.")
    val bvid: String? = null,

    @field:JsonPropertyDescription("Bilibili AV id.")
    val aid: Long? = null,

    @field:JsonPropertyDescription("Total number of video pages.")
    val videos: Int? = null,

    @param:JsonAlias("type_id")
    @get:JsonAlias("type_id")
    val tid: Int? = null,

    @param:JsonProperty("tid_v2")
    @get:JsonProperty("tid_v2")
    val tidV2: Int? = null,

    @param:JsonAlias("type_name")
    @get:JsonAlias("type_name")
    val tname: String? = null,

    @param:JsonProperty("tname_v2")
    @get:JsonProperty("tname_v2")
    val tnameV2: String? = null,

    val copyright: Int? = null,
    val pic: String? = null,
    val title: String? = null,
    val pubdate: Long? = null,
    val ctime: Long? = null,
    val desc: String? = null,

    @param:JsonProperty("desc_v2")
    @get:JsonProperty("desc_v2")
    val descV2: List<VideoDescriptionSegment>? = null,

    val state: Int? = null,
    val attribute: Long? = null,
    val duration: Long? = null,
    val forward: Long? = null,

    @param:JsonProperty("mission_id")
    @get:JsonProperty("mission_id")
    val missionId: Long? = null,

    @param:JsonProperty("redirect_url")
    @get:JsonProperty("redirect_url")
    val redirectUrl: String? = null,

    val rights: VideoRights? = null,

    @param:JsonAlias("author")
    @get:JsonAlias("author")
    val owner: VideoOwner? = null,

    val stat: VideoStat? = null,

    @param:JsonProperty("argue_info")
    @get:JsonProperty("argue_info")
    val argueInfo: VideoArgueInfo? = null,

    val dynamic: String? = null,
    val cid: Long? = null,
    val dimension: Dimension? = null,
    val premiere: Any? = null,

    @param:JsonProperty("teenage_mode")
    @get:JsonProperty("teenage_mode")
    val teenageMode: Int? = null,

    @param:JsonProperty("is_chargeable_season")
    @get:JsonProperty("is_chargeable_season")
    val isChargeableSeason: Boolean? = null,

    @param:JsonProperty("is_story")
    @get:JsonProperty("is_story")
    val isStory: Boolean? = null,

    @param:JsonProperty("is_upower_exclusive")
    @get:JsonProperty("is_upower_exclusive")
    val isUpowerExclusive: Boolean? = null,

    @param:JsonProperty("is_upower_play")
    @get:JsonProperty("is_upower_play")
    val isUpowerPlay: Boolean? = null,

    @param:JsonProperty("is_upower_preview")
    @get:JsonProperty("is_upower_preview")
    val isUpowerPreview: Boolean? = null,

    @param:JsonProperty("is_upower_exclusive_with_qa")
    @get:JsonProperty("is_upower_exclusive_with_qa")
    val isUpowerExclusiveWithQa: Boolean? = null,

    @param:JsonProperty("no_cache")
    @get:JsonProperty("no_cache")
    val noCache: Boolean? = null,

    val pages: List<VideoViewPage>? = null,
    val subtitle: VideoSubtitle? = null,

    @param:JsonProperty("ugc_season")
    @get:JsonProperty("ugc_season")
    val ugcSeason: VideoUgcSeason? = null,

    val staff: List<VideoStaff>? = null,

    @param:JsonProperty("is_season_display")
    @get:JsonProperty("is_season_display")
    val isSeasonDisplay: Boolean? = null,

    @param:JsonProperty("user_garb")
    @get:JsonProperty("user_garb")
    val userGarb: VideoUserGarb? = null,

    @param:JsonProperty("honor_reply")
    @get:JsonProperty("honor_reply")
    val honorReply: VideoHonorReply? = null,

    @param:JsonProperty("like_icon")
    @get:JsonProperty("like_icon")
    val likeIcon: String? = null,

    @param:JsonProperty("need_jump_bv")
    @get:JsonProperty("need_jump_bv")
    val needJumpBv: Boolean? = null,

    @param:JsonProperty("disable_show_up_info")
    @get:JsonProperty("disable_show_up_info")
    val disableShowUpInfo: Boolean? = null,

    @param:JsonProperty("is_story_play")
    @get:JsonProperty("is_story_play")
    val isStoryPlay: Int? = null,

    @param:JsonProperty("is_view_self")
    @get:JsonProperty("is_view_self")
    val isViewSelf: Boolean? = null,

    @param:JsonProperty("enable_vt")
    @get:JsonProperty("enable_vt")
    val enableVt: Int? = null,

    @param:JsonProperty("vt_display")
    @get:JsonProperty("vt_display")
    val vtDisplay: String? = null,

    @param:JsonProperty("is_blooper")
    @get:JsonProperty("is_blooper")
    val isBlooper: Boolean? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class VideoDescriptionSegment(
    @param:JsonProperty("raw_text")
    @get:JsonProperty("raw_text")
    val rawText: String? = null,

    val type: Int? = null,

    @param:JsonProperty("biz_id")
    @get:JsonProperty("biz_id")
    val bizId: Long? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class VideoRights(
    val bp: Int? = null,
    val elec: Int? = null,
    val download: Int? = null,
    val movie: Int? = null,
    val pay: Int? = null,
    val hd5: Int? = null,

    @param:JsonProperty("no_reprint")
    @get:JsonProperty("no_reprint")
    val noReprint: Int? = null,

    val autoplay: Int? = null,

    @param:JsonProperty("ugc_pay")
    @get:JsonProperty("ugc_pay")
    val ugcPay: Int? = null,

    @param:JsonProperty("is_cooperation")
    @get:JsonProperty("is_cooperation")
    val isCooperation: Int? = null,

    @param:JsonProperty("ugc_pay_preview")
    @get:JsonProperty("ugc_pay_preview")
    val ugcPayPreview: Int? = null,

    @param:JsonProperty("no_background")
    @get:JsonProperty("no_background")
    val noBackground: Int? = null,

    @param:JsonProperty("clean_mode")
    @get:JsonProperty("clean_mode")
    val cleanMode: Int? = null,

    @param:JsonProperty("is_stein_gate")
    @get:JsonProperty("is_stein_gate")
    val isSteinGate: Int? = null,

    @param:JsonProperty("is_360")
    @get:JsonProperty("is_360")
    val is360: Int? = null,

    @param:JsonProperty("no_share")
    @get:JsonProperty("no_share")
    val noShare: Int? = null,

    @param:JsonProperty("arc_pay")
    @get:JsonProperty("arc_pay")
    val arcPay: Int? = null,

    @param:JsonProperty("free_watch")
    @get:JsonProperty("free_watch")
    val freeWatch: Int? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class VideoOwner(
    val mid: Long? = null,
    val name: String? = null,
    val face: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class VideoStat(
    val aid: Long? = null,
    val view: Long? = null,
    val danmaku: Long? = null,
    val reply: Long? = null,

    @param:JsonAlias("fav")
    @get:JsonAlias("fav")
    val favorite: Long? = null,

    val coin: Long? = null,
    val share: Long? = null,

    @param:JsonProperty("now_rank")
    @get:JsonProperty("now_rank")
    val nowRank: Long? = null,

    @param:JsonProperty("his_rank")
    @get:JsonProperty("his_rank")
    val hisRank: Long? = null,

    val like: Long? = null,
    val dislike: Long? = null,
    val evaluation: String? = null,
    val vt: Long? = null,
    val vv: Long? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class VideoArgueInfo(
    @param:JsonProperty("argue_link")
    @get:JsonProperty("argue_link")
    val argueLink: String? = null,

    @param:JsonProperty("argue_msg")
    @get:JsonProperty("argue_msg")
    val argueMsg: String? = null,

    @param:JsonProperty("argue_type")
    @get:JsonProperty("argue_type")
    val argueType: Int? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class VideoViewPage(
    val cid: Long? = null,
    val page: Int? = null,
    val from: String? = null,
    val part: String? = null,
    val duration: Long? = null,
    val vid: String? = null,
    val weblink: String? = null,
    val dimension: Dimension? = null,
    val ctime: Long? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class VideoSubtitle(
    @param:JsonProperty("allow_submit")
    @get:JsonProperty("allow_submit")
    val allowSubmit: Boolean? = null,

    val list: List<VideoSubtitleItem>? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class VideoSubtitleItem(
    val id: Long? = null,
    val lan: String? = null,

    @param:JsonProperty("lan_doc")
    @get:JsonProperty("lan_doc")
    val lanDoc: String? = null,

    @param:JsonProperty("is_lock")
    @get:JsonProperty("is_lock")
    val isLock: Boolean? = null,

    @param:JsonProperty("author_mid")
    @get:JsonProperty("author_mid")
    val authorMid: Long? = null,

    @param:JsonProperty("subtitle_url")
    @get:JsonProperty("subtitle_url")
    val subtitleUrl: String? = null,

    val type: Int? = null,

    @param:JsonProperty("id_str")
    @get:JsonProperty("id_str")
    val idStr: String? = null,

    @param:JsonProperty("ai_type")
    @get:JsonProperty("ai_type")
    val aiType: Int? = null,

    @param:JsonProperty("ai_status")
    @get:JsonProperty("ai_status")
    val aiStatus: Int? = null,

    val author: VideoSubtitleAuthor? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class VideoSubtitleAuthor(
    val mid: Long? = null,
    val name: String? = null,
    val sex: String? = null,
    val face: String? = null,
    val sign: String? = null,
    val rank: Long? = null,
    val birthday: Long? = null,

    @param:JsonProperty("is_fake_account")
    @get:JsonProperty("is_fake_account")
    val isFakeAccount: Int? = null,

    @param:JsonProperty("is_deleted")
    @get:JsonProperty("is_deleted")
    val isDeleted: Int? = null,

    @param:JsonProperty("in_reg_audit")
    @get:JsonProperty("in_reg_audit")
    val inRegAudit: Int? = null,

    @param:JsonProperty("is_senior_member")
    @get:JsonProperty("is_senior_member")
    val isSeniorMember: Int? = null,

    @param:JsonProperty("name_render")
    @get:JsonProperty("name_render")
    val nameRender: Any? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class VideoUgcSeason(
    val id: Long? = null,
    val title: String? = null,
    val cover: String? = null,
    val mid: Long? = null,
    val intro: String? = null,

    @param:JsonProperty("sign_state")
    @get:JsonProperty("sign_state")
    val signState: Int? = null,

    val attribute: Long? = null,
    val sections: List<VideoUgcSeasonSection>? = null,
    val stat: VideoUgcSeasonStat? = null,

    @param:JsonProperty("ep_count")
    @get:JsonProperty("ep_count")
    val epCount: Int? = null,

    @param:JsonProperty("season_type")
    @get:JsonProperty("season_type")
    val seasonType: Int? = null,

    @param:JsonProperty("is_pay_season")
    @get:JsonProperty("is_pay_season")
    val isPaySeason: Boolean? = null,

    @param:JsonProperty("enable_vt")
    @get:JsonProperty("enable_vt")
    val enableVt: Int? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class VideoUgcSeasonSection(
    @param:JsonProperty("season_id")
    @get:JsonProperty("season_id")
    val seasonId: Long? = null,

    @param:JsonProperty("section_id")
    @get:JsonProperty("section_id")
    val sectionId: Long? = null,

    val id: Long? = null,
    val title: String? = null,
    val type: Int? = null,
    val episodes: List<VideoUgcSeasonEpisode>? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class VideoUgcSeasonEpisode(
    @param:JsonProperty("season_id")
    @get:JsonProperty("season_id")
    val seasonId: Long? = null,

    @param:JsonProperty("section_id")
    @get:JsonProperty("section_id")
    val sectionId: Long? = null,

    val id: Long? = null,
    val aid: Long? = null,
    val cid: Long? = null,
    val title: String? = null,
    val attribute: Long? = null,
    val arc: VideoViewResponse? = null,
    val page: VideoViewPage? = null,
    val bvid: String? = null,
    val pages: List<VideoViewPage>? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class VideoUgcSeasonStat(
    @param:JsonProperty("season_id")
    @get:JsonProperty("season_id")
    val seasonId: Long? = null,

    val view: Long? = null,
    val danmaku: Long? = null,
    val reply: Long? = null,
    val fav: Long? = null,
    val coin: Long? = null,
    val share: Long? = null,

    @param:JsonProperty("now_rank")
    @get:JsonProperty("now_rank")
    val nowRank: Long? = null,

    @param:JsonProperty("his_rank")
    @get:JsonProperty("his_rank")
    val hisRank: Long? = null,

    val like: Long? = null,
    val vt: Long? = null,
    val vv: Long? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class VideoStaff(
    val mid: Long? = null,
    val title: String? = null,
    val name: String? = null,
    val face: String? = null,
    val vip: VideoStaffVip? = null,
    val official: VideoStaffOfficial? = null,
    val follower: Long? = null,

    @param:JsonProperty("label_style")
    @get:JsonProperty("label_style")
    val labelStyle: Int? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class VideoStaffVip(
    val type: Int? = null,
    val status: Int? = null,

    @param:JsonProperty("due_date")
    @get:JsonProperty("due_date")
    val dueDate: Long? = null,

    @param:JsonProperty("vip_pay_type")
    @get:JsonProperty("vip_pay_type")
    val vipPayType: Int? = null,

    @param:JsonProperty("theme_type")
    @get:JsonProperty("theme_type")
    val themeType: Int? = null,

    val label: VideoStaffVipLabel? = null,

    @param:JsonProperty("avatar_subscript")
    @get:JsonProperty("avatar_subscript")
    val avatarSubscript: Int? = null,

    @param:JsonProperty("nickname_color")
    @get:JsonProperty("nickname_color")
    val nicknameColor: String? = null,

    val role: Int? = null,

    @param:JsonProperty("avatar_subscript_url")
    @get:JsonProperty("avatar_subscript_url")
    val avatarSubscriptUrl: String? = null,

    @param:JsonProperty("tv_vip_status")
    @get:JsonProperty("tv_vip_status")
    val tvVipStatus: Int? = null,

    @param:JsonProperty("tv_vip_pay_type")
    @get:JsonProperty("tv_vip_pay_type")
    val tvVipPayType: Int? = null,

    @param:JsonProperty("tv_due_date")
    @get:JsonProperty("tv_due_date")
    val tvDueDate: Long? = null,

    @param:JsonProperty("avatar_icon")
    @get:JsonProperty("avatar_icon")
    val avatarIcon: VideoStaffVipAvatarIcon? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class VideoStaffVipLabel(
    val path: String? = null,
    val text: String? = null,

    @param:JsonProperty("label_theme")
    @get:JsonProperty("label_theme")
    val labelTheme: String? = null,

    @param:JsonProperty("text_color")
    @get:JsonProperty("text_color")
    val textColor: String? = null,

    @param:JsonProperty("bg_style")
    @get:JsonProperty("bg_style")
    val bgStyle: Int? = null,

    @param:JsonProperty("bg_color")
    @get:JsonProperty("bg_color")
    val bgColor: String? = null,

    @param:JsonProperty("border_color")
    @get:JsonProperty("border_color")
    val borderColor: String? = null,

    @param:JsonProperty("use_img_label")
    @get:JsonProperty("use_img_label")
    val useImgLabel: Boolean? = null,

    @param:JsonProperty("img_label_uri_hans")
    @get:JsonProperty("img_label_uri_hans")
    val imgLabelUriHans: String? = null,

    @param:JsonProperty("img_label_uri_hant")
    @get:JsonProperty("img_label_uri_hant")
    val imgLabelUriHant: String? = null,

    @param:JsonProperty("img_label_uri_hans_static")
    @get:JsonProperty("img_label_uri_hans_static")
    val imgLabelUriHansStatic: String? = null,

    @param:JsonProperty("img_label_uri_hant_static")
    @get:JsonProperty("img_label_uri_hant_static")
    val imgLabelUriHantStatic: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class VideoStaffVipAvatarIcon(
    @param:JsonProperty("icon_type")
    @get:JsonProperty("icon_type")
    val iconType: Int? = null,

    @param:JsonProperty("icon_resource")
    @get:JsonProperty("icon_resource")
    val iconResource: Map<String, Any?>? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class VideoStaffOfficial(
    val role: Int? = null,
    val title: String? = null,
    val desc: String? = null,
    val type: Int? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class VideoUserGarb(
    @param:JsonProperty("url_image_ani_cut")
    @get:JsonProperty("url_image_ani_cut")
    val urlImageAniCut: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class VideoHonorReply(
    val honor: List<VideoHonor>? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class VideoHonor(
    val aid: Long? = null,
    val type: Int? = null,
    val desc: String? = null,

    @param:JsonProperty("weekly_recommend_num")
    @get:JsonProperty("weekly_recommend_num")
    val weeklyRecommendNum: Int? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
@JsonClassDescription("Real-time online viewer information for a Bilibili video.")
data class VideoOnlineTotalResponse(
    @field:JsonPropertyDescription("Displayed total real-time online viewer count across all clients, for example: 100K+.")
    val total: String,

    @field:JsonPropertyDescription("Displayed real-time online viewer count on the web client.")
    val count: String,
)
