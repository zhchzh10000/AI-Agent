package com.wanji.know.document;

public interface DocumentHandleBase<T, G> {


    /**
     * 执行方法
     */
    G doCallback(T params);
}
