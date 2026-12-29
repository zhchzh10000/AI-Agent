package com.wanji.know.model;

import org.springframework.stereotype.Service;

/**
 * vLLM 嵌入模型工厂（OpenAI 兼容 API）
 */
@Service("vllm-embedding")
public class VllmEmbeddingModelFactory extends OpenAiEmbeddingModelFactory {
}
