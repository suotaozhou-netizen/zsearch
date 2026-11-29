package com.zst.zsearch.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "zsearch.minio")
public class MinioProperties {

    private String endpoint = "http://localhost:9000";

    private String accessKey;

    private String secretKey;

    private String bucket = "zsearch";

    /**
     * 对象名前缀，离线导出文件默认存为 {prefix}/{taskId}.xlsx
     */
    private String objectPrefix = "export";

    /**
     * 仅用于自签证书的内网环境，生产环境请关闭并使用受信证书
     */
    private boolean insecureSkipVerify = false;
}