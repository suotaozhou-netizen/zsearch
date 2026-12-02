package com.zst.zsearch.biz.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zst.zsearch.biz.model.entity.AIReportTask;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface AIReportTaskMapper extends BaseMapper<AIReportTask> {

    @Select("SELECT id FROM ai_report_task WHERE status = 0 ORDER BY id LIMIT #{limit}")
    List<Long> selectPendingIds(@Param("limit") int limit);

    @Select("SELECT id FROM ai_report_task WHERE status = 1 ORDER BY id LIMIT #{limit}")
    List<Long> selectRunningIds(@Param("limit") int limit);

    @Select("SELECT id FROM ai_report_task WHERE status = 1 "
            + "AND create_time <= DATE_SUB(NOW(), INTERVAL #{minutes} MINUTE)")
    List<Long> selectTimeoutIds(@Param("minutes") int minutes);
}
