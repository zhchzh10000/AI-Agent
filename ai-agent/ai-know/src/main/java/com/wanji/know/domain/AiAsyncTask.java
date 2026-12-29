package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.wanji.common.core.domain.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 文档分块表
 */
@EqualsAndHashCode(callSuper = false)
@Schema(description = "AI 异步任务表")
@Data
@Builder
@Accessors(chain = true)
@AllArgsConstructor
@NoArgsConstructor
@TableName(value = "ai_async_task")
public class AiAsyncTask extends BaseEntity implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 主键ID（数据库自增ID）
     */
    @TableId(value = "id", type = IdType.AUTO)
    @Schema(description = "主键ID（数据库自增ID）")
    private Long id;

    @TableField(value = "task_id")
    @Schema(description = "任务ID")
    private String taskId;

    @TableField(value = "task_type")
    @Schema(description = "任务类型")
    private String taskType;

    @TableField(value = "status")
    @Schema(description = "任务状态：RUNNING, SUCCESS, FAILED")
    private String status;

    @TableField(value = "total_count")
    @Schema(description = "任务总数")
    private Integer totalCount;

    @TableField(value = "success_count")
    @Schema(description = "任务成功数")
    private Integer successCount;

    @TableField(value = "error_message")
    @Schema(description = "错误信息")
    private String errorMessage;
}
