package com.wanji.know.model.jackson;

import org.springframework.ai.model.ModelOptionsUtils;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;

/**
 * 2.10 思考链全局兜底：给 Spring AI {@link ModelOptionsUtils#OBJECT_MAPPER} 注册 {@link ReasoningAliasModule}。
 *
 * <p>背景：vLLM 新版 SSE delta 用 {@code reasoning} 字段返回思考内容（旧版/智谱用 {@code reasoning_content}），
 * Spring AI {@code OpenAiApi.ChatCompletionMessage} 仅映射 {@code reasoning_content}。
 * 关键：{@code OpenAiApi.chatCompletionStream} 对 SSE 的解析路径是先 {@code bodyToFlux(String.class)} 拿原始 data 行，
 * 再调 {@link ModelOptionsUtils#jsonToObject(String, Class)} 转成 chunk —— 该方法用的是 Spring AI 内部
 * 持有的 {@code OBJECT_MAPPER}（非容器 bean，非 WebClient codec 的 mapper）。</p>
 *
 * <p>OBJECT_MAPPER 注册了 Jackson 高性能模块，使 {@code @JsonAlias("reasoning")} MixIn 对 record 构造器参数
 * 无效（OBJECT_MAPPER 上 addMixIn 实测仍解析不出 reasoningContent；而干净 new ObjectMapper() 上 MixIn
 * 生效 —— GlmReasoningSseParseTest 验证）。故改用 {@link ReasoningAliasModule}：自定义 BeanDeserializerModifier，
 * 在反序列化前把 JSON 树里的 "reasoning" 复制为 "reasoning_content"，对 Blackbird/BeanDeserializer 路径均有效。</p>
 *
 * <p>注意：必须在 Jackson 首次反序列化 ChatCompletionMessage 之前注册，否则 DeserializerCache 命中旧 deserializer、
 * 新 modifier 不生效。本类用 @PostConstruct 在容器启动早期（早于任何聊天请求）注册，满足时序。</p>
 *
 * <p>验证：ReasoningModuleProbe2 —— 注册后 rc=[分析请求]；不影响原生 reasoning_content 字段（原生用例不变）。</p>
 */
@Component
public class OpenAiReasoningMixInRegistrar {

    @PostConstruct
    public void register() {
        ModelOptionsUtils.OBJECT_MAPPER.registerModule(new ReasoningAliasModule());
    }
}
