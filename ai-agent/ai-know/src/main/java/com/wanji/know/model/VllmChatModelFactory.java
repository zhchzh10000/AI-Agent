package com.wanji.know.model;

import org.springframework.stereotype.Service;

/**
 * vLLM 对话模型工厂（OpenAI 兼容 API）
 */
@Service("vllm-chat")
public class VllmChatModelFactory extends OpenAiChatModelFactory {
}
