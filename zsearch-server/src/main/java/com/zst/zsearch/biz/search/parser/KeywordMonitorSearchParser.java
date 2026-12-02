package com.zst.zsearch.biz.search.parser;

import com.zst.zsearch.biz.model.dto.ArticleQueryConditionDto;
import com.zst.zsearch.biz.model.entity.MonitorSetting;
import com.zst.zsearch.common.enums.MonitorType;
import com.zst.zsearch.es.dto.ArticleSearchCondition;
import com.zst.zsearch.es.dto.ArticleSearchRequest;
import com.zst.zsearch.es.query.EsSearchScope;
import com.zst.zsearch.es.query.FieldTermFilter;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;

@Component
public class KeywordMonitorSearchParser extends AbstractMonitorSearchParser {

    @Override
    public MonitorType type() {
        return MonitorType.KEYWORD_MONITOR;
    }

    @Override
    public ArticleSearchRequest parse(ArticleQueryConditionDto dto, MonitorSetting setting) {
        requireSetting(setting);
        ArticleSearchRequest request = buildRequest(dto);

        if (setting.isTagMode()) {
            // 打标方案：用入库时写入的 setting_tags 直接过滤，不再解析关键词
            request.setFilters(List.of(new FieldTermFilter(
                    "setting_tags", List.of(String.valueOf(setting.getId())))));
        } else {
            if (!StringUtils.hasText(setting.getKeywords())) {
                throw new IllegalStateException("关键词监测方案缺少关键词: " + setting.getId());
            }
            request.setKeywords(trimToNull(setting.getKeywords()));
            request.setExcludeKeywords(trimToNull(setting.getExcludeKeywords()));
            request.setSearchScope(EsSearchScope.FULL_TEXT.name());
        }

        ArticleSearchCondition secondary = pageCondition(dto);
        if (hasCondition(secondary)) {
            request.setSecondary(secondary);
        }
        return request;
    }
}
