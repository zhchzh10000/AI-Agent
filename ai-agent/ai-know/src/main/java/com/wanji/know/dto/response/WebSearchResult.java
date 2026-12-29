package com.wanji.know.dto.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * 联网检索结果
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class WebSearchResult implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 网页标题 */
    private String title;
    /** 网页链接 */
    private String url;
    /** 摘要/片段 */
    private String snippet;
    /** 来源类型，固定为 web */
    private String sourceType = "web";
}
