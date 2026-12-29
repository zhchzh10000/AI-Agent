package com.wanji.web.controller.know;


import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.know.constant.EsConstants;
import com.wanji.know.domain.AiDictWord;
import com.wanji.know.service.IAiDictWordService;
import io.jsonwebtoken.lang.Collections;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;


/**
 * Elasticsearch IK 分词器词库管理接口
 * <p>
 * 支持按索引（indexName）分别管理扩展词（type=1）和停用词（type=2）
 * 提供标准 CRUD + 纯文本词典接口（供 ES IK 插件远程加载）
 */
@Tag(name = "IK 词库管理", description = "管理 Elasticsearch IK 分词器的扩展词与停用词")
@RestController
@RequestMapping("/knowledge/dict")
@RequiredArgsConstructor
@Slf4j
public class AiDictWordController extends BaseController {

    private final IAiDictWordService dictWordService;


    @Operation(summary = "新增词条", description = "向指定索引的词库中添加一个词条（扩展词或停用词）。" +
            "词条由 indexName、word 和 type 共同唯一确定，重复添加会触发唯一约束异常。")
    @PostMapping
    @Valid
    public AjaxResult addWord(@RequestBody AiDictWord word) {
        word.setCreateBy(getUsername());
        word.setUpdateBy(getUsername());
        dictWordService.save(word);
        return success();
    }

    @Operation(summary = "删除词条", description = "根据 ID 删除词条")
    @DeleteMapping("/{id}")
    public AjaxResult deleteWord(
            @Parameter(description = "词条 ID", required = true)
            @PathVariable Long id) {
        log.info("用户：{}，删除词条：{}", getUsername(), id);
        dictWordService.removeById(id);
        return success();
    }


    @Operation(summary = "获取完整词库", description = "按条件获取，目前条件：indexName，word，type")
    @GetMapping("/list")
    public AjaxResult getWordsByIndex(AiDictWord dictWord) {
        return success(dictWordService.findAll(dictWord));
    }


    // ==================== 纯文本接口（供 ES IK 远程加载） ====================

    @Operation(
            summary = "获取指定索引,指定类型的词典（纯文本）",
            description = "返回指定索引的词列表，每行一个词，UTF-8 编码。"
    )
    @Parameter(name = "indexName", description = "Elasticsearch 索引别名", required = true)
    @Parameter(name = "type", description = "词典类型：1=扩展词, 2=停用词", required = true)
    @ApiResponse(responseCode = "200", description = "纯文本词典内容", content = @Content(mediaType = "text/plain"))
    @GetMapping(value = "/{type}/{indexName}", produces = MediaType.TEXT_PLAIN_VALUE + ";charset=utf-8")
    public ResponseEntity<String> getExtWordsTxt(@PathVariable String indexName, @PathVariable String type) {
        List<String> words = dictWordService.getWords(indexName, EsConstants.DictWordType.fromName(type).getCode());

        if (Collections.isEmpty(words)) {
            log.debug("ik分词器调用，索引: {}, 词库类型: {}, 此词库为空", indexName, type);
            return ResponseEntity.notFound().build();
        } else {
            log.info("ik分词器调用，索引: {}, 词库类型: {} ,词条个数：{}", indexName, type, words.size());
            words.sort(String::compareTo);
            String dict = String.join("\n", words);

            String eTag = Integer.toHexString(dict.hashCode());

            return ResponseEntity.ok()
                    .eTag(eTag)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_PLAIN_VALUE + ";charset=utf-8")
                    .body(dict);
        }

    }

}
