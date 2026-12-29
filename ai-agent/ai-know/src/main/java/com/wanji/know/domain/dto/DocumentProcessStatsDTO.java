package com.wanji.know.domain.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文档处理统计总结 DTO：知识库卡片页「总计入口」展示 处理成功/失败 文档数。
 * 作用域：管理员为全部部门，非管理员为本部门（含子部门）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DocumentProcessStatsDTO {
    /** 处理成功 = 可用文档数（enabled 且无待审核记录） */
    private Integer successCount;
    /** 处理失败 = failed 状态文档数 */
    private Integer failedCount;
}
