package com.zst.zsearch.biz.service;

import com.zst.zsearch.biz.model.dto.KeywordCheckDto;
import com.zst.zsearch.biz.model.vo.KeywordCheckVo;
import com.zst.zsearch.common.search.KeywordSingleCharPolicy;
import com.zst.zsearch.common.search.SearchExpressionParser;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class KeywordCheckService {

    private static final String ERROR_EXPRESSION = "EXPRESSION";
    private static final String ERROR_SINGLE_CHAR = "SINGLE_CHAR";

    public KeywordCheckVo check(KeywordCheckDto request) {
        String keywords = request.getKeywords();
        String excludeKeywords = request.getExcludeKeywords();
        if (!StringUtils.hasText(keywords)) {
            if (StringUtils.hasText(excludeKeywords)) {
                return invalid(ERROR_EXPRESSION, null, "排除关键词必须与关键词一起使用");
            }
            return invalid(ERROR_EXPRESSION, null, "关键词不能为空");
        }

        KeywordCheckVo result = checkExpression(keywords, "关键词");
        if (result != null) {
            return result;
        }
        if (StringUtils.hasText(excludeKeywords)) {
            result = checkExpression(excludeKeywords, "排除关键词");
            if (result != null) {
                return result;
            }
        }
        return valid();
    }

    private KeywordCheckVo checkExpression(String expression, String label) {
        SearchExpressionParser.Node node;
        try {
            node = SearchExpressionParser.parse(expression);
        } catch (SearchExpressionParser.ParseException e) {
            return invalid(ERROR_EXPRESSION, null, label + e.getMessage());
        }

        KeywordSingleCharPolicy.Violation violation = KeywordSingleCharPolicy.findViolation(node);
        if (violation != null) {
            return invalid(ERROR_SINGLE_CHAR, violation.charValue(),
                    label + "：" + violation.message());
        }
        return null;
    }

    private KeywordCheckVo valid() {
        KeywordCheckVo result = new KeywordCheckVo();
        result.setValid(true);
        result.setMessage("关键词校验通过");
        return result;
    }

    private KeywordCheckVo invalid(String errorType, String charValue, String message) {
        KeywordCheckVo result = new KeywordCheckVo();
        result.setValid(false);
        result.setErrorType(errorType);
        result.setCharValue(charValue);
        result.setMessage(message);
        return result;
    }
}
