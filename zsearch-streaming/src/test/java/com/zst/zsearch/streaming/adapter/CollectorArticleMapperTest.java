package com.zst.zsearch.streaming.adapter;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.zst.zsearch.common.model.RawArticle;
import org.apache.flink.api.common.ExecutionConfig;
import org.apache.flink.api.common.typeutils.TypeSerializer;
import org.apache.flink.api.java.typeutils.TypeExtractor;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CollectorArticleMapperTest {

    private static final String BILI_EVENT = """
            {
              "eventId": "bili:content:117178586240848",
              "platform": "bili",
              "dataType": "content",
              "crawlerType": "search",
              "sourceKeyword": "AI",
              "crawledAt": 1795279742029,
              "payload": {
                "video_id": "117178586240848",
                "video_type": "video",
                "title": "AI workflow",
                "desc": "",
                "create_time": 1788003504,
                "creator_hash": "8d8e7a39c35f792c",
                "nickname": "tester",
                "avatar": "https://i0.hdslb.com/bfs/face.jpg",
                "liked_count": "15238",
                "video_favorite_count": "38158",
                "video_share_count": "3148",
                "video_comment": "1344",
                "last_modify_ts": 1795279742022,
                "video_url": "https://www.bilibili.com/video/av117178586240848",
                "video_cover_url": "http://i0.hdslb.com/bfs/archive/cover.jpg"
              }
            }
            """;

    @Test
    void mapsBiliContentEvent() {
        JSONObject root = JSON.parseObject(BILI_EVENT);

        CollectorArticleMapper.Mapped mapped = CollectorArticleMapper.map(
                root.getString("platform"),
                root.getJSONObject("payload"),
                root.getLong("crawledAt"),
                0L);

        RawArticle article = mapped.article();
        assertThat(article.getUrl()).isEqualTo("https://www.bilibili.com/video/av117178586240848");
        assertThat(article.getTitle()).isEqualTo("AI workflow");
        assertThat(article.getText()).isEmpty();
        assertThat(article.getName()).isEqualTo("tester");
        assertThat(article.getSource()).isEqualTo("bilibili");
        assertThat(article.getSiteId()).isEqualTo("3");
        assertThat(article.getUserId()).isEqualTo("8d8e7a39c35f792c");
        assertThat(article.getAvatar()).isEqualTo("https://i0.hdslb.com/bfs/face.jpg");
        assertThat(article.getLikeCount()).isEqualTo(15238L);
        assertThat(article.getCommentCount()).isEqualTo(1344L);
        assertThat(article.getCollectCount()).isEqualTo(38158L);
        assertThat(article.getRepostCount()).isEqualTo(3148L);
        assertThat(article.getImageList()).containsExactly("http://i0.hdslb.com/bfs/archive/cover.jpg");
        assertThat(article.getVideoList()).isNull();
        assertThat(article.getCreatedAt()).isEqualTo(OffsetDateTime.ofInstant(
                Instant.ofEpochSecond(1788003504), ZoneId.of("Asia/Shanghai")).toString());
        assertThat(article.getCrawlerTime()).isEqualTo(OffsetDateTime.ofInstant(
                Instant.ofEpochMilli(1795279742029L), ZoneId.of("Asia/Shanghai")).toString());
        assertThat(mapped.rawVersion()).isEqualTo(1795279742022L);
        assertThat(mapped.crawledAt()).isEqualTo(article.getCrawlerTime());
    }

    @Test
    void fallsBackToCrawledAtAndKafkaTimestamp() {
        JSONObject payload = JSON.parseObject("""
                {"title": "无时间字段", "video_url": "https://www.bilibili.com/video/av1"}
                """);

        CollectorArticleMapper.Mapped mapped =
                CollectorArticleMapper.map("bili", payload, null, 1710000000000L);

        assertThat(mapped.rawVersion()).isEqualTo(1710000000000L);
        assertThat(mapped.crawledAt()).isEqualTo(OffsetDateTime.ofInstant(
                Instant.ofEpochMilli(1710000000000L), ZoneId.of("Asia/Shanghai")).toString());
    }

    @Test
    void mapsDouyinContentEvent() {
        JSONObject root = JSON.parseObject("""
                {
                  "eventId": "dy:content:7710625308772158729",
                  "platform": "dy",
                  "dataType": "content",
                  "crawlerType": "search",
                  "sourceKeyword": "编程副业",
                  "crawledAt": 1795364415377,
                  "payload": {
                    "aweme_id": "7710625308772158729",
                    "aweme_type": "0",
                    "title": "0代码自建小程序赚了200块",
                    "desc": "0代码自建小程序赚了200块 #豆包",
                    "create_time": 1795320019,
                    "creator_hash": "5e1594828b4bf909",
                    "nickname": "程序员豆腐",
                    "avatar": "https://p3.douyinpic.com/face.jpg",
                    "liked_count": "564",
                    "collected_count": "96",
                    "comment_count": "7",
                    "share_count": "28",
                    "last_modify_ts": 1795364415351,
                    "aweme_url": "https://www.douyin.com/video/7710625308772158729",
                    "cover_url": "https://p9-pc-sign.douyinpic.com/obj/cover.jpg",
                    "video_download_url": "https://www.douyin.com/aweme/v1/play/?video_id=v0300",
                    "music_download_url": "https://sf11-cdn-tos.douyinstatic.com/obj/ies-music/1.mp3",
                    "note_download_url": ""
                  }
                }
                """);

        CollectorArticleMapper.Mapped mapped = CollectorArticleMapper.map(
                root.getString("platform"),
                root.getJSONObject("payload"),
                root.getLong("crawledAt"),
                0L);

        RawArticle article = mapped.article();
        assertThat(article.getUrl()).isEqualTo("https://www.douyin.com/video/7710625308772158729");
        assertThat(article.getTitle()).isEqualTo("0代码自建小程序赚了200块");
        assertThat(article.getText()).isEqualTo("0代码自建小程序赚了200块 #豆包");
        assertThat(article.getName()).isEqualTo("程序员豆腐");
        assertThat(article.getSource()).isEqualTo("douyin");
        assertThat(article.getSiteId()).isEqualTo("1");
        assertThat(article.getUserId()).isEqualTo("5e1594828b4bf909");
        assertThat(article.getAvatar()).isEqualTo("https://p3.douyinpic.com/face.jpg");
        assertThat(article.getLikeCount()).isEqualTo(564L);
        assertThat(article.getCommentCount()).isEqualTo(7L);
        assertThat(article.getCollectCount()).isEqualTo(96L);
        assertThat(article.getRepostCount()).isEqualTo(28L);
        assertThat(article.getImageList()).containsExactly("https://p9-pc-sign.douyinpic.com/obj/cover.jpg");
        assertThat(article.getVideoList()).containsExactly("https://www.douyin.com/aweme/v1/play/?video_id=v0300");
        assertThat(article.getCreatedAt()).isEqualTo(OffsetDateTime.ofInstant(
                Instant.ofEpochSecond(1795320019), ZoneId.of("Asia/Shanghai")).toString());
        assertThat(article.getCrawlerTime()).isEqualTo(OffsetDateTime.ofInstant(
                Instant.ofEpochMilli(1795364415377L), ZoneId.of("Asia/Shanghai")).toString());
        assertThat(mapped.rawVersion()).isEqualTo(1795364415351L);
    }

    @Test
    void acceptsDouyinPlatformAlias() {
        JSONObject payload = JSON.parseObject("""
                {"title": "别名平台", "aweme_url": "https://www.douyin.com/video/1"}
                """);

        CollectorArticleMapper.Mapped mapped = CollectorArticleMapper.map("DouYin", payload, 1000L, 2000L);

        assertThat(mapped.article().getSource()).isEqualTo("douyin");
        assertThat(mapped.rawVersion()).isEqualTo(1000L);
    }

    @Test
    void rejectsDouyinWithoutAwemeUrl() {
        JSONObject payload = JSON.parseObject("""
                {"title": "只有标题", "aweme_id": "123"}
                """);

        assertThatThrownBy(() -> CollectorArticleMapper.map("dy", payload, 1L, 1L))
                .isInstanceOfSatisfying(CollectorArticleMapper.MappingException.class,
                        e -> assertThat(e.type()).isEqualTo(CollectorArticleMapper.PAYLOAD_INVALID));
    }

    @Test
    void mapsXiaohongshuContentEvent() {
        JSONObject root = JSON.parseObject("""
                {
                  "eventId": "xhs:content:6512ab",
                  "platform": "xhs",
                  "dataType": "content",
                  "payload": {
                    "note_id": "6512ab",
                    "type": "normal",
                    "title": "AI 笔记",
                    "desc": "笔记正文",
                    "time": 1795279742000,
                    "creator_hash": "hash-xhs",
                    "nickname": "小红薯",
                    "avatar": "https://sns-avatar.xhscdn.com/face.jpg",
                    "liked_count": "100",
                    "collected_count": "20",
                    "comment_count": "5",
                    "share_count": "3",
                    "image_list": "https://a.jpg, https://b.jpg",
                    "video_url": "https://sns-video-bd.xhscdn.com/v1.mp4, https://sns-video-hw.xhscdn.com/v2.mp4",
                    "last_modify_ts": 1795279742123,
                    "note_url": "https://www.xiaohongshu.com/explore/6512ab?xsec_token=TOKEN&xsec_source=pc_search"
                  }
                }
                """);

        CollectorArticleMapper.Mapped mapped = CollectorArticleMapper.map(
                root.getString("platform"), root.getJSONObject("payload"), root.getLong("crawledAt"), 0L);

        RawArticle article = mapped.article();
        assertThat(article.getUrl()).isEqualTo("https://www.xiaohongshu.com/explore/6512ab");
        assertThat(article.getTitle()).isEqualTo("AI 笔记");
        assertThat(article.getText()).isEqualTo("笔记正文");
        assertThat(article.getName()).isEqualTo("小红薯");
        assertThat(article.getSource()).isEqualTo("xiaohongshu");
        assertThat(article.getSiteId()).isEqualTo("2");
        assertThat(article.getUserId()).isEqualTo("hash-xhs");
        assertThat(article.getAvatar()).isEqualTo("https://sns-avatar.xhscdn.com/face.jpg");
        assertThat(article.getLikeCount()).isEqualTo(100L);
        assertThat(article.getCollectCount()).isEqualTo(20L);
        assertThat(article.getCommentCount()).isEqualTo(5L);
        assertThat(article.getRepostCount()).isEqualTo(3L);
        assertThat(article.getImageList()).containsExactly("https://a.jpg", "https://b.jpg");
        assertThat(article.getVideoList()).containsExactly(
                "https://sns-video-bd.xhscdn.com/v1.mp4", "https://sns-video-hw.xhscdn.com/v2.mp4");
        assertThat(mapped.rawVersion()).isEqualTo(1795279742123L);
    }

    @Test
    void mapsWeiboContentEvent() {
        JSONObject root = JSON.parseObject("""
                {
                  "eventId": "wb:content:500123",
                  "platform": "wb",
                  "dataType": "content",
                  "payload": {
                    "note_id": "500123",
                    "content": "微博正文 #话题#",
                    "create_time": 1795279742,
                    "liked_count": "12",
                    "comments_count": "4",
                    "shared_count": "2",
                    "last_modify_ts": 1795279742300,
                    "note_url": "https://m.weibo.cn/detail/500123",
                    "creator_hash": "hash-wb",
                    "nickname": "微博用户",
                    "avatar": "https://tvax1.sinaimg.cn/face.jpg"
                  }
                }
                """);

        CollectorArticleMapper.Mapped mapped = CollectorArticleMapper.map(
                root.getString("platform"), root.getJSONObject("payload"), root.getLong("crawledAt"), 0L);

        RawArticle article = mapped.article();
        assertThat(article.getUrl()).isEqualTo("https://m.weibo.cn/detail/500123");
        assertThat(article.getTitle()).isNull();
        assertThat(article.getText()).isEqualTo("微博正文 #话题#");
        assertThat(article.getSource()).isEqualTo("weibo");
        assertThat(article.getSiteId()).isEqualTo("4");
        assertThat(article.getAvatar()).isEqualTo("https://tvax1.sinaimg.cn/face.jpg");
        assertThat(article.getLikeCount()).isEqualTo(12L);
        assertThat(article.getCommentCount()).isEqualTo(4L);
        assertThat(article.getRepostCount()).isEqualTo(2L);
        assertThat(article.getCreatedAt()).isEqualTo(OffsetDateTime.ofInstant(
                Instant.ofEpochSecond(1795279742), ZoneId.of("Asia/Shanghai")).toString());
    }

    @Test
    void mapsKuaishouContentEvent() {
        JSONObject root = JSON.parseObject("""
                {
                  "eventId": "ks:content:3xabc",
                  "platform": "ks",
                  "dataType": "content",
                  "payload": {
                    "video_id": "3xabc",
                    "video_type": "1",
                    "title": "快手标题",
                    "desc": "快手标题",
                    "create_time": 1795279742000,
                    "creator_hash": "hash-ks",
                    "nickname": "老铁",
                    "avatar": "https://p.kuaishou.com/avatar.jpg",
                    "liked_count": "88",
                    "last_modify_ts": 1795279742456,
                    "video_url": "https://www.kuaishou.com/short-video/3xabc",
                    "video_play_url": "https://v.kuaishou.com/play.mp4",
                    "video_cover_url": "https://p.kuaishou.com/cover.jpg"
                  }
                }
                """);

        CollectorArticleMapper.Mapped mapped = CollectorArticleMapper.map(
                root.getString("platform"), root.getJSONObject("payload"), root.getLong("crawledAt"), 0L);

        RawArticle article = mapped.article();
        assertThat(article.getUrl()).isEqualTo("https://www.kuaishou.com/short-video/3xabc");
        assertThat(article.getTitle()).isEqualTo("快手标题");
        assertThat(article.getName()).isEqualTo("老铁");
        assertThat(article.getSource()).isEqualTo("kuaishou");
        assertThat(article.getSiteId()).isEqualTo("6");
        assertThat(article.getAvatar()).isEqualTo("https://p.kuaishou.com/avatar.jpg");
        assertThat(article.getLikeCount()).isEqualTo(88L);
        assertThat(article.getImageList()).containsExactly("https://p.kuaishou.com/cover.jpg");
        assertThat(article.getVideoList()).containsExactly("https://v.kuaishou.com/play.mp4");
    }

    @Test
    void mapsTiebaContentEvent() {
        JSONObject root = JSON.parseObject("""
                {
                  "eventId": "tieba:content:912345",
                  "platform": "tieba",
                  "dataType": "content",
                  "payload": {
                    "note_id": "912345",
                    "title": "贴吧标题",
                    "desc": "帖子内容",
                    "note_url": "https://tieba.baidu.com/p/912345",
                    "publish_time": "2026-11-20 08:30",
                    "creator_hash": "hash-tb",
                    "user_nickname": "吧友",
                    "avatar": "https://himg.bdimg.com/sys/portrait/item/abc.jpg",
                    "tieba_name": "测试吧",
                    "total_replay_num": 12,
                    "last_modify_ts": 1795279742678
                  }
                }
                """);

        CollectorArticleMapper.Mapped mapped = CollectorArticleMapper.map(
                root.getString("platform"), root.getJSONObject("payload"), root.getLong("crawledAt"), 0L);

        RawArticle article = mapped.article();
        assertThat(article.getUrl()).isEqualTo("https://tieba.baidu.com/p/912345");
        assertThat(article.getTitle()).isEqualTo("贴吧标题");
        assertThat(article.getText()).isEqualTo("帖子内容");
        assertThat(article.getName()).isEqualTo("吧友");
        assertThat(article.getSource()).isEqualTo("tieba");
        assertThat(article.getSiteId()).isEqualTo("7");
        assertThat(article.getAvatar()).isEqualTo("https://himg.bdimg.com/sys/portrait/item/abc.jpg");
        assertThat(article.getCommentCount()).isEqualTo(12L);
        assertThat(article.getCreatedAt()).isEqualTo("2026-11-20T08:30+08:00");
    }

    @Test
    void mapsZhihuContentEvent() {
        JSONObject root = JSON.parseObject("""
                {
                  "eventId": "zhihu:content:123456",
                  "platform": "zhihu",
                  "dataType": "content",
                  "payload": {
                    "content_id": "123456",
                    "content_type": "answer",
                    "content_text": "回答正文",
                    "content_url": "https://www.zhihu.com/question/1/answer/123456",
                    "question_id": "1",
                    "title": "问题标题",
                    "desc": "描述",
                    "created_time": 1795279742,
                    "voteup_count": 34,
                    "comment_count": 5,
                    "creator_hash": "hash-zh",
                    "user_nickname": "知友",
                    "avatar": "https://pic1.zhimg.com/face.jpg",
                    "last_modify_ts": 1795279742890
                  }
                }
                """);

        CollectorArticleMapper.Mapped mapped = CollectorArticleMapper.map(
                root.getString("platform"), root.getJSONObject("payload"), root.getLong("crawledAt"), 0L);

        RawArticle article = mapped.article();
        assertThat(article.getUrl()).isEqualTo("https://www.zhihu.com/question/1/answer/123456");
        assertThat(article.getTitle()).isEqualTo("问题标题");
        assertThat(article.getText()).isEqualTo("回答正文");
        assertThat(article.getName()).isEqualTo("知友");
        assertThat(article.getSource()).isEqualTo("zhihu");
        assertThat(article.getSiteId()).isEqualTo("8");
        assertThat(article.getAvatar()).isEqualTo("https://pic1.zhimg.com/face.jpg");
        assertThat(article.getLikeCount()).isEqualTo(34L);
        assertThat(article.getCommentCount()).isEqualTo(5L);
    }

    @Test
    void rejectsZhihuWithoutContentUrl() {
        JSONObject payload = JSON.parseObject("""
                {"title": "只有标题", "content_text": "正文"}
                """);

        assertThatThrownBy(() -> CollectorArticleMapper.map("zhihu", payload, 1L, 1L))
                .isInstanceOfSatisfying(CollectorArticleMapper.MappingException.class,
                        e -> assertThat(e.type()).isEqualTo(CollectorArticleMapper.PAYLOAD_INVALID));
    }

    @Test
    void mappedRecordSurvivesFlinkPojoCopy() throws Exception {
        JSONObject payload = JSON.parseObject("""
                {
                  "note_id": "6512ab",
                  "title": "AI 笔记",
                  "desc": "笔记正文",
                  "time": 1795279742000,
                  "nickname": "小红薯",
                  "image_list": "https://a.jpg,https://b.jpg",
                  "video_url": "https://v.example.com/1.mp4",
                  "last_modify_ts": 1795279742123,
                  "note_url": "https://www.xiaohongshu.com/explore/6512ab"
                }
                """);

        RawArticle article = CollectorArticleMapper.map("xhs", payload, 0L, 1L).article();
        TypeSerializer<RawArticle> serializer = TypeExtractor.createTypeInfo(RawArticle.class)
                .createSerializer(new ExecutionConfig());

        RawArticle copy = serializer.copy(article);

        assertThat(copy.getImageList()).containsExactly("https://a.jpg", "https://b.jpg");
        assertThat(copy.getVideoList()).containsExactly("https://v.example.com/1.mp4");
    }

    @Test
    void rejectsUnsupportedPlatform() {
        JSONObject payload = JSON.parseObject("""
                {"title": "标题", "video_url": "https://example.com/a"}
                """);

        assertThatThrownBy(() -> CollectorArticleMapper.map("toutiao", payload, 1L, 1L))
                .isInstanceOfSatisfying(CollectorArticleMapper.MappingException.class,
                        e -> assertThat(e.type()).isEqualTo(CollectorArticleMapper.UNSUPPORTED_PLATFORM));
    }

    @Test
    void rejectsMissingUrl() {
        JSONObject payload = JSON.parseObject("""
                {"title": "只有标题"}
                """);

        assertThatThrownBy(() -> CollectorArticleMapper.map("bili", payload, 1L, 1L))
                .isInstanceOfSatisfying(CollectorArticleMapper.MappingException.class,
                        e -> assertThat(e.type()).isEqualTo(CollectorArticleMapper.PAYLOAD_INVALID));
    }
}
