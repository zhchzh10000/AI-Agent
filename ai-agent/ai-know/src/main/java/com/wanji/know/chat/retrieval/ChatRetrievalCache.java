package com.wanji.know.chat.retrieval;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.wanji.common.constant.CacheConstants;
import com.wanji.common.core.redis.RedisCache;
import com.wanji.know.config.ChatTurnConfig;
import com.wanji.know.domain.KbDocument;
import com.wanji.know.dto.response.KbDocumentResponse;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 会话级检索缓存（Redis 持久化，多副本共享）：同主题追问（FOLLOW_UP）复用上一轮命中文档作为补充基线；
 * 新话题 / 话题切换（NEW_TOPIC）写入前先失效，避免跨主题串味。
 * 仅缓存渲染所需的精简字段（不含 embedding），并以 JSON 字符串存储，规避序列化器与无参构造依赖。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ChatRetrievalCache {

    private final ChatTurnConfig config;
    private final RedisCache redisCache;

    /** 缓存用精简文档（去掉 embedding 等大字段，含无参构造便于 JSON 反序列化）。 */
    @Data
    public static class CachedDoc {
        private Long documentId;
        private String title;
        private String content;
        private Integer pageNumber;
        private String status;
    }

    /** 取会话上一轮检索结果（命中且未过期时返回，否则 null）。 */
    public List<KbDocumentResponse> get(Long sessionId) {
        if (!enabled() || sessionId == null) {
            return null;
        }
        try {
            String json = redisCache.getCacheObject(key(sessionId));
            if (StrUtil.isBlank(json)) {
                return null;
            }
            List<CachedDoc> cached = JSONUtil.parseArray(json).toList(CachedDoc.class);
            if (CollUtil.isEmpty(cached)) {
                return null;
            }
            List<KbDocumentResponse> docs = new ArrayList<>(cached.size());
            for (CachedDoc c : cached) {
                docs.add(toResponse(c));
            }
            return docs;
        } catch (Exception e) {
            log.warn("[RetrievalCache] 读取失败 sessionId={}: {}", sessionId, e.getMessage());
            return null;
        }
    }

    public void put(Long sessionId, List<KbDocumentResponse> docs) {
        if (!enabled() || sessionId == null || CollUtil.isEmpty(docs)) {
            return;
        }
        try {
            List<CachedDoc> cached = new ArrayList<>(docs.size());
            for (KbDocumentResponse r : docs) {
                if (r == null) {
                    continue;
                }
                CachedDoc c = new CachedDoc();
                c.setDocumentId(r.getDocumentId());
                c.setTitle(r.getTitle());
                c.setContent(r.getContent());
                c.setPageNumber(r.getPageNumber());
                c.setStatus(r.getStatus());
                cached.add(c);
            }
            if (cached.isEmpty()) {
                return;
            }
            int ttl = Math.max(1, config.getRetrievalCache().getTtlSeconds());
            redisCache.setCacheObject(key(sessionId), JSONUtil.toJsonStr(cached), ttl, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.warn("[RetrievalCache] 写入失败 sessionId={}: {}", sessionId, e.getMessage());
        }
    }

    public void invalidate(Long sessionId) {
        if (!enabled() || sessionId == null) {
            return;
        }
        try {
            redisCache.deleteObject(key(sessionId));
        } catch (Exception e) {
            log.warn("[RetrievalCache] 失效失败 sessionId={}: {}", sessionId, e.getMessage());
        }
    }

    private KbDocumentResponse toResponse(CachedDoc c) {
        KbDocument base = new KbDocument();
        base.setContent(c.getContent());
        base.setPageNumber(c.getPageNumber() != null ? c.getPageNumber() : 1);
        base.setStatus(c.getStatus());
        KbDocumentResponse r = new KbDocumentResponse(base);
        r.setTitle(c.getTitle());
        r.setDocumentId(c.getDocumentId());
        return r;
    }

    private String key(Long sessionId) {
        return CacheConstants.CHAT_RETRIEVAL_CACHE_KEY + sessionId;
    }

    private boolean enabled() {
        return config.getRetrievalCache() != null && config.getRetrievalCache().isEnabled();
    }
}
