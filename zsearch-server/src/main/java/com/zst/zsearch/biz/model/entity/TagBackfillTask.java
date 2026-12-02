package com.zst.zsearch.biz.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("tag_backfill_task")
public class TagBackfillTask {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long settingId;

    private String settingName;

    /**
     * 0 待执行 1 执行中 2 成功 3 失败
     */
    private Integer status;

    private Integer backfillDays;

    /**
     * 创建任务时的关键词/排除词快照，避免执行期间方案被修改
     */
    private String keywords;

    private String excludeKeywords;

    private Integer scannedCount;

    private Integer taggedCount;

    private String errorMsg;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
