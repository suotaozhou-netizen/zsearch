package com.zst.zsearch.biz.model.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MonitorSettingSaveDto {

    private Long id;

    @NotNull(message = "所属分组不能为空")
    private Long groupId;

    @NotBlank(message = "监测设置名称不能为空")
    @Size(max = 30, message = "监测设置名称最长 30 个字符")
    private String name;

    @NotBlank(message = "关键词不能为空")
    @Size(max = 10000, message = "关键词最长 10000 个字符")
    private String keywords;

    @Size(max = 10000, message = "排除关键词最长 10000 个字符")
    private String excludeKeywords;

    /**
     * 0 查询时关键词匹配（默认），1 入库打标
     */
    @Min(value = 0, message = "查询模式只能为 0 或 1")
    @Max(value = 1, message = "查询模式只能为 0 或 1")
    private Integer queryMode;

    /**
     * 最大回溯天数，仅打标签方案生效，默认 7
     */
    @Min(value = 1, message = "最大回溯天数不能小于 1")
    @Max(value = 7, message = "最大回溯天数不能超过 7")
    private Integer maxBackfillDays;
}