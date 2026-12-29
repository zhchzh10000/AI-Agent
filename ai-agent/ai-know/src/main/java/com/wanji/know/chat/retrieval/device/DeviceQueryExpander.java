package com.wanji.know.chat.retrieval.device;

import cn.hutool.core.util.StrUtil;
import org.springframework.stereotype.Component;

/**
 * 设备词查询扩展：把用户口语化的设备词补成知识库里的设备全称。
 *
 * <p>例：{@code 贴片机mark点无法识别} → {@code 贴片机mark点无法识别 西门子TX及SX贴片机}。
 * 这样 BM25 和向量检索都能拿到设备全称，避免向量召回把其他设备的 MARK 点文档拉进来。
 *
 * <p>多设备 / 对比问题不扩展：多个设备名拼在一起会稀释 embedding，且对比场景需要保留双方资料，
 * 由 {@link DeviceDocumentFilter} 做并集过滤即可。
 */
@Component
public class DeviceQueryExpander {

    /** 追加的设备名最大长度，避免异常长标签把 query 撑爆 */
    private static final int MAX_APPEND_CHARS = 64;

    public String expand(String question, DeviceIntent intent) {
        if (StrUtil.isBlank(question) || intent == null || !intent.hasDevice()) {
            return question;
        }
        if (intent.comparison() || intent.devices().size() != 1) {
            return question;
        }
        String device = intent.devices().iterator().next();
        if (StrUtil.isBlank(device) || question.contains(device)) {
            return question;
        }
        String append = " " + device.trim();
        if (append.length() > MAX_APPEND_CHARS) {
            return question;
        }
        return question.trim() + append;
    }
}
