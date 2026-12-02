package com.zst.zsearch.biz.model.dto;

import com.zst.zsearch.common.PageDto;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AIReportQueryDto extends PageDto {

    private Integer reportType;
}
