package com.wanji.know.service;

import com.wanji.know.dto.partner.PartnerChatSendResponse;
import com.wanji.know.dto.request.PartnerChatSendRequest;

public interface IPartnerChatSendService {

    PartnerChatSendResponse send(PartnerChatSendRequest request, String username);
}
