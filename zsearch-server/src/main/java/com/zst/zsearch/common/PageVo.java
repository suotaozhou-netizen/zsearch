package com.zst.zsearch.common;

import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * 通用分页响应体
 */
@Getter
@Setter
public class PageVo<T> {

    private Integer pageNo;

    private Integer pageSize;

    private Long total;

    private List<T> records;

    public static <T> PageVo<T> of(Integer pageNo, Integer pageSize, Long total, List<T> records) {
        PageVo<T> vo = new PageVo<>();
        vo.setPageNo(pageNo);
        vo.setPageSize(pageSize);
        vo.setTotal(total);
        vo.setRecords(records);
        return vo;
    }
}
