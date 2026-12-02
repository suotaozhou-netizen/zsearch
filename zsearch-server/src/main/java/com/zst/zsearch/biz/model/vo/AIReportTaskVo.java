package com.zst.zsearch.biz.model.vo;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
public class AIReportTaskVo {

    private Long id;

    private Integer reportType;

    private String reportTypeName;

    private String title;

    private Integer status;

    private String statusName;

    private String errorMsg;

    private String document;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
