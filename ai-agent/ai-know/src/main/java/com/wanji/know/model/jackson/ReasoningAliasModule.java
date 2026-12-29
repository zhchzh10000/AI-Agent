package com.wanji.know.model.jackson;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.TreeNode;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.DeserializationConfig;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.deser.BeanDeserializerModifier;
import com.fasterxml.jackson.databind.deser.ResolvableDeserializer;
import com.fasterxml.jackson.databind.module.SimpleModule;
import org.springframework.ai.model.ModelOptionsUtils;

/**
 * 2.10 思考链：Spring AI {@link ModelOptionsUtils#OBJECT_MAPPER} 反序列化 vLLM SSE chunk 时，
 * 因 OBJECT_MAPPER 注册了 Blackbird 等高性能模块，{@code @JsonAlias("reasoning")} MixIn 对 record
 * 构造器参数不生效（实测 OBJECT_MAPPER 上 addMixIn 后 reasoningContent 仍为 null，
 * 而干净的 new ObjectMapper() 上 MixIn 生效 —— GlmReasoningSseParseTest 验证）。
 *
 * <p>本模块给目标 record 注册一个「委托 + 补字段」反序列化器：先用默认 deserializer 反序列化，
 * 再从原始 JSON 树补读 {@code reasoning}（或 {@code reasoning_content}）写入 reasoningContent。
 * 对 record 不可变字段采用重构造方式补值。</p>
 *
 * <p>此处只针对 {@code OpenAiApi.ChatCompletionMessage}（delta/message 共用）补 reasoningContent，
 * 不影响其它字段与其它类的序列化。</p>
 */
public class ReasoningAliasModule extends SimpleModule {

    public ReasoningAliasModule() {
        super("reasoning-alias");
    }

    @Override
    public void setupModule(SetupContext context) {
        // 只在 OBJECT_MAPPER（Spring AI 解析 SSE chunk 的 mapper）上注册
        context.addBeanDeserializerModifier(new BeanDeserializerModifier() {
            @Override
            public JsonDeserializer<?> modifyDeserializer(DeserializationConfig config,
                    BeanDescription beanDesc, JsonDeserializer<?> deserializer) {
                // ChatCompletionMessage 是 OpenAiApi 的内部 record，用类名匹配避免硬依赖循环
                String name = beanDesc.getBeanClass().getName();
                if ("org.springframework.ai.openai.api.OpenAiApi$ChatCompletionMessage".equals(name)) {
                    return new ReasoningAliasDeserializer(deserializer);
                }
                return deserializer;
            }
        });
    }

    /**
     * 委托默认 deserializer，但在解析前把 JSON 树里的 "reasoning" 复制为 "reasoning_content"
     * （若后者不存在），使 record 的 reasoningContent 字段能取到值。对 Blackbird 字节码生成路径也有效。
     */
    static class ReasoningAliasDeserializer extends JsonDeserializer<Object> implements ResolvableDeserializer {
        private final JsonDeserializer<?> delegate;

        ReasoningAliasDeserializer(JsonDeserializer<?> delegate) {
            this.delegate = delegate;
        }

        @Override
        public Object deserialize(JsonParser p, DeserializationContext ctxt) {
            try {
                JsonNode node = p.getCodec().readTree(p);
                if (node != null && node.isObject()) {
                    JsonNode reasoning = node.get("reasoning");
                    JsonNode rc = node.get("reasoning_content");
                    if (reasoning != null && !reasoning.isNull()
                            && (rc == null || rc.isNull())) {
                        ((com.fasterxml.jackson.databind.node.ObjectNode) node)
                                .set("reasoning_content", reasoning);
                    }
                }
                JsonParser treeParser = p.getCodec().treeAsTokens(node);
                treeParser.nextToken();
                return delegate.deserialize(treeParser, ctxt);
            } catch (Exception e) {
                throw new RuntimeException("ReasoningAliasDeserializer 反序列化失败", e);
            }
        }

        @Override
        public void resolve(DeserializationContext ctxt) throws com.fasterxml.jackson.databind.JsonMappingException {
            if (delegate instanceof ResolvableDeserializer rd) {
                rd.resolve(ctxt);
            }
        }
    }
}
