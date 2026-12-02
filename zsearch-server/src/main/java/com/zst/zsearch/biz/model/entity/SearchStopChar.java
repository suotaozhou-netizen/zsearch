package com.zst.zsearch.biz.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("search_stop_char")
public class SearchStopChar {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 单个字符，NFKC+小写后存储
     */
    private String charValue;

    /**
     * 0启用 1停用
     */
    private Integer status;

    private String remark;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
