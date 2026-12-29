package com.wanji.know.constant;


import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum AsyncTaskType {

    /**
     * 批量上传文档
     */
    BATCH_UPLOAD("batch_upload"),
    ;

    private final String type;

    public static AsyncTaskType fromType(String type) {
        for (AsyncTaskType value : values()) {
            if (value.type.equals(type)) {
                return value;
            }
        }
        throw new IllegalArgumentException("无效的异步任务类型：" + type);
    }

}
