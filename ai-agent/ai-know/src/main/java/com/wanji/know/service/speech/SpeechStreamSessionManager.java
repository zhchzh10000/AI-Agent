package com.wanji.know.service.speech;

import com.wanji.common.exception.ServiceException;
import com.wanji.know.model.ModelManager;
import com.wanji.know.model.speech.SpeechToTextModel;
import com.wanji.know.model.speech.VolcanoSpeechStreamConfig;
import com.wanji.know.model.speech.VolcanoSpeechToTextModel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
@RequiredArgsConstructor
public class SpeechStreamSessionManager {

    private static final long SESSION_TTL_MS = 5 * 60_000;

    private final ModelManager modelManager;
    private final SpeechStreamKeepaliveScheduler keepaliveScheduler;
    private final Map<String, SpeechStreamSession> sessions = new ConcurrentHashMap<>();

    public SpeechStreamSession createSession() throws Exception {
        VolcanoSpeechStreamConfig config = resolveStreamConfig();
        String sessionId = cn.hutool.core.util.IdUtil.fastSimpleUUID();
        SpeechStreamSession session = new SpeechStreamSession(
                sessionId, config, () -> sessions.remove(sessionId), keepaliveScheduler);
        sessions.put(sessionId, session);
        session.preconnectAsync();
        return session;
    }

    public SpeechStreamSession findSession(String sessionId) {
        return sessions.get(sessionId);
    }

    public SpeechStreamSession requireSession(String sessionId) {
        SpeechStreamSession session = sessions.get(sessionId);
        if (session == null) {
            throw new ServiceException("语音流会话不存在或已过期");
        }
        return session;
    }

    public SseEmitter subscribe(String sessionId) {
        SpeechStreamSession session = findSession(sessionId);
        SseEmitter emitter = new SseEmitter(SESSION_TTL_MS);
        if (session == null) {
            try {
                emitter.send(SseEmitter.event().name("error").data("语音流会话不存在或已过期"));
                emitter.complete();
            } catch (IOException e) {
                emitter.completeWithError(e);
            }
            return emitter;
        }
        session.registerEmitter(emitter);
        return emitter;
    }

    public void sendChunk(String sessionId, byte[] pcm) throws Exception {
        requireSession(sessionId).sendChunk(pcm);
    }

    public void finish(String sessionId) throws Exception {
        requireSession(sessionId).finish();
    }

    public void cancelSession(String sessionId) {
        SpeechStreamSession session = sessions.remove(sessionId);
        if (session != null) {
            session.cancel();
        }
    }

    public void closeSession(String sessionId) {
        SpeechStreamSession session = sessions.remove(sessionId);
        if (session != null) {
            session.close();
        }
    }

    private VolcanoSpeechStreamConfig resolveStreamConfig() {
        SpeechToTextModel stt = modelManager.getSpeechToTextModelIfAvailable();
        if (stt instanceof VolcanoSpeechToTextModel volcano) {
            VolcanoSpeechStreamConfig config = volcano.getStreamConfig();
            if (config != null) {
                return config;
            }
        }
        throw new ServiceException("流式语音识别仅支持已启用的火山 speech2text 模型");
    }
}
