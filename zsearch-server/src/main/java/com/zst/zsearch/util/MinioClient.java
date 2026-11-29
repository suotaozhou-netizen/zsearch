package com.zst.zsearch.util;

import com.zst.zsearch.config.MinioProperties;
import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.MakeBucketArgs;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.errors.ErrorResponseException;
import lombok.extern.slf4j.Slf4j;
import okhttp3.OkHttpClient;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * MinIO 对象存储工具类：负责桶初始化、上传、读取、删除等基础能力。
 * 业务侧只需传入对象名，不直接依赖 SDK。
 */
@Slf4j
@Component
public class MinioClient {

    private static final String NO_SUCH_KEY = "NoSuchKey";
    private static final String NO_SUCH_BUCKET = "NoSuchBucket";
    private static final long PART_SIZE_AUTO = -1L;

    private final MinioProperties properties;
    private final io.minio.MinioClient delegate;
    private final AtomicBoolean bucketReady = new AtomicBoolean(false);

    public MinioClient(MinioProperties properties) {
        if (!StringUtils.hasText(properties.getAccessKey())
                || !StringUtils.hasText(properties.getSecretKey())) {
            log.warn("MinIO 未配置 access-key/secret-key，离线导出上传与下载将不可用");
        }
        this.properties = properties;
        this.delegate = buildClient(properties);
    }

    /**
     * 离线导出对象名：{prefix}/{taskId}.xlsx
     */
    public String exportObjectName(long taskId) {
        return normalizePrefix(properties.getObjectPrefix()) + taskId + ".xlsx";
    }

    public void upload(String objectName, Path file, String contentType) {
        requireConfigured();
        ensureBucket();
        try (InputStream inputStream = Files.newInputStream(file)) {
            long size = Files.size(file);
            delegate.putObject(PutObjectArgs.builder()
                    .bucket(properties.getBucket())
                    .object(objectName)
                    .stream(inputStream, size, PART_SIZE_AUTO)
                    .contentType(contentType)
                    .build());
            log.info("MinIO 上传完成: bucket={}, object={}, size={}",
                    properties.getBucket(), objectName, size);
        } catch (Exception e) {
            throw new IllegalStateException("MinIO 上传失败: " + objectName + ", " + e.getMessage(), e);
        }
    }

    /**
     * 返回对象大小；对象或桶不存在时返回 null
     */
    public Long statSize(String objectName) {
        requireConfigured();
        try {
            return delegate.statObject(StatObjectArgs.builder()
                    .bucket(properties.getBucket())
                    .object(objectName)
                    .build()).size();
        } catch (ErrorResponseException e) {
            String code = e.errorResponse() == null ? null : e.errorResponse().code();
            if (NO_SUCH_KEY.equals(code) || NO_SUCH_BUCKET.equals(code)) {
                return null;
            }
            throw new IllegalStateException("MinIO 获取对象信息失败: " + objectName, e);
        } catch (Exception e) {
            throw new IllegalStateException("MinIO 获取对象信息失败: " + objectName + ", "
                    + e.getMessage(), e);
        }
    }

    /**
     * 打开对象下载流，调用方负责关闭
     */
    public InputStream openStream(String objectName) {
        requireConfigured();
        try {
            return delegate.getObject(GetObjectArgs.builder()
                    .bucket(properties.getBucket())
                    .object(objectName)
                    .build());
        } catch (Exception e) {
            throw new IllegalStateException("MinIO 读取对象失败: " + objectName + ", "
                    + e.getMessage(), e);
        }
    }

    /**
     * 删除对象，失败仅记录日志，用于任务异常后的尽力清理
     */
    public void removeQuietly(String objectName) {
        if (!isConfigured()) {
            return;
        }
        try {
            delegate.removeObject(RemoveObjectArgs.builder()
                    .bucket(properties.getBucket())
                    .object(objectName)
                    .build());
            log.info("MinIO 对象已删除: bucket={}, object={}", properties.getBucket(), objectName);
        } catch (Exception e) {
            log.warn("MinIO 删除对象失败: bucket={}, object={}, message={}",
                    properties.getBucket(), objectName, e.getMessage());
        }
    }

    public String bucket() {
        return properties.getBucket();
    }

    private boolean isConfigured() {
        return StringUtils.hasText(properties.getAccessKey())
                && StringUtils.hasText(properties.getSecretKey());
    }

    private void requireConfigured() {
        if (!isConfigured()) {
            throw new IllegalStateException(
                    "MinIO 未配置访问密钥，请设置 zsearch.minio.access-key/secret-key");
        }
    }

    private void ensureBucket() {
        if (bucketReady.get()) {
            return;
        }
        synchronized (this) {
            if (bucketReady.get()) {
                return;
            }
            String bucket = properties.getBucket();
            try {
                boolean exists = delegate.bucketExists(BucketExistsArgs.builder().bucket(bucket).build());
                if (!exists) {
                    delegate.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
                    log.info("MinIO 桶已创建: bucket={}", bucket);
                }
                bucketReady.set(true);
            } catch (Exception e) {
                throw new IllegalStateException("MinIO 桶初始化失败: bucket=" + bucket + ", "
                        + e.getMessage(), e);
            }
        }
    }

    private static io.minio.MinioClient buildClient(MinioProperties properties) {
        io.minio.MinioClient.Builder builder = io.minio.MinioClient.builder()
                .endpoint(properties.getEndpoint());
        if (StringUtils.hasText(properties.getAccessKey())
                && StringUtils.hasText(properties.getSecretKey())) {
            builder.credentials(properties.getAccessKey(), properties.getSecretKey());
        }
        if (properties.isInsecureSkipVerify()) {
            log.warn("MinIO 已开启自签证书跳过校验，请仅在内网环境使用: endpoint={}",
                    properties.getEndpoint());
            builder.httpClient(buildTrustAllHttpClient());
        }
        return builder.build();
    }

    private static String normalizePrefix(String prefix) {
        if (!StringUtils.hasText(prefix)) {
            return "";
        }
        String trimmed = prefix.trim().replaceAll("^/+|/+$", "");
        return trimmed.isEmpty() ? "" : trimmed + "/";
    }

    private static OkHttpClient buildTrustAllHttpClient() {
        try {
            TrustManager[] trustManagers = new TrustManager[]{new X509TrustManager() {
                @Override
                public void checkClientTrusted(X509Certificate[] chain, String authType) {
                }

                @Override
                public void checkServerTrusted(X509Certificate[] chain, String authType) {
                }

                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            }};
            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(null, trustManagers, new SecureRandom());
            return new OkHttpClient.Builder()
                    .sslSocketFactory(sslContext.getSocketFactory(), (X509TrustManager) trustManagers[0])
                    .hostnameVerifier((hostname, session) -> true)
                    .build();
        } catch (Exception e) {
            throw new IllegalStateException("MinIO 自签证书客户端初始化失败", e);
        }
    }
}