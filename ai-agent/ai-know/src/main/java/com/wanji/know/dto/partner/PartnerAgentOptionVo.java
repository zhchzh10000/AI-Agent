package com.wanji.know.dto.partner;

import lombok.Data;

/**
 * 伙伴首页可选知识库 Agent 摘要
 */
@Data
public class PartnerAgentOptionVo {

    private Long id;

    private String name;

    private String uniqueKey;

    private String description;
}
