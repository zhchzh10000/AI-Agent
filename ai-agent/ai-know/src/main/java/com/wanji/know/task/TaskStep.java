package com.wanji.know.task;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 任务模式单步计划。
 *
 * <p>L0 仅用 {@code retrieve_kb} / {@code web_search}；{@code flow_skill} 预留，
 * {@code answer} 表示最终汇总步（由编排器统一生成，不来自计划输出）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TaskStep {

    /** retrieve_kb / web_search / flow_skill / answer */
    private String stepType;

    /** 子任务内容 / 工具入参 */
    private String query;

    /** 面向用户的中文步骤名 */
    private String label;
}
