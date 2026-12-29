package com.wanji.know.document.factory;

import com.wanji.know.constant.DocumentType;
import com.wanji.know.document.DocumentHandleBase;
import com.wanji.know.document.annotation.DocumentHandle;
import org.apache.commons.collections4.MapUtils;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;

@Component
public class DocumentHandleFactory implements ApplicationContextAware, InitializingBean {

    /** 文档类型 -> 处理器，EnumMap 针对枚举 key 更省内存、查找更快 */
    private final Map<DocumentType, DocumentHandleBase<?, ?>> statusMap = new EnumMap<>(DocumentType.class);
    private ApplicationContext applicationContext;

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void afterPropertiesSet() {
        Map<String, DocumentHandleBase<?, ?>> beans = applicationContext.getBeansOfType((Class<DocumentHandleBase<?, ?>>) (Class<?>) DocumentHandleBase.class);
        this.applicationContext = null;
        if (MapUtils.isEmpty(beans)) {
            return;
        }
        for (DocumentHandleBase<?, ?> strategy : beans.values()) {
            if (strategy.getClass().getSimpleName().startsWith("Attachment")) {
                continue;
            }
            DocumentHandle annotation = strategy.getClass().getAnnotation(DocumentHandle.class);
            if (annotation == null) {
                continue;
            }
            DocumentType type = annotation.value();
            if (type != null) {
                statusMap.put(type, strategy);
            }
        }
    }

    /**
     * 根据文档类型获取处理器（O(1) 查找，无反射）
     */
    @SuppressWarnings("unchecked")
    public <T, G> DocumentHandleBase<T, G> getDocumentHandle(DocumentType type) {
        return (DocumentHandleBase<T, G>) statusMap.get(type);
    }

    @Override
    public void setApplicationContext(@NonNull ApplicationContext applicationContext) throws BeansException {
        this.applicationContext = applicationContext;
    }
}
