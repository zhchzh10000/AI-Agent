package com.wanji.web.controller.know;


import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.know.dto.request.SearchRequest;
import com.wanji.know.service.IAiAgentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "知识库文档管理")
@RestController
@RequestMapping("/knowledge/document")
@RequiredArgsConstructor
@Slf4j
public class KbDocumentController extends BaseController {


    private final IAiAgentService aiAgentService;


    @Operation(summary = "搜索知识库")
    @PostMapping("/search")
    @Valid
    public AjaxResult search(@RequestBody SearchRequest searchRequest) {
        return success(aiAgentService.search(searchRequest));
    }
}
