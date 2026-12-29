package com.wanji.know.dto.response;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 工作模式定时任务草案分页响应。
 */
@Data
public class ScheduleProposalListResponse {

    private List<ScheduleProposalResponse> list = new ArrayList<>();
    private boolean hasMore;
    private Long nextBeforeId;
}
