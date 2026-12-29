package com.wanji.know.service.impl;

import cn.hutool.core.util.StrUtil;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.model.ModelManager;
import com.wanji.know.model.speech.SpeechToTextModel;
import com.wanji.know.service.IChatSpeechTranscribeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class ChatSpeechTranscribeServiceImpl implements IChatSpeechTranscribeService {

    private static final int MAX_BYTES = 10 * 1024 * 1024;
    private static final Set<String> ALLOWED_AUDIO_EXT = Set.of("aac", "m4a", "mp3", "wav", "webm", "ogg", "amr");

    private final ModelManager modelManager;

    @Override
    public String transcribe(byte[] audioBytes, String originalFilename) throws Exception {
        if (audioBytes == null || audioBytes.length == 0) {
            throw new ServiceException("音频文件为空");
        }
        if (audioBytes.length > MAX_BYTES) {
            throw new ServiceException("音频不能超过 10MB");
        }
        validateExtension(originalFilename);
        SpeechToTextModel stt = modelManager.getSpeechToTextModelIfAvailable();
        if (stt == null) {
            throw new ServiceException("未配置语音转文字模型：请在「模型管理」中新增并启用 speech2text");
        }
        String text = stt.transcribe(audioBytes, originalFilename).trim();
        if (StrUtil.isBlank(text)) {
            throw new ServiceException("未识别到语音内容");
        }
        return text;
    }

    private static void validateExtension(String filename) {
        if (StrUtil.isBlank(filename) || !filename.contains(".")) {
            return;
        }
        String ext = filename.substring(filename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        if (!ALLOWED_AUDIO_EXT.contains(ext)) {
            throw new ServiceException("不支持的音频格式: " + ext);
        }
    }
}
