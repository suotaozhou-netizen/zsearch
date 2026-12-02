package com.zst.zsearch.biz.model.vo;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class KeywordCheckVo {

    private boolean valid;

    /**
     * EXPRESSION 表达式错误，SINGLE_CHAR 单字错误
     */
    private String errorType;

    private String charValue;

    private String message;
}
