package com.wanji.system.domain.dto;


import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class CreateApiKeyDto {

    /**
     * 名称
     */
    @NotBlank(message = "名称不能为空")
    private String name;

    /**
     * 过期时间，单位天
     */
    private Long expireDay;

    /**
     * 备注
     */
    private String remark;
}
