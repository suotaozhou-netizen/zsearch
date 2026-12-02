package com.zst.zsearch.biz.model.dto;

import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class KeywordCheckDto {

    @Size(max = 10000, message = "关键词最长 10000 个字符")
    private String keywords;

    @Size(max = 10000, message = "排除关键词最长 10000 个字符")
    private String excludeKeywords;
}
