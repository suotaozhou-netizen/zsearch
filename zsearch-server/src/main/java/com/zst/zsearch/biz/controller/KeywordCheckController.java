package com.zst.zsearch.biz.controller;

import com.zst.zsearch.biz.model.dto.KeywordCheckDto;
import com.zst.zsearch.biz.model.vo.KeywordCheckVo;
import com.zst.zsearch.biz.service.KeywordCheckService;
import com.zst.zsearch.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/search")
public class KeywordCheckController {

    private final KeywordCheckService keywordCheckService;

    public KeywordCheckController(KeywordCheckService keywordCheckService) {
        this.keywordCheckService = keywordCheckService;
    }

    @PostMapping("/keywordCheck")
    public ApiResponse<KeywordCheckVo> checkKeyword(@Valid @RequestBody KeywordCheckDto request) {
        return ApiResponse.success(keywordCheckService.check(request));
    }
}
