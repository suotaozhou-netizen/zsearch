package com.zst.zsearch.biz.controller;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;

/**
 * 媒体代理：视频 CDN（抖音等）校验 Referer/UA，浏览器直连会 403，这里服务端补头后流式转发。
 * 仅允许白名单平台域名，避免被当作任意代理使用。
 */
@Slf4j
@RestController
@RequestMapping("/api/media")
public class MediaProxyController {

    private static final int MAX_REDIRECTS = 6;
    private static final int MAX_URL_LENGTH = 4096;
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private static final Set<String> ALLOWED_HOST_SUFFIXES = Set.of(
            "douyin.com", "douyinstatic.com", "douyinvod.com", "amemv.com",
            "xiaohongshu.com", "xhscdn.com",
            "kuaishou.com", "kwaicdn.com", "yximgs.com",
            "bilibili.com", "bilivideo.com", "bilivideo.cn", "hdslb.com",
            "zhihu.com", "zhimg.com",
            "weibo.com", "weibo.cn", "sinaimg.cn",
            "toutiao.com", "toutiaoimg.com", "ixigua.com", "pstatp.com",
            "baidu.com", "bdstatic.com"
    );

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    @GetMapping("/video")
    public ResponseEntity<StreamingResponseBody> proxyVideo(@RequestParam("url") String url,
                                                            HttpServletRequest request) {
        URI uri = validate(url);
        HttpResponse<InputStream> upstream = open(uri, request.getHeader(HttpHeaders.RANGE));

        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.CONTENT_TYPE, headerOr(upstream, "content-type", "video/mp4"));
        headers.set(HttpHeaders.ACCEPT_RANGES, headerOr(upstream, "accept-ranges", "bytes"));
        headers.set(HttpHeaders.CACHE_CONTROL, "private, max-age=3600");
        String contentLength = upstream.headers().firstValue("content-length").orElse(null);
        if (contentLength != null) {
            headers.setContentLength(Long.parseLong(contentLength));
        }
        String contentRange = upstream.headers().firstValue("content-range").orElse(null);
        if (contentRange != null) {
            headers.set("Content-Range", contentRange);
        }

        StreamingResponseBody body = output -> {
            try (InputStream in = upstream.body()) {
                in.transferTo(output);
                output.flush();
            } catch (IOException e) {
                // 前端拖动进度条时会主动断开旧请求，属于正常现象
                log.debug("媒体流转发中断: {}", e.getMessage());
            }
        };
        return ResponseEntity.status(upstream.statusCode()).headers(headers).body(body);
    }

    private HttpResponse<InputStream> open(URI uri, String range) {
        URI current = uri;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            HttpRequest.Builder builder = HttpRequest.newBuilder(current)
                    .timeout(Duration.ofSeconds(30))
                    .header("User-Agent", USER_AGENT)
                    .header("Referer", refererFor(current))
                    .header("Accept", "*/*")
                    .GET();
            if (StringUtils.hasText(range)) {
                builder.header(HttpHeaders.RANGE, range);
            }
            HttpResponse<InputStream> response;
            try {
                response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "媒体请求被中断");
            } catch (IOException e) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "媒体请求失败: " + e.getMessage());
            }
            int status = response.statusCode();
            if (status >= 300 && status < 400) {
                String location = response.headers().firstValue("location").orElse(null);
                closeQuietly(response.body());
                if (!StringUtils.hasText(location)) {
                    throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "媒体重定向缺少地址");
                }
                current = validate(current.resolve(location).toString());
                continue;
            }
            if (status >= 400) {
                closeQuietly(response.body());
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "媒体源返回 " + status);
            }
            return response;
        }
        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "媒体重定向次数过多");
    }

    private URI validate(String raw) {
        if (!StringUtils.hasText(raw) || raw.length() > MAX_URL_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "媒体地址无效");
        }
        URI uri;
        try {
            uri = URI.create(raw.trim());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "媒体地址无效");
        }
        String scheme = uri.getScheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "媒体地址无效");
        }
        String host = uri.getHost();
        if (!StringUtils.hasText(host) || uri.getUserInfo() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "媒体地址无效");
        }
        String normalized = host.toLowerCase(Locale.ROOT);
        boolean allowed = ALLOWED_HOST_SUFFIXES.stream()
                .anyMatch(suffix -> normalized.equals(suffix) || normalized.endsWith("." + suffix));
        if (!allowed) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "不支持的媒体域名: " + host);
        }
        return uri;
    }

    private String refererFor(URI uri) {
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        if (host.contains("douyin") || host.contains("douyinvod") || host.contains("amemv")) {
            return "https://www.douyin.com/";
        }
        if (host.contains("xiaohongshu") || host.contains("xhscdn")) {
            return "https://www.xiaohongshu.com/";
        }
        if (host.contains("kuaishou") || host.contains("kwaicdn") || host.contains("yximgs")) {
            return "https://www.kuaishou.com/";
        }
        if (host.contains("bilibili") || host.contains("bilivideo") || host.contains("hdslb")) {
            return "https://www.bilibili.com/";
        }
        if (host.contains("zhihu") || host.contains("zhimg")) {
            return "https://www.zhihu.com/";
        }
        if (host.contains("weibo") || host.contains("sinaimg")) {
            return "https://weibo.com/";
        }
        if (host.contains("toutiao") || host.contains("ixigua") || host.contains("pstatp")) {
            return "https://www.toutiao.com/";
        }
        if (host.contains("baidu")) {
            return "https://tieba.baidu.com/";
        }
        return "https://www.douyin.com/";
    }

    private String headerOr(HttpResponse<?> response, String name, String fallback) {
        return response.headers().firstValue(name).orElse(fallback);
    }

    private void closeQuietly(InputStream stream) {
        try {
            stream.close();
        } catch (IOException ignored) {
            // 忽略关闭失败
        }
    }
}
