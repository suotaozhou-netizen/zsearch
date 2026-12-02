package com.zst.zsearch.common;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;

/**
 * 通用分页请求体：仅承载分页与关键词，具体业务筛选条件由子类扩展
 */
@Getter
@Setter
public class PageDto {

    @Min(value = 1, message = "pageNo 必须大于等于 1")
    private Integer pageNo = 1;

    @Min(value = 1, message = "pageSize 必须大于等于 1")
    @Max(value = 100, message = "pageSize 不能超过 100")
    private Integer pageSize = 10;

    /**
     * 关键词检索，子类可决定具体匹配字段
     */
    private String keywords;
}
