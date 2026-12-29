package com.wanji.system.domain;


import com.baomidou.mybatisplus.annotation.*;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.wanji.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.time.Instant;

@EqualsAndHashCode(callSuper = false)
@Data
@Accessors(chain = true)
@TableName("sys_api_key")
public class SysApiKey extends BaseEntity {


    @TableId(value = "id", type = IdType.AUTO)
    private Long id;


    /**
     * 密钥
     */
    @TableField("key_hash")
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String keyHash;

    /**
     * 密钥拥有者
     */
    @TableField("owner_id")
    private Long ownerId;

    /**
     * 密钥名称
     */
    private String name;


    /**
     * 密钥是否启用
     */
    private Boolean enabled;

    /**
     * 过期时间
     */
    private Instant expiresAt;
}
