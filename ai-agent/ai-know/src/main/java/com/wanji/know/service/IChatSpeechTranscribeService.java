package com.wanji.know.service;

/**
 * 聊天语音转文字（上传音频 → STT 模型）。
 */
public interface IChatSpeechTranscribeService {

    /**
     * @param audioBytes       音频二进制
     * @param originalFilename 原始文件名（用于推断格式）
     * @return 识别文本（已 trim）
     */
    String transcribe(byte[] audioBytes, String originalFilename) throws Exception;
}
