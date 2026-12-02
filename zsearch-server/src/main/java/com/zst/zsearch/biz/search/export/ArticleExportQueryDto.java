package com.zst.zsearch.biz.search.export;

import com.zst.zsearch.common.PageDto;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ArticleExportQueryDto extends PageDto {

    private Integer monitorType;
}
