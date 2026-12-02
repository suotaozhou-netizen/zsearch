package com.zst.zsearch.biz.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("ai_report_task")
public class AIReportTask {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 1简报 2快报-通用 3快报-关键词 4快报-信源
     */
    private Integer reportType;

    private String title;

    /**
     * 快报:监测单元 id
     */
    private Long settingId;

    /**
     * 创建时全部入参 JSON（简报含 articleId），任务执行时按快照取数
     */
    private String querySnapshot;

    /**
     * 0待提交 1生成中 2成功 3失败 4已删除
     */
    private Integer status;

    private String errorMsg;

    /**
     * agent 返回的 ReportDocument JSON
     */
    private String document;

    private Integer createUserId;

    private String createUserName;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
