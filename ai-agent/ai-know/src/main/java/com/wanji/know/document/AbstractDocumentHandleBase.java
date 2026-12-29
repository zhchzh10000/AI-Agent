package com.wanji.know.document;


import com.alibaba.fastjson2.JSON;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public abstract class AbstractDocumentHandleBase<T, G> implements DocumentHandleBase<T, G> {


    /**
     * 场景实现类的执行方法
     *
     * @param params 参数
     */
    public abstract G execute(T params);


    /**
     * 打印执行异常日志,并监控异常
     */
    @Override
    public G doCallback(T params) {
        try {
            return execute(params);
        } catch (Exception e) {
            log.error("|StatusHandleBase_doCallback|error|,className:{}, doCallback, params:{}, msg:{}", this.getClass().getSimpleName(), JSON.toJSONString(params), e.getMessage(), e);
            throw e;
        }
    }
}
