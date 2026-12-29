package com.wanji.know.exception;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 嵌入式模型异常
 *
 * @author wanji
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class EmbedException extends RuntimeException {


    @Serial
    private static final long serialVersionUID = 1L;


    /**
     * 文本内容
     */
    private String content;


    public EmbedException(String message, String content, Throwable cause) {
        super(message, cause);
        this.content = content;
    }


    public EmbedException(EmbedException embedException) {
        super(embedException.getMessage(), embedException.getCause());
        this.content = embedException.getContent();
    }
}
