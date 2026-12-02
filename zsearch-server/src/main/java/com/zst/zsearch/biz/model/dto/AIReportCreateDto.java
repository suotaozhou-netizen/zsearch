package com.zst.zsearch.biz.model.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class AIReportCreateDto {

    /**
     * 1简报 2快报-通用 3快报-关键词 4快报-信源
     */
    @NotNull(message = "报告类型不能为空")
    private Integer reportType;

    /**
     * 简报：文章 id
     */
    private String articleId;

    /**
     * 快报：监测单元 id（通用查询不需要）
     */
    private Long settingId;

    private String keywords;

    private String excludeKeywords;

    @Min(value = 0, message = "nearSlop 不能小于 0")
    @Max(value = 20, message = "nearSlop 不能超过 20")
    private Integer nearSlop;

    private String searchScope;

    private String startTime;

    private String endTime;

    private List<String> sources;

    private List<String> siteIds;

    private List<String> emotions;

    private List<Integer> contentTypes;

    private List<Integer> informationTypes;

    private List<String> addresses;

    /**
     * 快报取数条数，默认 20，上限 100
     */
    @Min(value = 1, message = "topN 必须大于等于 1")
    @Max(value = 100, message = "topN 不能超过 100")
    private Integer topN;
}
