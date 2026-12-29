package com.wanji.know.dto.general;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 知识库访问上下文：本期只预留密级扩展点，服务端固定 disabled。
 */
public final class KnowledgeAccessContext implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 是否启用额外过滤；本期固定 false */
    private final boolean enabled;

    /** 密级列表；本期为空，不参与过滤 */
    private final List<String> securityLevels;

    private KnowledgeAccessContext(boolean enabled, List<String> securityLevels) {
        this.enabled = enabled;
        this.securityLevels = securityLevels == null ? List.of() : List.copyOf(securityLevels);
    }

    /** 本期固定使用的关闭态上下文 */
    public static KnowledgeAccessContext disabled() {
        return new KnowledgeAccessContext(false, List.of());
    }

    public boolean isEnabled() {
        return enabled;
    }

    public List<String> getSecurityLevels() {
        return securityLevels;
    }
}
