package com.wanji.know.task;

import org.springframework.stereotype.Component;

/**
 * 定时任务调度测试
 *
 * @author wanji
 */
@Component("esSynchronizedTask")
public class EsSynchronizedTask {
    public void synchronizedThesaurus() {
        System.out.println("执行有参方法：");
    }
}
