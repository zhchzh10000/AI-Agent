package com.wanji.know.dto.general;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * 通用智能体会话配置快照：创建会话时固化，已有会话沿用。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class GeneralAgentConfigSnapshot implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 默认对话模型 ai_model.id */
    private Long defaultModelId;

    /** 追加系统提示词 */
    private String systemPrompt;
}
