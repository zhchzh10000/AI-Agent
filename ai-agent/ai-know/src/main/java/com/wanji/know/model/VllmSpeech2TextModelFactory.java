package com.wanji.know.model;

import org.springframework.stereotype.Service;

/**
 * vLLM / 其它 OpenAI 兼容网关的语音转写。
 */
@Service("vllm-speech2text")
public class VllmSpeech2TextModelFactory extends OpenAiSpeech2TextModelFactory {
}
