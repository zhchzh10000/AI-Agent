package com.wanji.know.model;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import com.wanji.know.model.speech.VolcanoSpeechStreamConfig;
import com.wanji.know.model.speech.VolcanoSpeechToTextModel;
import org.springframework.stereotype.Service;

/**
 * 火山引擎语音转写（模型管理 {@code provider_name=volcano}, {@code model_type=speech2text}）。
 * <p>
 * config JSON：{@code resourceId}（2.0 默认 volc.seedasr.auc；极速版 turbo 填 volc.bigasr.auc_turbo）、
 * {@code authMode}（{@code new}=新版控制台单 Key；{@code legacy}=App ID+Access Token）、
 * {@code asrMode}（{@code stream}=流式 WebSocket，默认；{@code file}=录音文件 submit+query）、
 * {@code streamResourceId}（流式默认 volc.seedasr.sauc.duration）、{@code streamWsUrl}（可选）。
 */
@Service("volcano-speech2text")
public class VolcanoSpeech2TextModelFactory extends AbstractModelFactory {

    @Override
    Object doCreate(CreateModel createModel, JSONObject jsonObject) {
        JSONObject cfg = jsonObject != null ? jsonObject : new JSONObject();
        String appKey = StrUtil.blankToDefault(cfg.getStr("appKey"), cfg.getStr("app_key"));
        String accessKey = StrUtil.blankToDefault(cfg.getStr("accessKey"), getApiKey());
        if (StrUtil.isBlank(accessKey)) {
            accessKey = cfg.getStr("access_key");
        }
        boolean newConsoleAuth = isNewConsoleAuth(cfg, appKey, accessKey);
        if (newConsoleAuth) {
            if (StrUtil.isBlank(accessKey)) {
                throw new IllegalArgumentException("火山 speech2text（新版控制台）须在 api_key 中配置 API Key");
            }
        } else {
            if (StrUtil.isBlank(appKey)) {
                throw new IllegalArgumentException("火山 speech2text（旧版控制台）须在 config 中配置 appKey");
            }
            if (StrUtil.isBlank(accessKey)) {
                throw new IllegalArgumentException("火山 speech2text 须配置 api_key 或 config.accessKey");
            }
        }
        boolean streamMode = isStreamMode(cfg);
        VolcanoSpeechStreamConfig streamConfig = buildStreamConfig(cfg, appKey, accessKey, newConsoleAuth);
        return new VolcanoSpeechToTextModel(
                appKey,
                accessKey,
                cfg.getStr("resourceId"),
                cfg.getStr("endpoint"),
                getModelName(),
                newConsoleAuth,
                streamMode,
                streamConfig);
    }

    private static boolean isStreamMode(JSONObject cfg) {
        String mode = cfg.getStr("asrMode");
        if (StrUtil.isNotBlank(mode)) {
            return "stream".equalsIgnoreCase(mode);
        }
        return true;
    }

    private static VolcanoSpeechStreamConfig buildStreamConfig(JSONObject cfg, String appKey,
                                                               String accessKey, boolean newConsoleAuth) {
        return VolcanoSpeechStreamConfig.builder()
                .appKey(appKey)
                .accessKey(accessKey)
                .newConsoleAuth(newConsoleAuth)
                .uid(StrUtil.blankToDefault(appKey, "default"))
                .resourceId(StrUtil.blankToDefault(cfg.getStr("streamResourceId"), "volc.seedasr.sauc.duration"))
                .wsUrl(cfg.getStr("streamWsUrl"))
                .modelName("bigmodel")
                .build();
    }

    private static boolean isNewConsoleAuth(JSONObject cfg, String appKey, String accessKey) {
        String authMode = cfg.getStr("authMode");
        if (StrUtil.isNotBlank(authMode)) {
            return "new".equalsIgnoreCase(authMode);
        }
        if (cfg.getBool("useNewAuth", false)) {
            return true;
        }
        // 新版 API Key 为 UUID；旧版 App ID 多为纯数字
        if (StrUtil.isBlank(appKey) && StrUtil.isNotBlank(accessKey) && accessKey.contains("-")) {
            return true;
        }
        // 误把新版 App ID（纯数字）填进 appKey、API Key 填进 api_key
        return StrUtil.isNotBlank(appKey) && appKey.matches("\\d+")
                && StrUtil.isNotBlank(accessKey) && accessKey.contains("-");
    }
}
