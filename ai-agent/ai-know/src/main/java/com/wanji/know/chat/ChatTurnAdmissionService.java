package com.wanji.know.chat;

import com.wanji.common.exception.ServiceException;
import com.wanji.know.constant.ChatSource;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.dto.request.TaskChatRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 任务会话执行准入。
 *
 * <p>仅对 {@code source=schedule} 的固定会话或 {@code scheduledRound=true} 的定时调用生效：
 * 短事务锁会话行，检查同会话是否有普通聊天/定时运行在跑；普通/公开会话直接放行。</p>
 */
@Service
@RequiredArgsConstructor
public class ChatTurnAdmissionService {

    private final SessionExecutionAdmissionGuard admissionGuard;

    @Transactional
    public void admit(TaskChatRequest req, AiChatSession session) {
        if (req == null || session == null) {
            return;
        }
        boolean scheduleSession = ChatSource.SCHEDULE.getCode().equals(session.getSource());
        boolean scheduledRound = Boolean.TRUE.equals(req.getScheduledRound());
        if (!scheduleSession && !scheduledRound) {
            return;
        }

        SessionExecutionAdmissionGuard.AdmissionResult result = scheduledRound
                ? admissionGuard.admitScheduledRun(session.getId(), req.getScheduleRunId())
                : admissionGuard.admitManualChat(session.getId());
        if (!result.admitted()) {
            throw new ServiceException(result.reason());
        }
    }
}
