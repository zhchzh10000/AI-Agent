package com.wanji.know.dto.general;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * 通用智能体请求上下文：身份只取 Token，不信任请求体。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class GeneralChatPrincipal implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 用户 ID */
    private Long userId;

    /** 登录用户名，用于会话 userKey 与归属校验 */
    private String username;

    /** 部门 ID */
    private Long deptId;

    /** 是否管理员 */
    private boolean admin;
}
