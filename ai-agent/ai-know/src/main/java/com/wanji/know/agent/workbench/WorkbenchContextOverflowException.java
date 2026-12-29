package com.wanji.know.agent.workbench;

/**
 * 工作模式上下文压缩后仍超过模型容量 95% 时抛出，由流服务映射为
 * {@code WORKBENCH_CONTEXT_OVERFLOW} 并正常收尾。
 */
public class WorkbenchContextOverflowException extends RuntimeException {

    public WorkbenchContextOverflowException(String message) {
        super(message);
    }
}
