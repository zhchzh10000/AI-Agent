package com.wanji.know.constant;

/**
 * 飞书外部渠道接入方式。
 */
public final class FeishuAccessMode {

    /** 嵌入飞书聊天框（IM 机器人），需 WebSocket 长连接 */
    public static final String IM_BOT = "im_bot";

    /** 飞书应用跳转 H5 网页，无需长连接；H5 语音 JSAPI 凭据由此渠道提供 */
    public static final String H5_APP = "h5_app";

    private FeishuAccessMode() {
    }

    public static boolean isImBot(String mode) {
        return mode == null || mode.isEmpty() || IM_BOT.equals(mode);
    }

    public static boolean isH5App(String mode) {
        return H5_APP.equals(mode);
    }

    public static String normalize(String mode) {
        if (isH5App(mode)) {
            return H5_APP;
        }
        return IM_BOT;
    }
}
