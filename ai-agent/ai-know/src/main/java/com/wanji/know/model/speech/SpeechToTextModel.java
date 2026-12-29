package com.wanji.know.model.speech;

/**
 * 语音转文字模型（模型管理 {@code model_type = speech2text}），与 OpenAI {@code /v1/audio/transcriptions} 兼容的网关均可接入。
 */
public interface SpeechToTextModel {

    /**
     * @param audioBytes 音频二进制（如 m4a、mp3、wav）
     * @param filename   multipart 文件名（影响部分网关对格式的推断，如 {@code audio.m4a}）
     * @return 识别后的纯文本；失败应抛异常由调用方处理
     */
    String transcribe(byte[] audioBytes, String filename) throws Exception;
}
