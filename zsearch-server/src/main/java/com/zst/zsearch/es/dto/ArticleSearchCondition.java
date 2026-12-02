package com.zst.zsearch.es.dto;

import com.zst.zsearch.es.query.FieldTermFilter;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class ArticleSearchCondition implements ArticleFilterCondition {

    private String keywords;

    private String excludeKeywords;

    private Integer nearSlop;

    private String searchScope;

    private String matchMode;

    private String startTime;

    private String endTime;

    private List<String> sources;

    private List<String> siteIds;

    private List<String> emotions;

    private List<Integer> contentTypes;

    private List<Integer> informationTypes;

    private List<String> addresses;

    private List<FieldTermFilter> filters;
}
