package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.wanji.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.Date;

/**
 * 批量评测执行记录 batch_qa_run
 */
@EqualsAndHashCode(callSuper = false)
@Data
@TableName("batch_qa_run")
public class BatchQaRun extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("task_id")
    private Long taskId;

    @TableField("snapshot_json")
    private String snapshotJson;

    private String status;

    @TableField("total_items")
    private Integer totalItems;

    @TableField("done_count")
    private Integer doneCount;

    @TableField("success_count")
    private Integer successCount;

    @TableField("fail_count")
    private Integer failCount;

    @TableField("cancel_requested")
    private Integer cancelRequested;

    @TableField("started_at")
    private Date startedAt;

    @TableField("finished_at")
    private Date finishedAt;

    @TableField("error_summary")
    private String errorSummary;

    /** 本执行记录下已有评分的明细条数（rating_score 非空，与任务统计口径一致；非表字段） */
    @TableField(exist = false)
    private Integer completedRatingCount;

    /** 执行时冻结的对话模型名称（来自快照 modelIds，非表字段） */
    @TableField(exist = false)
    private String chatModelNames;
}
